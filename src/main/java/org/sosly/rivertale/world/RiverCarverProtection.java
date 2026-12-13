package org.sosly.rivertale.world;

import java.util.BitSet;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import org.sosly.rivertale.RiverTale;

public final class RiverCarverProtection {
    private static final String FLOOR_TAG = "rivertale:carver_floor";
    private static final String BANK_TAG = "rivertale:bank_columns";
    private static final int FLOOR_DEPTH = 3;
    private static final RiverCarverProtection EMPTY = new RiverCarverProtection(new BitSet(), new BitSet());

    private final BitSet floor;
    private final BitSet bankColumns;

    private RiverCarverProtection(BitSet floor, BitSet bankColumns) {
        this.floor = floor;
        this.bankColumns = bankColumns;
    }

    public static RiverCarverProtection get(ChunkAccess chunk) {
        if (!(chunk instanceof Storage storage)) {
            return EMPTY;
        }
        RiverCarverProtection protection = storage.rivertaleGetCarverProtection();
        return protection == null ? EMPTY : protection;
    }

    public static void load(ChunkAccess chunk, CompoundTag tag) {
        if (chunk instanceof Storage storage && (tag.contains(FLOOR_TAG) || tag.contains(BANK_TAG))) {
            storage.rivertaleSetCarverProtection(new RiverCarverProtection(BitSet.valueOf(tag.getLongArray(FLOOR_TAG)),
                BitSet.valueOf(tag.getLongArray(BANK_TAG))));
        }
    }

    public void write(CompoundTag tag) {
        if (!floor.isEmpty()) {
            tag.putLongArray(FLOOR_TAG, floor.toLongArray());
        }
        if (!bankColumns.isEmpty()) {
            tag.putLongArray(BANK_TAG, bankColumns.toLongArray());
        }
    }

    public static void prepareBanks(ChunkAccess chunk, Function<ChunkPos, ChunkAccess> neighbors, BlockState ground) {
        RiverCarverProtection existing = get(chunk);
        CaveBankShaping.Result cave = CaveBankShaping.apply(chunk, pos -> CaveBankTerrain.get(neighbors.apply(pos)), ground);
        if (chunk instanceof Storage storage && !cave.protectedBlocks().isEmpty()) {
            cave.protectedBlocks().or(existing.floor);
            storage.rivertaleSetCarverProtection(new RiverCarverProtection(cave.protectedBlocks(), existing.bankColumns));
        }
        if (cave.unsupportedFaces() != 0 || cave.unsupportedBeds() != 0) {
            RiverTale.LOGGER.debug("Tunnel bank in chunk {} has {} unsupported wet faces and {} unsupported bed columns",
                chunk.getPos(), cave.unsupportedFaces(), cave.unsupportedBeds());
        }
        existing.sealBanks(chunk, pos -> RiverChunkStorage.currents(neighbors.apply(pos)), ground, water -> {
            ChunkPos source = new ChunkPos(water);
            CaveBankTerrain terrain = CaveBankTerrain.get(source.equals(chunk.getPos()) ? chunk : neighbors.apply(source));
            return terrain != null && terrain.tunnel(water.getX(), water.getZ());
        });
    }

    void sealBanks(ChunkAccess chunk, Function<ChunkPos, RiverCurrents> neighbors, BlockState ground) {
        sealBanks(chunk, neighbors, ground, water -> false);
    }

    private void sealBanks(ChunkAccess chunk, Function<ChunkPos, RiverCurrents> neighbors, BlockState ground,
                           Predicate<BlockPos> tunnel) {
        if (bankColumns.isEmpty()) {
            return;
        }
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos wall = new BlockPos.MutableBlockPos();
        forEachWater(chunk, neighbors, water -> {
            if (chunk.isOutsideBuildHeight(water) || tunnel.test(water)) {
                return;
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                wall.setWithOffset(water, direction);
                int x = wall.getX() - minX;
                int z = wall.getZ() - minZ;
                if (inChunk(x, z) && bankColumns.get(x * 16 + z) && chunk.getBlockState(wall).isAir()) {
                    chunk.setBlockState(wall, ground, false);
                }
            }
        });
    }

    public CarvingMask.Mask combine(ChunkAccess chunk, Function<ChunkPos, RiverCurrents> neighbors, CarvingMask.Mask previous) {
        BitSet blocks = new BitSet();
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        int minY = chunk.getMinBuildHeight();
        int maxY = chunk.getMaxBuildHeight();
        forEachWater(chunk, neighbors, water -> {
            int y = water.getY();
            if (y < minY || y >= maxY) {
                return;
            }
            int x = water.getX() - minX;
            int z = water.getZ() - minZ;
            if (inChunk(x, z)) {
                blocks.set(index(x, y, z, minY));
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                int wallX = x + direction.getStepX();
                int wallZ = z + direction.getStepZ();
                if (inChunk(wallX, wallZ) && isGround(chunk, wallX, y, wallZ)) {
                    blocks.set(index(wallX, y, wallZ, minY));
                }
            }
        });
        blocks.or(floor);
        return blocks.isEmpty() ? previous : new Mask(blocks, minY, previous);
    }

    private static void forEachWater(ChunkAccess chunk, Function<ChunkPos, RiverCurrents> neighbors, Consumer<BlockPos> consumer) {
        ChunkPos center = chunk.getPos();
        RiverChunkStorage.currents(chunk).forEachWaterBlock(center, consumer);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            ChunkPos neighbor = new ChunkPos(center.x + direction.getStepX(), center.z + direction.getStepZ());
            neighbors.apply(neighbor).forEachWaterBlock(neighbor, consumer);
        }
    }

    private static boolean inChunk(int x, int z) {
        return x >= 0 && x < 16 && z >= 0 && z < 16;
    }

    private static boolean isGround(ChunkAccess chunk, int x, int y, int z) {
        return Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(chunk.getSection(chunk.getSectionIndex(y)).getBlockState(x, y & 15, z));
    }

    static int index(int x, int y, int z, int minY) {
        return ((y - minY) << 8) | ((x & 15) << 4) | (z & 15);
    }

    public interface Storage {
        @Nullable
        RiverCarverProtection rivertaleGetCarverProtection();

        void rivertaleSetCarverProtection(RiverCarverProtection protection);
    }

    public static final class Mask implements CarvingMask.Mask {
        private final BitSet protectedBlocks;
        private final int minY;
        private final CarvingMask.Mask previous;

        private Mask(BitSet protectedBlocks, int minY, CarvingMask.Mask previous) {
            this.protectedBlocks = protectedBlocks;
            this.minY = minY;
            this.previous = previous;
        }

        public CarvingMask.Mask previous() {
            return previous;
        }

        @Override
        public boolean test(int x, int y, int z) {
            return (y >= minY && protectedBlocks.get(index(x, y, z, minY))) || previous.test(x, y, z);
        }
    }

    static final class Builder {
        private final ChunkAccess chunk;
        private final int minY;
        private final BitSet floors = new BitSet();
        private final BitSet bankColumns = new BitSet();

        Builder(ChunkAccess chunk) {
            this.chunk = chunk;
            this.minY = chunk.getMinBuildHeight();
        }

        void addFloor(int x, int y, int z) {
            if (y >= minY && y < chunk.getMaxBuildHeight()) {
                floors.set(index(x, y, z, minY));
            }
        }

        void addBank(int x, int z) {
            bankColumns.set(x * 16 + z);
        }

        void excludeBank(int x, int z) {
            bankColumns.clear(x * 16 + z);
        }

        void save() {
            if (!(chunk instanceof Storage storage)) {
                return;
            }
            BitSet blocks = new BitSet();
            for (int i = floors.nextSetBit(0); i >= 0; i = floors.nextSetBit(i + 1)) {
                int x = (i >> 4) & 15;
                int z = i & 15;
                int y = minY + (i >> 8);
                if (!isGround(chunk, x, y, z)) {
                    continue;
                }
                for (int depth = 0; depth < FLOOR_DEPTH && y - depth >= minY; depth++) {
                    blocks.set(index(x, y - depth, z, minY));
                }
            }
            storage.rivertaleSetCarverProtection(blocks.isEmpty() && bankColumns.isEmpty()
                ? EMPTY : new RiverCarverProtection(blocks, bankColumns));
        }
    }
}
