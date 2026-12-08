package org.sosly.rivertale.world;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

final class CaveBankShaping {
    private static final int FLOOR_DEPTH = 16;
    private static final int BANK_REACH = 15; // Each cardinal strip can use at most the immediate neighbor's NOISE data.
    private static final int MAX_LEDGE_BEYOND_LIP = 3;

    private final ChunkAccess chunk;
    private final ChunkPos center;
    private final CaveBankTerrain local;
    private final Map<Direction, CaveBankTerrain> adjacent = new EnumMap<>(Direction.class);
    private final BitSet fill = new BitSet();
    private final BitSet protectedBlocks = new BitSet();
    private int unsupportedFaces;
    private int unsupportedBeds;

    private CaveBankShaping(ChunkAccess chunk, CaveBankTerrain local, Function<ChunkPos, CaveBankTerrain> neighbors) {
        this.chunk = chunk;
        this.center = chunk.getPos();
        this.local = local;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            ChunkPos pos = new ChunkPos(center.x + direction.getStepX(), center.z + direction.getStepZ());
            adjacent.put(direction, neighbors.apply(pos));
        }
    }

    static Result apply(ChunkAccess chunk, Function<ChunkPos, CaveBankTerrain> neighbors, BlockState ground) {
        CaveBankTerrain local = CaveBankTerrain.get(chunk);
        if (local == null) {
            return new Result(new BitSet(), 0, 0);
        }
        CaveBankShaping banks = new CaveBankShaping(chunk, local, neighbors);
        banks.plan(local, chunk.getPos(), null);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            CaveBankTerrain terrain = banks.adjacent.get(direction);
            if (terrain != null) {
                banks.plan(terrain, new ChunkPos(banks.center.x + direction.getStepX(), banks.center.z + direction.getStepZ()),
                    direction.getOpposite());
            }
        }
        banks.place(ground);
        return new Result(banks.protectedBlocks, banks.unsupportedFaces, banks.unsupportedBeds);
    }

    private void plan(CaveBankTerrain terrain, ChunkPos source, @Nullable Direction inward) {
        for (int i = 0; i < terrain.tunnelCount(); i++) {
            int column = terrain.tunnelColumn(i);
            Site site = new Site(source.getMinBlockX() + column / 16, source.getMinBlockZ() + column % 16,
                terrain.tunnelBed(i), terrain.tunnelWater(i));
            if (inward != null && !inChunk(site.x() + BANK_REACH * inward.getStepX(), site.z() + BANK_REACH * inward.getStepZ())) {
                continue;
            }
            boolean bedGap = !terrain.rock(site.x(), site.bed(), site.z());
            Band bed = bedGap ? floorBand(terrain, site.x(), site.z(), site.bed(), site.bed(), site.bed() - FLOOR_DEPTH) : null;
            boolean needsLedge = bedGap && bed == null;
            boolean canExtendLedge = needsLedge && terrain.air(site.x(), site.bed(), site.z())
                && terrain.air(site.x(), site.bed() - 1, site.z());
            boolean ledge = false;
            if (inward == null && bed != null) {
                add(bed);
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                if (inward != null && direction != inward) {
                    continue;
                }
                ledge |= planSide(new Ray(site, direction), canExtendLedge, inward == null);
            }
            if (inward == null && needsLedge && !ledge) {
                unsupportedBeds++;
            }
        }
    }

    private boolean planSide(Ray ray, boolean bedNeedsLedge, boolean ownSite) {
        Site site = ray.site();
        int x = ray.x(1);
        int z = ray.z(1);
        CaveBankTerrain side = terrain(x, z);
        if (side == null || side.reserved(x, z)) {
            return false;
        }
        boolean exposed = false;
        for (int y = site.water(); y > site.bed(); y--) {
            exposed |= side.air(x, y, z);
        }
        CliffProfile profile = new CliffProfile(ray);
        boolean floor = exposed && floorBank(ray, profile);
        boolean ledge = (bedNeedsLedge || (exposed && !floor)) && wallLedge(ray, profile, bedNeedsLedge);
        if (ownSite && exposed && !floor && !ledge) {
            unsupportedFaces++;
        }
        return ledge;
    }

    private boolean floorBank(Ray ray, CliffProfile profile) {
        List<Band> bands = new ArrayList<>();
        Site site = ray.site();
        int limit = site.bed() - FLOOR_DEPTH;
        int crest = site.water();
        for (int d = 1; d <= BANK_REACH; d++) {
            int x = ray.x(d);
            int z = ray.z(d);
            CaveBankTerrain terrain = terrain(x, z);
            if (terrain == null || terrain.reserved(x, z)) {
                break;
            }
            crest = Math.max(limit, crest - profile.dropAt(d));
            Band band = floorBand(terrain, x, z, crest, site.water(), limit);
            if (band == null) {
                break;
            }
            bands.add(band);
            if (d >= profile.lip() && band.floor() >= crest) {
                bands.forEach(this::add);
                return true;
            }
        }
        if (bands.size() < profile.lip() + 2) {
            return false;
        }
        taperToFloor(bands, site.water(), bands.get(bands.size() - 1));
        bands.forEach(this::add);
        return true;
    }

    private static void taperToFloor(List<Band> bands, int water, Band toe) {
        int nominalDrop = water - toe.top();
        int targetDrop = water - toe.floor();
        for (int i = 0; i < bands.size(); i++) {
            Band band = bands.get(i);
            int crest = water - (water - band.top()) * targetDrop / nominalDrop;
            bands.set(i, new Band(band.x(), Math.max(band.floor(), crest), band.floor(), band.z()));
        }
    }

    @Nullable
    private static Band floorBand(CaveBankTerrain terrain, int x, int z, int crest, int high, int limit) {
        for (int y = high; y >= limit; y--) {
            if (terrain.rock(x, y, z) && terrain.rock(x, y - 1, z)) {
                return new Band(x, Math.max(crest, y), y, z);
            }
            if (!terrain.air(x, y, z)) {
                return null;
            }
        }
        return null;
    }

    private boolean wallLedge(Ray ray, CliffProfile profile, boolean extendUnderBed) {
        Site site = ray.site();
        List<Band> bands = new ArrayList<>();
        int top = site.water();
        for (int d = 1; d <= profile.lip() + MAX_LEDGE_BEYOND_LIP; d++) {
            int x = ray.x(d);
            int z = ray.z(d);
            top -= profile.dropAt(d);
            int bottom = Math.min(site.bed() - d, top - 2);
            CaveBankTerrain terrain = terrain(x, z);
            if (terrain == null || terrain.reserved(x, z)) {
                return false;
            }
            int wallTop = Math.max(top, bottom + 2);
            if (solidWall(terrain, x, z, wallTop, bottom - 2) && wallBacking(ray, d + 1, bottom)) {
                bands.forEach(this::add);
                protect(x, bottom - 2, wallTop, z);
                protect(ray.x(d + 1), bottom - 2, bottom, ray.z(d + 1));
                if (extendUnderBed) {
                    add(new Band(site.x(), site.bed(), site.bed() - 2, site.z()));
                }
                return true;
            }
            for (int y = bottom; y <= top; y++) {
                if (!terrain.air(x, y, z) && !terrain.rock(x, y, z)) {
                    return false;
                }
            }
            bands.add(new Band(x, top, bottom - 1, z));
        }
        return false;
    }

    private boolean wallBacking(Ray ray, int distance, int y) {
        int x = ray.x(distance);
        int z = ray.z(distance);
        CaveBankTerrain terrain = terrain(x, z);
        return terrain != null && !terrain.reserved(x, z) && solidWall(terrain, x, z, y, y - 2);
    }

    private static boolean solidWall(CaveBankTerrain terrain, int x, int z, int top, int bottom) {
        for (int y = bottom; y <= top; y++) {
            if (!terrain.rock(x, y, z)) {
                return false;
            }
        }
        return true;
    }

    private void add(Band band) {
        int x = band.x();
        int z = band.z();
        if (!inChunk(x, z)) {
            return;
        }
        for (int y = Math.max(band.floor() - 1, chunk.getMinBuildHeight()); y <= band.top(); y++) {
            if (local.air(x, y, z) && y > band.floor()) {
                fill.set(index(x, y, z));
            } else if (!local.rock(x, y, z)) {
                continue;
            }
            protectedBlocks.set(index(x, y, z));
        }
    }

    private void protect(int x, int from, int to, int z) {
        if (!inChunk(x, z)) {
            return;
        }
        for (int y = Math.max(from, chunk.getMinBuildHeight()); y <= to; y++) {
            protectedBlocks.set(index(x, y, z));
        }
    }

    @Nullable
    private CaveBankTerrain terrain(int x, int z) {
        int dx = (x >> 4) - center.x;
        int dz = (z >> 4) - center.z;
        if (dx == 0 && dz == 0) {
            return local;
        }
        if (dx != 0) {
            return adjacent.get(dx < 0 ? Direction.WEST : Direction.EAST);
        }
        return adjacent.get(dz < 0 ? Direction.NORTH : Direction.SOUTH);
    }

    private int index(int x, int y, int z) {
        return RiverCarverProtection.index(x, y, z, chunk.getMinBuildHeight());
    }

    private boolean inChunk(int x, int z) {
        return x >> 4 == center.x && z >> 4 == center.z;
    }

    private void place(BlockState ground) {
        BlockPos.MutableBlockPos point = new BlockPos.MutableBlockPos();
        for (int i = fill.nextSetBit(0); i >= 0; i = fill.nextSetBit(i + 1)) {
            point.set(center.getMinBlockX() + ((i >> 4) & 15), chunk.getMinBuildHeight() + (i >> 8), center.getMinBlockZ() + (i & 15));
            if (chunk.getBlockState(point).isAir()) {
                chunk.setBlockState(point, ground, false);
            }
        }
    }

    record Result(BitSet protectedBlocks, int unsupportedFaces, int unsupportedBeds) {}

    private record Band(int x, int top, int floor, int z) {}

    private record Site(int x, int z, int bed, int water) {}

    private record CliffProfile(int lip, double phase) {
        CliffProfile(Ray ray) {
            this(ray.site().x() * 0.17 + ray.site().z() * 0.13 + ray.direction().get2DDataValue() * 1.7);
        }

        private CliffProfile(double phase) {
            this(3 + (int) Math.round(Math.sin(phase)), phase);
        }

        int dropAt(int distance) {
            int step = distance - lip;
            if (step <= 0) {
                return 0;
            }
            double roughness = Math.sin(phase * 1.7 + step * 2.2);
            if (step > 1 && roughness > 0.35) {
                return 0;
            }
            return roughness < -0.3 ? 4 : 2;
        }
    }

    private record Ray(Site site, Direction direction) {
        int x(int distance) {
            return site.x() + direction.getStepX() * distance;
        }

        int z(int distance) {
            return site.z() + direction.getStepZ() * distance;
        }
    }
}
