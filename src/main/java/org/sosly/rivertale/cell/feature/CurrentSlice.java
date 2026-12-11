package org.sosly.rivertale.cell.feature;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.terrain.WaterSpeed;

record CurrentSlice(double wetLeft, double wetRight, double outsideOfBend, double speedScale) {
    private static final double TICKS_PER_FLOW_BLOCK = 4;
    private static final double BED_WEIGHT = 0.6;
    private static final double BANK_WEIGHT = 0.4;
    private static final double BEND_WEIGHT = 0.6;
    private static final double AVERAGE_HEIGHT_WEIGHT = (1 + BED_WEIGHT) / 2;
    private static final double COLUMN_MARGIN = 2;
    private static final double EPSILON = 1e-9;

    static CurrentSlice measure(CrossSection cut, ChannelSection left, ChannelSection right, Vec3 center, Vec3 across,
                                double outsideOfBend, double flow) {
        double normalization = weightedArea(cut, left, right, center, across, outsideOfBend) * AVERAGE_HEIGHT_WEIGHT;
        double scale = normalization > 0 ? flow / (TICKS_PER_FLOW_BLOCK * normalization) : 0;
        return new CurrentSlice(left.wetRadius(), right.wetRadius(), outsideOfBend, scale);
    }

    private static double weightedArea(CrossSection cut, ChannelSection left, ChannelSection right, Vec3 center, Vec3 across,
                                       double outsideOfBend) {
        double distance = -right.wetRadius() - COLUMN_MARGIN;
        double end = left.wetRadius() + COLUMN_MARGIN;
        int x = Mth.floor(center.x + distance * across.x);
        int z = Mth.floor(center.z + distance * across.z);
        int stepX = across.x < 0 ? -1 : 1;
        int stepZ = across.z < 0 ? -1 : 1;
        double sum = 0;
        // A diagonal plane can cut several columns in one block of width; each contributes only the part it intersects.
        while (distance < end) {
            double nextX = nextColumn(center.x, across.x, x, stepX);
            double nextZ = nextColumn(center.z, across.z, z, stepZ);
            double exit = Math.min(end, Math.min(nextX, nextZ));
            double lateral = (x + 0.5 - center.x) * across.x + (z + 0.5 - center.z) * across.z;
            ChannelSection section = lateral < 0 ? right : left;
            double relative = lateral / section.wetRadius();
            sum += Math.max(0, exit - distance) * cut.wetDepth(section, lateral) * lateralWeight(relative, outsideOfBend);
            if (nextX <= exit + EPSILON) {
                x += stepX;
            }
            if (nextZ <= exit + EPSILON) {
                z += stepZ;
            }
            distance = exit;
        }
        return sum;
    }

    private static double nextColumn(double center, double axis, int column, int step) {
        return Math.abs(axis) > EPSILON ? (column + (step > 0 ? 1 : 0) - center) / axis : Double.POSITIVE_INFINITY;
    }

    WaterSpeed column(double across) {
        return new ColumnSpeed(atSurface(across));
    }

    double at(double across, double heightAboveBed) {
        return atSurface(across) * heightWeight(heightAboveBed);
    }

    private double atSurface(double across) {
        double relative = across / (across < 0 ? wetRight : wetLeft);
        return speedScale * lateralWeight(relative, outsideOfBend);
    }

    private static double lateralWeight(double relative, double outsideOfBend) {
        double offset = Mth.clamp(relative, -1, 1);
        return BANK_WEIGHT + (1 - BANK_WEIGHT) * (1 - offset * offset) * (1 + BEND_WEIGHT * outsideOfBend * offset);
    }

    private static double heightWeight(double heightAboveBed) {
        return Mth.lerp(Mth.clamp(heightAboveBed, 0, 1), BED_WEIGHT, 1);
    }

    private record ColumnSpeed(double surface) implements WaterSpeed {
        @Override
        public double at(int y, int bottom, int top) {
            return surface * heightWeight((y - bottom + 0.5) / (top - bottom + 1));
        }
    }
}
