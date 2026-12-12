package org.sosly.rivertale.world;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;

public final class RiverSoundSources {
    private static final String TAG = "rivertale:sound_sources";
    private static final int FLOW_MASK = 255;
    private static final int FLOW_STEPS = 64;
    private static final int RAPIDS = 1 << 8;
    private static final int WATERFALL = 1 << 9;
    private static final int SOUND_BITS = 10;
    static final RiverSoundSources EMPTY = new RiverSoundSources(new int[0]);

    private final int[] entries;

    private RiverSoundSources(int[] entries) {
        this.entries = entries;
    }

    public void forEach(ChunkPos chunk, Visitor visitor) {
        for (int entry : entries) {
            int pos = entry >> SOUND_BITS;
            int x = chunk.getMinBlockX() + ((pos >> 4) & 15);
            int z = chunk.getMinBlockZ() + (pos & 15);
            Kind kind = (entry & WATERFALL) != 0 ? Kind.WATERFALL : (entry & RAPIDS) != 0 ? Kind.RAPIDS : Kind.CHANNEL;
            visitor.accept(x, pos >> 8, z, kind, (double) (entry & FLOW_MASK) / FLOW_STEPS);
        }
    }

    boolean isEmpty() {
        return entries.length == 0;
    }

    void write(CompoundTag tag) {
        if (!isEmpty()) {
            tag.putIntArray(TAG, entries.clone());
        }
    }

    static RiverSoundSources read(CompoundTag tag) {
        int[] entries = tag.getIntArray(TAG);
        return entries.length == 0 ? EMPTY : new RiverSoundSources(entries.clone());
    }

    public enum Kind { CHANNEL, RAPIDS, WATERFALL }

    @FunctionalInterface
    public interface Visitor {
        void accept(int x, int y, int z, Kind kind, double surfaceFlow);
    }

    static final class Builder {
        private final IntArrayList entries = new IntArrayList();

        void addChannel(int x, int y, int z, double surfaceFlow, boolean rapids) {
            if (!Double.isFinite(surfaceFlow) || surfaceFlow <= 0) {
                return;
            }
            int flow = Mth.clamp(Mth.floor(Math.min(FLOW_MASK, surfaceFlow * FLOW_STEPS) + 0.5), 1, FLOW_MASK);
            add(x, y, z, flow | (rapids ? RAPIDS : 0));
        }

        void addImpact(BlockPos pos) {
            add(pos.getX(), pos.getY(), pos.getZ(), WATERFALL);
        }

        private void add(int x, int y, int z, int sound) {
            int position = (y << 8) | ((x & 15) << 4) | (z & 15);
            entries.add((position << SOUND_BITS) | sound);
        }

        RiverSoundSources build() {
            return entries.isEmpty() ? EMPTY : new RiverSoundSources(entries.toIntArray());
        }
    }
}
