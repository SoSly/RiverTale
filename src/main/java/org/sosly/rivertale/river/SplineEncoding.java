package org.sosly.rivertale.river;

import java.util.Arrays;
import java.util.BitSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.terrain.SteepFacePlanning;

public final class SplineEncoding {
    private SplineEncoding() {}

    public interface Stored extends RiverSpline {
        CompoundTag encode();
    }

    public static CompoundTag encode(RiverSpline spline) {
        if (spline instanceof Stored stored) {
            return stored.encode();
        }
        throw new IllegalArgumentException("Cannot save river spline: " + spline.getClass().getName());
    }

    public static RiverSpline decode(CompoundTag tag) {
        return switch (tag.getString("kind")) {
            case "reach" -> WaterlineReach.decode(tag);
            case "tunnel" -> SubterraneanPlanner.decodeTunnel(tag);
            case "taper" -> SurfaceTaperPlanner.decodeTaper(tag);
            case "fitted" -> SteepFacePlanning.decodeFitted(tag);
            case "run" -> RunSpline.decode(tag);
            default -> SplineShape.decode(tag);
        };
    }

    public static CompoundTag tag(String kind, RiverSpline path) {
        CompoundTag tag = new CompoundTag();
        tag.putString("kind", kind);
        tag.put("path", encode(path));
        return tag;
    }

    public static RiverSpline path(CompoundTag tag) {
        return decode(tag.getCompound("path"));
    }

    public static void putDoubles(CompoundTag tag, String key, double... values) {
        tag.putLongArray(key, Arrays.stream(values).mapToLong(Double::doubleToRawLongBits).toArray());
    }

    public static double[] doubles(CompoundTag tag, String key) {
        return Arrays.stream(tag.getLongArray(key)).mapToDouble(Double::longBitsToDouble).toArray();
    }

    public static void putVectors(CompoundTag tag, String key, Vec3... vectors) {
        double[] coordinates = new double[3 * vectors.length];
        for (int i = 0; i < vectors.length; i++) {
            coordinates[3 * i] = vectors[i].x;
            coordinates[3 * i + 1] = vectors[i].y;
            coordinates[3 * i + 2] = vectors[i].z;
        }
        putDoubles(tag, key, coordinates);
    }

    public static Vec3[] vectors(CompoundTag tag, String key) {
        double[] coordinates = doubles(tag, key);
        if (coordinates.length % 3 != 0) {
            throw new IllegalArgumentException("Invalid vector data: " + key);
        }
        Vec3[] vectors = new Vec3[coordinates.length / 3];
        for (int i = 0; i < vectors.length; i++) {
            vectors[i] = new Vec3(coordinates[3 * i], coordinates[3 * i + 1], coordinates[3 * i + 2]);
        }
        return vectors;
    }

    static void putFlags(CompoundTag tag, String key, boolean[] flags) {
        BitSet bits = new BitSet(flags.length);
        for (int i = 0; i < flags.length; i++) {
            bits.set(i, flags[i]);
        }
        tag.putLongArray(key, bits.toLongArray());
    }

    static boolean[] flags(CompoundTag tag, String key, int length) {
        BitSet bits = BitSet.valueOf(tag.getLongArray(key));
        boolean[] flags = new boolean[length];
        bits.stream().forEach(i -> flags[i] = true);
        return flags;
    }
}
