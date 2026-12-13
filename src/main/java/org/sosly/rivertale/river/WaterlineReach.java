package org.sosly.rivertale.river;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

final class WaterlineReach implements SplineEncoding.Stored {
    private static final double SPACING = 4;

    private final RiverSpline path;
    private final double[] stations;
    private final double[] ceiling;
    private final double[] upstreamCeiling;
    private final double tailStartY;
    private final double naturalEndY;
    private double endLimit = Double.POSITIVE_INFINITY;
    private double minimum = Double.NEGATIVE_INFINITY;

    WaterlineReach(RiverSpline path, ToIntFunction<BlockPos> ground, int seaLevel, double inletLimit) {
        this.path = path;
        stations = stations(path);
        ceiling = new double[stations.length];
        upstreamCeiling = new double[stations.length];
        double limit = inletLimit;
        for (int i = 0; i < stations.length; i++) {
            Vec3 point = path.pointAt(stations[i]);
            int terrainY = ground.applyAsInt(BlockPos.containing(point.x, 0, point.z));
            ceiling[i] = RiverSpline.waterlineY(terrainY, seaLevel);
            limit = Math.min(limit, ceiling[i]);
            upstreamCeiling[i] = limit;
        }
        int last = stations.length - 1;
        tailStartY = Math.min(path.pointAt(stations[last - 1]).y, upstreamCeiling[last - 1]);
        naturalEndY = Math.min(path.pointAt(1).y, upstreamCeiling[last]);
    }

    private WaterlineReach(CompoundTag tag) {
        path = SplineEncoding.path(tag);
        stations = SplineEncoding.doubles(tag, "stations");
        ceiling = SplineEncoding.doubles(tag, "ceiling");
        upstreamCeiling = SplineEncoding.doubles(tag, "upstreamCeiling");
        if (stations.length < 2 || ceiling.length != stations.length || upstreamCeiling.length != stations.length) {
            throw new IllegalArgumentException("Invalid river waterline stations");
        }
        tailStartY = tag.getDouble("tailStartY");
        naturalEndY = tag.getDouble("naturalEndY");
        endLimit = tag.getDouble("endLimit");
        minimum = tag.getDouble("minimum");
    }

    static WaterlineReach decode(CompoundTag tag) {
        return new WaterlineReach(tag);
    }

    @Override
    public CompoundTag encode() {
        CompoundTag tag = SplineEncoding.tag("reach", path);
        SplineEncoding.putDoubles(tag, "stations", stations);
        SplineEncoding.putDoubles(tag, "ceiling", ceiling);
        SplineEncoding.putDoubles(tag, "upstreamCeiling", upstreamCeiling);
        tag.putDouble("tailStartY", tailStartY);
        tag.putDouble("naturalEndY", naturalEndY);
        tag.putDouble("endLimit", endLimit);
        tag.putDouble("minimum", minimum);
        return tag;
    }

    private static double[] stations(RiverSpline path) {
        Vec3 previous = path.pointAt(0);
        Vec3 end = path.pointAt(1);
        int steps = Math.max(16, Mth.ceil(2 * horizontalDistance(previous, end)));
        double distance = 0;
        double nextStation = SPACING;
        List<Double> points = new ArrayList<>();
        points.add(0.0);
        for (int i = 1; i <= steps; i++) {
            Vec3 point = path.pointAt((double) i / steps);
            double length = horizontalDistance(previous, point);
            double endDistance = distance + length;
            while (length > 0 && nextStation <= endDistance) {
                double t = (i - 1 + (nextStation - distance) / length) / steps;
                if (t < 1 - 1e-9) {
                    points.add(t);
                }
                nextStation += SPACING;
            }
            previous = point;
            distance = endDistance;
        }
        points.add(1.0);
        return points.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private static double horizontalDistance(Vec3 a, Vec3 b) {
        return Math.hypot(b.x - a.x, b.z - a.z);
    }

    double endY() {
        return Math.min(naturalEndY, endLimit);
    }

    void lowerEnd(double y) {
        if (y < endY()) {
            endLimit = y;
        }
    }

    void raiseTo(double y) {
        minimum = Math.max(minimum, y);
    }

    @Override
    public Vec3 pointAt(double t) {
        Vec3 point = path.pointAt(t);
        int index = Arrays.binarySearch(stations, t);
        if (index >= 0) {
            double y = index == stations.length - 1 ? endY() : Math.min(point.y, upstreamCeiling[index]);
            return new Vec3(point.x, Math.max(minimum, y), point.z);
        }
        int next = -index - 1;
        int previous = next - 1;
        double fraction = (t - stations[previous]) / (stations[next] - stations[previous]);
        double sampledCeiling = Mth.lerp(fraction, ceiling[previous], ceiling[next]);
        double y = Math.min(point.y, Math.min(upstreamCeiling[previous], sampledCeiling));
        if (next == stations.length - 1 && Double.isFinite(endLimit)) {
            y = Math.min(y, Mth.lerp(fraction, tailStartY, endLimit));
        }
        return new Vec3(point.x, Math.max(minimum, y), point.z);
    }

    @Override
    public List<Vec3> previewPoints() {
        List<Vec3> points = new ArrayList<>(stations.length + 2);
        points.add(pointAt(0));
        points.add(pointAt(stations[1] / 8));
        for (int i = 1; i < stations.length - 1; i++) {
            points.add(pointAt(stations[i]));
        }
        points.add(pointAt(1 - (1 - stations[stations.length - 2]) / 8));
        points.add(pointAt(1));
        return List.copyOf(points);
    }
}
