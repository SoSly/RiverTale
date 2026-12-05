package org.sosly.rivertale.world;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.Arrays;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

public final class RiverCurrents {
    public static final int STILL = 0;
    private static final int[] NO_ENTRIES = new int[0];
    public static final RiverCurrents EMPTY = new RiverCurrents(NO_ENTRIES, NO_ENTRIES);
    private static final String CURRENT_TAG = "rivertale:currents";
    private static final String TAPER_TAG = "rivertale:surface_tapers";
    private static final int HEADINGS = 32;
    private static final int DIRECTION_BITS = 7;
    private static final int SURFACE_BITS = 4;
    private static final double ANGLE_STEP = 2 * Math.PI / HEADINGS;
    private static final Vec3[] VECTORS = vectors();

    private final int[] entries;
    private final int[] tapers;

    private RiverCurrents(int[] entries, int[] tapers) {
        this.entries = entries;
        this.tapers = tapers;
    }

    public static int heading(Vec3 tangent) {
        return heading(tangent, false);
    }

    public static int falling(Vec3 tangent) {
        return heading(tangent, true);
    }

    private static int heading(Vec3 tangent, boolean down) {
        int angle = (int) Math.round(Math.atan2(tangent.z, tangent.x) / ANGLE_STEP);
        return 1 + Math.floorMod(angle, HEADINGS) + (down ? HEADINGS : 0);
    }

    @Nullable
    public Vec3 at(BlockPos pos) {
        int direction = valueAt(pos, entries, DIRECTION_BITS);
        return direction >= 0 && direction < VECTORS.length ? VECTORS[direction] : null;
    }

    void forEachWaterBlock(ChunkPos chunk, Consumer<BlockPos> consumer) {
        for (int entry : entries) {
            int key = entry >> DIRECTION_BITS;
            consumer.accept(chunk.getBlockAt((key >> 4) & 15, key >> 8, key & 15));
        }
    }

    public boolean holdsTaper(BlockPos pos, FluidState fluid) {
        return TaperedWater.matches(fluid, valueAt(pos, tapers, SURFACE_BITS));
    }

    private static int valueAt(BlockPos pos, int[] values, int valueBits) {
        int key = key(pos.getX(), pos.getY(), pos.getZ()) << valueBits;
        int found = Arrays.binarySearch(values, key);
        int index = found < 0 ? ~found : found;
        if (index == values.length || (values[index] >> valueBits) != (key >> valueBits)) {
            return -1;
        }
        return values[index] & ((1 << valueBits) - 1);
    }

    public void write(CompoundTag tag) {
        writeEntries(tag, CURRENT_TAG, entries);
        writeEntries(tag, TAPER_TAG, tapers);
    }

    private static void writeEntries(CompoundTag tag, String name, int[] entries) {
        if (entries.length != 0) {
            tag.putIntArray(name, entries.clone());
        }
    }

    public static RiverCurrents read(CompoundTag tag) {
        int[] entries = readEntries(tag, CURRENT_TAG);
        int[] tapers = readEntries(tag, TAPER_TAG);
        return entries.length == 0 && tapers.length == 0 ? EMPTY : new RiverCurrents(entries, tapers);
    }

    private static int[] readEntries(CompoundTag tag, String name) {
        int[] data = tag.getIntArray(name);
        if (data.length == 0) {
            return NO_ENTRIES;
        }
        int[] entries = data.clone();
        Arrays.sort(entries);
        return entries;
    }

    private static int key(int x, int y, int z) {
        return (y << 8) | ((x & 15) << 4) | (z & 15);
    }

    private static Vec3[] vectors() {
        Vec3[] vectors = new Vec3[2 * HEADINGS + 1];
        vectors[STILL] = Vec3.ZERO;
        for (int i = 0; i < HEADINGS; i++) {
            double x = Math.cos(i * ANGLE_STEP);
            double z = Math.sin(i * ANGLE_STEP);
            vectors[1 + i] = new Vec3(Math.abs(x) < 1e-12 ? 0 : x, 0, Math.abs(z) < 1e-12 ? 0 : z);
            vectors[1 + HEADINGS + i] = vectors[1 + i].add(0, -2, 0).normalize();
        }
        return vectors;
    }

    static final class Builder {
        private final Int2IntMap directions = new Int2IntOpenHashMap();
        private Int2IntMap tapers;

        void add(int x, int y, int z, int direction) {
            directions.put(key(x, y, z), direction);
        }

        void lowerSurface(int x, int y, int z, int lowering) {
            if (tapers == null) {
                tapers = new Int2IntOpenHashMap();
            }
            tapers.put(key(x, y, z), lowering);
        }

        RiverCurrents build() {
            if (directions.isEmpty()) {
                return EMPTY;
            }
            return new RiverCurrents(pack(directions, DIRECTION_BITS), tapers == null ? NO_ENTRIES : pack(tapers, SURFACE_BITS));
        }

        private static int[] pack(Int2IntMap values, int valueBits) {
            int[] entries = new int[values.size()];
            int i = 0;
            for (Int2IntMap.Entry entry : values.int2IntEntrySet()) {
                entries[i++] = (entry.getIntKey() << valueBits) | entry.getIntValue();
            }
            Arrays.sort(entries);
            return entries;
        }
    }
}
