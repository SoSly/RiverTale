package org.sosly.rivertale.world;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import org.sosly.rivertale.terrain.CarveProposal;
import org.sosly.rivertale.terrain.CaveSection;

final class ChunkCarving {
    private static final int MAX_SEAL_DEPTH = 8;

    private ChunkCarving() {}

    static void apply(ChunkAccess chunk, ChunkPos pos, List<CarveProposal> proposals, BlockState ground) {
        apply(chunk, pos, proposals, ground, null, null, null, null, null);
    }

    static RiverCurrents applyWet(ChunkAccess chunk, ChunkPos pos, List<CarveProposal> proposals, BlockState ground,
                                  @Nullable RiverBiomes riverBiomes) {
        return applyWet(chunk, pos, proposals, ground, riverBiomes, List.of());
    }

    static RiverCurrents applyWet(ChunkAccess chunk, ChunkPos pos, List<CarveProposal> proposals, BlockState ground,
                                  @Nullable RiverBiomes riverBiomes, List<BlockPos> impacts) {
        ChunkWaterPlacement water = new ChunkWaterPlacement(chunk);
        impacts.forEach(water::addImpact);
        RiverCarverProtection.Builder protection = new RiverCarverProtection.Builder(chunk);
        BitSet reserved = new BitSet();
        LushCaveFootprint.Builder lush = new LushCaveFootprint.Builder(chunk);
        apply(chunk, pos, proposals, ground, riverBiomes, water, protection, reserved, lush);
        lush.save();
        protection.save();
        CaveBankTerrain.captureIfSupported(chunk, water.tunnelColumns(), reserved);
        return water.currents();
    }

    static void previewSurfaceChannels(ChunkAccess chunk, List<CarveProposal> proposals, BlockState ground,
                                       SurfaceRiverChannels channels) {
        apply(chunk, chunk.getPos(), proposals, ground, null, new ChunkWaterPlacement(chunk, channels), null, null, null);
    }

    private static void apply(ChunkAccess chunk, ChunkPos pos, List<CarveProposal> proposals, BlockState ground,
                              @Nullable RiverBiomes riverBiomes, @Nullable ChunkWaterPlacement water,
                              @Nullable RiverCarverProtection.Builder protection, @Nullable BitSet reserved,
                              @Nullable LushCaveFootprint.Builder lush) {
        RiverBiomePainting painting = riverBiomes == null ? null : new RiverBiomePainting(chunk, pos, riverBiomes);
        double[][] weightedHeights = new double[16][16];
        double[][] weights = new double[16][16];
        int[] roofs = new int[256];
        Arrays.fill(roofs, Integer.MIN_VALUE);
        double[] ceilings = null;
        double[] banks = null;
        boolean[] flooded = null;
        List<CarveProposal> faces = new ArrayList<>();
        List<CarveProposal> caves = new ArrayList<>();
        List<CarveProposal> bowls = new ArrayList<>();
        List<CarveProposal> hideouts = new ArrayList<>();
        List<CarveProposal> lushTunnels = new ArrayList<>();
        for (CarveProposal proposal : proposals) {
            int x = proposal.x() - pos.getMinBlockX();
            int z = proposal.z() - pos.getMinBlockZ();
            if (x < 0 || x >= 16 || z < 0 || z >= 16 || proposal.influence() <= 0) {
                continue;
            }
            int index = x * 16 + z;
            if (proposal.cave() != null) {
                caves.add(proposal);
                continue;
            }
            if (proposal.face() != null && proposal.lushCave()) {
                hideouts.add(proposal);
                continue;
            }
            if (reserved != null && proposal.bank() == null) {
                reserved.set(index);
            }
            if (proposal.face() != null) {
                faces.add(proposal);
                continue;
            }
            if (proposal.lushCave()) {
                lushTunnels.add(proposal);
            }
            if (proposal.bank() != null) {
                if (protection != null && proposal.bank().distance() < proposal.bank().reach()) {
                    protection.addBank(x, z);
                }
                int original = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                double target = proposal.bank().targetY(original);
                if (Math.round(target) < original) {
                    if (banks == null) {
                        banks = emptyTargets();
                    }
                    banks[index] = Math.min(banks[index], target);
                }
                continue;
            }
            if (water != null && proposal.water() != null) {
                if (proposal.water().lakeBowl()) {
                    bowls.add(proposal);
                } else {
                    water.propose(index, proposal.water(), proposal.influence());
                }
            }
            if (Double.isNaN(proposal.bedY())) {
                if (flooded == null) {
                    flooded = new boolean[256];
                }
                flooded[index] = true;
                continue;
            }
            roofs[index] = Math.max(roofs[index], proposal.roofY());
            if (proposal.bedCeiling()) {
                if (ceilings == null) {
                    ceilings = emptyTargets();
                }
                ceilings[index] = Math.min(ceilings[index], proposal.bedY());
                continue;
            }
            double influence = proposal.influence();
            double weight = influence * influence * influence;
            weightedHeights[x][z] += proposal.bedY() * weight;
            weights[x][z] += weight;
        }
        BitSet cutBanks = caves.isEmpty() ? null : new BitSet(256);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                double bed = weights[x][z] > 0 ? weightedHeights[x][z] / weights[x][z] : Double.POSITIVE_INFINITY;
                if (ceilings != null) {
                    bed = Math.min(bed, ceilings[x * 16 + z]);
                }
                if (protection != null && (Double.isFinite(bed) || (flooded != null && flooded[x * 16 + z]))) {
                    protection.excludeBank(x, z);
                }
                if (Double.isFinite(bed)) {
                    int index = x * 16 + z;
                    int bedY = (int) Math.round(bed);
                    int originalGround = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                    int roof = roofs[index];
                    boolean covered = roof != Integer.MAX_VALUE;
                    carveBed(chunk, x, z, bedY, originalGround, roof, ground, water != null && covered);
                    boolean open = !covered;
                    if (covered && banks != null && Double.isFinite(banks[index])) {
                        int bankY = (int) Math.round(banks[index]);
                        int trimY = Math.max(bedY, bankY == roof + 1 ? roof : bankY);
                        cutColumn(chunk, x, z, trimY);
                        open = trimY <= roof;
                        if (cutBanks != null) {
                            cutBanks.set(index);
                        }
                    }
                    if (water != null) {
                        water.setFloor(index, covered ? bedY : Math.min(bedY, originalGround));
                        if (!open) {
                            water.markTunnel(index);
                        }
                    }
                    if (bedY <= originalGround) {
                        if (protection != null) {
                            protection.addFloor(x, bedY, z);
                        }
                        if (painting != null) {
                            painting.paint(x, z, bedY, bedY + 1);
                        }
                    }
                } else if (banks != null && Double.isFinite(banks[x * 16 + z])) {
                    int bankY = (int) Math.round(banks[x * 16 + z]);
                    cutColumn(chunk, x, z, bankY);
                    if (cutBanks != null) {
                        cutBanks.set(x * 16 + z);
                    }
                    if (protection != null) {
                        protection.addFloor(x, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z), z);
                    }
                    if (painting != null) {
                        painting.paint(x, z, bankY, bankY + 1);
                    }
                }
            }
        }
        for (CarveProposal proposal : faces) {
            CarveProposal.FaceCut face = proposal.face();
            int x = proposal.x() - pos.getMinBlockX();
            int z = proposal.z() - pos.getMinBlockZ();
            if (face.minY() > face.maxY() || face.minY() >= chunk.getMaxBuildHeight() || face.maxY() < chunk.getMinBuildHeight()) {
                continue;
            }
            int ceiling = proposal.water() == null ? face.maxY() : chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            clear(chunk, x, z, face.minY(), ceiling);
            if (protection != null) {
                protection.excludeBank(x, z);
                protection.addFloor(x, face.minY() - 1, z);
            }
            if (painting != null) {
                painting.paint(x, z, face.minY(), face.maxY());
            }
        }
        if (cutBanks != null) {
            List<CarveProposal> cliffs = resolveCaveCuts(chunk, pos, caves, cutBanks, reserved);
            if (!cliffs.isEmpty()) {
                carveCliffs(chunk, pos, cliffs, proposals, lush);
            }
        }
        if (water != null) {
            if (flooded != null) {
                water.setFloodFloors(flooded);
            }
            for (CarveProposal bowl : bowls) {
                int x = bowl.x() - pos.getMinBlockX();
                int z = bowl.z() - pos.getMinBlockZ();
                water.proposeBowl(x * 16 + z, bowl.water(), bowl.influence());
            }
            water.fillBeds(painting, protection);
            for (CarveProposal proposal : faces) {
                if (proposal.water() == null) {
                    continue;
                }
                int x = proposal.x() - pos.getMinBlockX();
                int z = proposal.z() - pos.getMinBlockZ();
                int waterTop = Math.min(proposal.face().maxY(), proposal.water().topY());
                int top = water.fill(x, z, proposal.face().minY(), waterTop, proposal.water());
                water.recordChannel(x, z, proposal.face().minY() - 1, waterTop);
                if (painting != null) {
                    painting.paintFall(x, z, proposal.face().minY(), top);
                }
            }
        }
        if (lush != null && protection != null && reserved != null) {
            for (CarveProposal tunnel : lushTunnels) {
                if (tunnel.water() != null) {
                    int x = tunnel.x() - pos.getMinBlockX();
                    int z = tunnel.z() - pos.getMinBlockZ();
                    lush.mark(x, z, (int) Math.round(tunnel.bedY()) + 1, tunnel.roofY(), false);
                }
            }
            for (CarveProposal hideout : hideouts) {
                carveHideout(chunk, hideout, protection, reserved, lush);
            }
        }
        if (painting != null) {
            painting.apply();
        }
    }

    private static void carveHideout(ChunkAccess chunk, CarveProposal cut, RiverCarverProtection.Builder protection,
                                     BitSet reserved, LushCaveFootprint.Builder lush) {
        ChunkPos pos = chunk.getPos();
        int x = cut.x() - pos.getMinBlockX();
        int z = cut.z() - pos.getMinBlockZ();
        int bottom = cut.face().minY();
        int top = cut.face().maxY();
        if (bottom <= chunk.getMinBuildHeight() || top + 2 >= chunk.getMaxBuildHeight()) {
            return;
        }
        BlockPos.MutableBlockPos block = new BlockPos.MutableBlockPos(cut.x(), top + 1, cut.z());
        if (!chunk.getBlockState(block).isFaceSturdy(chunk, block, Direction.DOWN)
            || !chunk.getBlockState(block.setY(top + 2)).isFaceSturdy(chunk, block, Direction.DOWN)) {
            return;
        }
        int firstAir = bottom;
        for (int y = bottom; y <= top; y++) {
            BlockState state = chunk.getBlockState(block.setY(y));
            if (!state.getFluidState().isEmpty()) {
                clear(chunk, x, z, firstAir, y - 1);
                firstAir = y + 1;
            }
        }
        clear(chunk, x, z, firstAir, top);
        reserved.set(x * 16 + z);
        protection.excludeBank(x, z);
        protection.addFloor(x, bottom - 1, z);
        protection.addFloor(x, top + 2, z);
        lush.mark(x, z, bottom, top, true);
        lush.allowPoolAt(x, z, bottom - 1);
    }

    private static List<CarveProposal> resolveCaveCuts(ChunkAccess chunk, ChunkPos pos, List<CarveProposal> caves,
                                                       BitSet cutBanks, @Nullable BitSet reserved) {
        List<CarveProposal> cliffs = new ArrayList<>();
        for (CarveProposal proposal : caves) {
            int x = proposal.x() - pos.getMinBlockX();
            int z = proposal.z() - pos.getMinBlockZ();
            int index = x * 16 + z;
            int ground = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            CaveSection cave = proposal.cave();
            double bankY = cutBanks.get(index) ? ground : cave.bank().targetY(ground);
            int sides = cliffs.size();
            cave.cutSide(proposal.x(), proposal.z(), ground, bankY, cliffs);
            if (proposal.lushCave() && cliffs.size() > sides) {
                cliffs.set(sides, cliffs.get(sides).withLushCave());
            }
            int count = cliffs.size();
            cave.cutFace(proposal.x(), proposal.z(), ground, bankY, cliffs);
            if (reserved != null && cliffs.size() > count) {
                reserved.set(index);
            }
        }
        return cliffs;
    }

    private static void carveCliffs(ChunkAccess chunk, ChunkPos pos, List<CarveProposal> cliffs, List<CarveProposal> proposals,
                                    @Nullable LushCaveFootprint.Builder lush) {
        int[] protectedTops = new int[256];
        Arrays.fill(protectedTops, chunk.getMinBuildHeight() - 1);
        for (CarveProposal proposal : proposals) {
            int x = proposal.x() - pos.getMinBlockX();
            int z = proposal.z() - pos.getMinBlockZ();
            if (x < 0 || x >= 16 || z < 0 || z >= 16 || proposal.influence() <= 0) {
                continue;
            }
            int index = x * 16 + z;
            if (Double.isFinite(proposal.bedY())) {
                protectedTops[index] = Math.max(protectedTops[index], (int) Math.round(proposal.bedY()));
            }
            if (proposal.water() != null) {
                protectedTops[index] = Math.max(protectedTops[index], proposal.water().topY());
            }
        }
        for (CarveProposal cliff : cliffs) {
            int x = cliff.x() - pos.getMinBlockX();
            int z = cliff.z() - pos.getMinBlockZ();
            int bottom = Math.max(cliff.face().minY(), protectedTops[x * 16 + z] + 1);
            int top = cliff.face().maxY();
            clear(chunk, x, z, bottom, top);
            if (lush != null && cliff.lushCave()) {
                lush.mark(x, z, bottom, top, true);
            }
        }
    }

    private static double[] emptyTargets() {
        double[] heights = new double[256];
        Arrays.fill(heights, Double.POSITIVE_INFINITY);
        return heights;
    }

    private static void carveBed(ChunkAccess chunk, int x, int z, int bedY, int originalGround, int roofY, BlockState ground,
                                 boolean tunnel) {
        int surfaceY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        clear(chunk, x, z, bedY + 1, Math.min(surfaceY, roofY));
        if (!tunnel && bedY <= originalGround && bedY >= chunk.getMinBuildHeight()) {
            sealBed(chunk, x, z, bedY, ground);
        }
    }

    private static void sealBed(ChunkAccess chunk, int x, int z, int bedY, BlockState ground) {
        int bottom = Math.max(chunk.getMinBuildHeight(), bedY - MAX_SEAL_DEPTH + 1);
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        Heightmap floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        for (int y = bedY; y >= bottom; y--) {
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            BlockState state = section.getBlockState(x, y & 15, z);
            if (!state.isAir() && state.getFluidState().isEmpty()) {
                return;
            }
            section.setBlockState(x, y & 15, z, ground, false);
            surface.update(x, y, z, ground);
            floor.update(x, y, z, ground);
        }
    }

    private static void cutColumn(ChunkAccess chunk, int x, int z, int bedY) {
        int surfaceY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        clear(chunk, x, z, bedY + 1, surfaceY);
    }

    private static void clear(ChunkAccess chunk, int x, int z, int minY, int maxY) {
        int startY = Math.max(minY, chunk.getMinBuildHeight());
        int endY = Math.min(maxY, chunk.getMaxBuildHeight() - 1);
        if (endY < startY) {
            return;
        }
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        Heightmap floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int y = startY; y <= endY; y++) {
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            if (section.getBlockState(x, y & 15, z).isAir()) {
                continue;
            }
            // Noise generation already owns the section locks.
            section.setBlockState(x, y & 15, z, air, false);
            surface.update(x, y, z, air);
            floor.update(x, y, z, air);
        }
    }
}
