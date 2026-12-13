package org.sosly.rivertale.world;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.Arrays;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

public final class RiverCurrents {
    public static final int STILL = 0;
    private static final int[] NO_ENTRIES = new int[0];
    public static final RiverCurrents EMPTY = new RiverCurrents(NO_ENTRIES, NO_ENTRIES);
    private static final String CURRENT_TAG = "rivertale:currents";
    private static final String SPEED_TAG = "rivertale:current_speeds";
    private static final int MISSING_SPEED = Float.floatToIntBits(Float.NaN);
    private static final int HEADINGS = 32;
    private static final int DIRECTION_BITS = 7;
    private static final double ANGLE_STEP = 2 * Math.PI / HEADINGS;
    private static final Vec3[] VECTORS = vectors();

    private final int[] entries;
    private final int[] speeds;

    private RiverCurrents(int[] entries, int[] speeds) {
        this.entries = entries;
        this.speeds = speeds;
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
        int index = ChunkWaterPositions.indexOf(pos, entries, DIRECTION_BITS);
        int direction = index < 0 ? -1 : entries[index] & ((1 << DIRECTION_BITS) - 1);
        return direction >= 0 && direction < VECTORS.length ? VECTORS[direction] : null;
    }

    /** The local water velocity in blocks per tick, or null when a saved current has no speed. */
    @Nullable
    public Vec3 velocityAt(BlockPos pos) {
        int index = ChunkWaterPositions.indexOf(pos, entries, DIRECTION_BITS);
        if (index < 0) {
            return null;
        }
        int direction = entries[index] & ((1 << DIRECTION_BITS) - 1);
        if (direction == STILL) {
            return Vec3.ZERO;
        }
        if (speeds.length == 0 || direction >= VECTORS.length) {
            return null;
        }
        float speed = Float.intBitsToFloat(speeds[index]);
        return Float.isFinite(speed) && speed >= 0 ? VECTORS[direction].scale(speed) : null;
    }

    void forEachWaterBlock(ChunkPos chunk, Consumer<BlockPos> consumer) {
        for (int entry : entries) {
            int key = entry >> DIRECTION_BITS;
            consumer.accept(chunk.getBlockAt((key >> 4) & 15, key >> 8, key & 15));
        }
    }

    void write(CompoundTag tag) {
        writeEntries(tag, CURRENT_TAG, entries);
        writeEntries(tag, SPEED_TAG, speeds);
    }

    private static void writeEntries(CompoundTag tag, String name, int[] entries) {
        if (entries.length != 0) {
            tag.putIntArray(name, entries.clone());
        }
    }

    static RiverCurrents read(CompoundTag tag) {
        int[] entries = tag.getIntArray(CURRENT_TAG).clone();
        if (entries.length == 0) {
            return EMPTY;
        }
        int[] speeds = tag.getIntArray(SPEED_TAG);
        if (speeds.length != entries.length || !inOrder(entries)) {
            speeds = NO_ENTRIES;
        }
        Arrays.sort(entries);
        return new RiverCurrents(entries, speeds.clone());
    }

    private static boolean inOrder(int[] entries) {
        for (int i = 1; i < entries.length; i++) {
            if (entries[i - 1] >= entries[i]) {
                return false;
            }
        }
        return true;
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
        private Int2IntMap speeds;

        void add(int x, int y, int z, int direction) {
            add(x, y, z, direction, Double.NaN);
        }

        void add(int x, int y, int z, int direction, double speed) {
            int pos = ChunkWaterPositions.key(x, y, z);
            directions.put(pos, direction);
            if (direction == STILL || !Double.isFinite(speed) || speed < 0) {
                if (speeds != null) {
                    speeds.remove(pos);
                }
                return;
            }
            if (speeds == null) {
                speeds = new Int2IntOpenHashMap();
                speeds.defaultReturnValue(MISSING_SPEED);
            }
            speeds.put(pos, Float.floatToIntBits((float) Math.min(speed, Float.MAX_VALUE)));
        }

        RiverCurrents build() {
            if (directions.isEmpty()) {
                return EMPTY;
            }
            int[] entries = ChunkWaterPositions.pack(directions, DIRECTION_BITS);
            return new RiverCurrents(entries, packSpeeds(entries));
        }

        private int[] packSpeeds(int[] entries) {
            if (speeds == null || speeds.isEmpty()) {
                return NO_ENTRIES;
            }
            int[] packed = new int[entries.length];
            for (int i = 0; i < entries.length; i++) {
                packed[i] = speeds.get(entries[i] >> DIRECTION_BITS);
            }
            return packed;
        }
    }
}
