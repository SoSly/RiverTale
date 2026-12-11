package org.sosly.rivertale.world;

import java.util.BitSet;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;

public final class LushCaveFootprint {
    private static final String TAG = "rivertale:lush_cave";
    private final ChunkPos chunk;
    private final int minY;
    private final BitSet interior;
    private final BitSet ledges;
    private final BitSet poolFloors;

    private LushCaveFootprint(ChunkAccess chunk, BitSet interior, BitSet ledges, BitSet poolFloors) {
        this.chunk = chunk.getPos();
        this.minY = chunk.getMinBuildHeight();
        this.interior = interior;
        this.ledges = ledges;
        this.poolFloors = poolFloors;
    }

    boolean contains(BlockPos pos) {
        return pos.getY() >= minY && inChunk(pos)
            && interior.get(RiverCarverProtection.index(pos.getX(), pos.getY(), pos.getZ(), minY));
    }

    boolean permits(BlockPos pos) {
        if (pos.getY() < minY || !inChunk(pos)) {
            return false;
        }
        int index = RiverCarverProtection.index(pos.getX(), pos.getY(), pos.getZ(), minY);
        return interior.get(index) || ledges.get(index);
    }

    boolean permitsPool(BlockPos pos) {
        return pos.getY() >= minY && inChunk(pos)
            && poolFloors.get(RiverCarverProtection.index(pos.getX(), pos.getY(), pos.getZ(), minY));
    }

    private boolean inChunk(BlockPos pos) {
        return pos.getX() >> 4 == chunk.x && pos.getZ() >> 4 == chunk.z;
    }

    void forEachInterior(Consumer<BlockPos> action) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        interior.stream().forEach(index -> action.accept(pos.set(chunk.getBlockX((index >> 4) & 15), minY + (index >> 8),
            chunk.getBlockZ(index & 15))));
    }

    @Nullable
    public static LushCaveFootprint get(ChunkAccess chunk) {
        return chunk instanceof Storage storage ? storage.rivertaleGetLushCave() : null;
    }

    static void set(ChunkAccess chunk, @Nullable LushCaveFootprint cave) {
        if (chunk instanceof Storage storage) {
            storage.rivertaleSetLushCave(cave);
        }
    }

    public static void load(ChunkAccess chunk, CompoundTag tag) {
        long[] air = tag.getLongArray(TAG);
        if (air.length != 0) {
            set(chunk, new LushCaveFootprint(chunk, BitSet.valueOf(air), BitSet.valueOf(tag.getLongArray(TAG + "_ledges")),
                BitSet.valueOf(tag.getLongArray(TAG + "_pool_floors"))));
        }
    }

    public void write(CompoundTag tag) {
        tag.putLongArray(TAG, interior.toLongArray());
        tag.putLongArray(TAG + "_ledges", ledges.toLongArray());
        if (!poolFloors.isEmpty()) {
            tag.putLongArray(TAG + "_pool_floors", poolFloors.toLongArray());
        }
    }

    public interface Storage {
        @Nullable
        LushCaveFootprint rivertaleGetLushCave();

        void rivertaleSetLushCave(@Nullable LushCaveFootprint cave);
    }

    static final class Builder {
        private final ChunkAccess chunk;
        private final BitSet interior = new BitSet();
        private final BitSet ledges = new BitSet();
        private final BitSet poolFloors = new BitSet();

        Builder(ChunkAccess chunk) {
            this.chunk = chunk;
        }

        void mark(int x, int z, int bottom, int top, boolean floor) {
            int minY = chunk.getMinBuildHeight();
            int maxY = chunk.getMaxBuildHeight() - 1;
            int low = Math.max(minY, bottom);
            int high = Math.min(maxY, top);
            if (low > high) {
                return;
            }
            for (int y = low; y <= high; y++) {
                interior.set(RiverCarverProtection.index(x, y, z, minY));
            }
            if (floor) {
                for (int y = Math.max(minY, low - 3); y < low; y++) {
                    ledges.set(RiverCarverProtection.index(x, y, z, minY));
                }
            }
            if (high < maxY) {
                ledges.set(RiverCarverProtection.index(x, high + 1, z, minY));
            }
        }

        void allowPoolAt(int x, int z, int floor) {
            if (floor >= chunk.getMinBuildHeight() && floor < chunk.getMaxBuildHeight()) {
                poolFloors.set(RiverCarverProtection.index(x, floor, z, chunk.getMinBuildHeight()));
            }
        }

        void save() {
            set(chunk, interior.isEmpty() ? null : new LushCaveFootprint(chunk, interior, ledges, poolFloors));
        }
    }
}
