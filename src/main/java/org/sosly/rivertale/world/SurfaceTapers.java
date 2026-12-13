package org.sosly.rivertale.world;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.material.FluidState;

public final class SurfaceTapers {
    private static final String TAG = "rivertale:surface_tapers";
    private static final int LOWERING_BITS = 4;
    static final SurfaceTapers EMPTY = new SurfaceTapers(new int[0]);

    private final int[] entries;

    private SurfaceTapers(int[] entries) {
        this.entries = entries;
    }

    public boolean matches(BlockPos pos, FluidState fluid) {
        int index = ChunkWaterPositions.indexOf(pos, entries, LOWERING_BITS);
        return index >= 0 && TaperedWater.matches(fluid, entries[index] & ((1 << LOWERING_BITS) - 1));
    }

    void write(CompoundTag tag) {
        if (entries.length != 0) {
            tag.putIntArray(TAG, entries.clone());
        }
    }

    static SurfaceTapers read(CompoundTag tag) {
        int[] saved = tag.getIntArray(TAG);
        if (saved.length == 0) {
            return EMPTY;
        }
        int[] entries = saved.clone();
        Arrays.sort(entries);
        return new SurfaceTapers(entries);
    }

    static final class Builder {
        private Int2IntMap lowerings;

        void add(int x, int y, int z, int lowering) {
            if (lowerings == null) {
                lowerings = new Int2IntOpenHashMap();
            }
            lowerings.put(ChunkWaterPositions.key(x, y, z), lowering);
        }

        SurfaceTapers build() {
            return lowerings == null ? EMPTY : new SurfaceTapers(ChunkWaterPositions.pack(lowerings, LOWERING_BITS));
        }
    }
}
