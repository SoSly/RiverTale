package org.sosly.rivertale.cell.feature;

import java.util.Arrays;
import net.minecraft.util.Mth;

/** Discrete perpendicular slices of the parabolic bed or falling groove. */
enum CrossSection {
    BED,
    FACE;

    private static final int DEPTH_SEARCH_STEPS = 9;
    private static final double DIAGONAL_SPACING = Math.sqrt(2);
    private static final double EPSILON = 1e-9;

    ChannelSection limit(ChannelSection usual, double wetRadius, double depth, double maxHalfWidth, double loss) {
        ChannelSection target = at(wetRadius, depth, maxHalfWidth);
        if (loss == 1 || keepsArea(usual, target, loss)) {
            return target;
        }
        double low = depth;
        double high = Math.max(depth, 2 * usual.depth() + 4);
        if (!keepsArea(usual, at(wetRadius, high, maxHalfWidth), loss)) {
            return usual;
        }
        for (int i = 0; i < DEPTH_SEARCH_STEPS; i++) {
            double mid = (low + high) / 2;
            if (keepsArea(usual, at(wetRadius, mid, maxHalfWidth), loss)) {
                high = mid;
            } else {
                low = mid;
            }
        }
        return at(wetRadius, high, maxHalfWidth);
    }

    private static ChannelSection at(double wetRadius, double depth, double maxHalfWidth) {
        return new ChannelSection(Math.min(maxHalfWidth, wetRadius / Math.sqrt(1 - 0.5 / depth)), depth);
    }

    boolean keepsArea(ChannelSection usual, ChannelSection changed, double loss) {
        if (changed.wetRadius() >= usual.wetRadius() && changed.depth() >= usual.depth()) {
            return true;
        }
        double[] before = raster(usual, 0);
        double[] after = raster(changed, this == FACE ? 1 : 0);
        return keepsArea(before, after, loss, 1) && keepsArea(before, after, loss, DIAGONAL_SPACING);
    }

    private boolean keepsArea(double[] before, double[] after, double loss, double spacing) {
        int largest = 0;
        for (double radius : before) {
            largest += Mth.ceil(2 * radius / spacing);
        }
        int smallest = 0;
        for (double radius : after) {
            smallest += Mth.ceil(2 * radius / spacing) - 1;
        }
        return enough(largest, smallest, loss) || (this == BED && keepsAreaAtEveryOffset(before, after, loss, spacing));
    }

    int waterBlocks(ChannelSection section, double offset) {
        return count(raster(section, this == FACE ? 0.5 : 0), offset, 1);
    }

    int wetDepth(ChannelSection section, double across) {
        double offset = across / section.halfWidth();
        double profile = 1 - offset * offset;
        if (profile * section.depth() <= 0.5) {
            return 0;
        }
        double depth = this == FACE ? SteepFace.OUTWARD_CLEARANCE + profile * (section.depth() + SteepFace.EXTRA_INWARD_DEPTH)
            : profile * section.depth();
        return Mth.ceil(depth - 0.5);
    }

    private double[] raster(ChannelSection section, double inwardOffset) {
        double depth = section.depth();
        double faceDepth = depth + SteepFace.EXTRA_INWARD_DEPTH;
        int layers = Mth.ceil(this == BED ? depth - 0.5 : faceDepth + SteepFace.OUTWARD_CLEARANCE - inwardOffset);
        double[] radii = new double[layers];
        for (int i = 0; i < layers; i++) {
            double fraction = this == BED ? (i + 0.5) / depth
                : Math.max(0, i - SteepFace.OUTWARD_CLEARANCE + inwardOffset) / faceDepth;
            double radius = section.halfWidth() * Math.sqrt(1 - fraction);
            radii[i] = this == BED ? radius : Math.min(radius, section.wetRadius());
        }
        return radii;
    }

    private static boolean keepsAreaAtEveryOffset(double[] before, double[] after, double loss, double spacing) {
        // A count changes only when a block centre crosses a wet edge. Check both edges and the intervals between them.
        if (!enough(count(before, 0, spacing), count(after, 0, spacing), loss)
            || !enough(count(before, 0.5, spacing), count(after, 0.5, spacing), loss)) {
            return false;
        }
        double[] breaks = new double[before.length + after.length + 2];
        breaks[1] = 0.5;
        int index = addOffsets(breaks, 2, before, spacing);
        addOffsets(breaks, index, after, spacing);
        Arrays.sort(breaks);
        double previous = 0;
        for (double next : breaks) {
            double middle = (previous + next) / 2;
            if (!enough(count(before, next, spacing), count(after, next, spacing), loss)
                || !enough(count(before, middle, spacing), count(after, middle, spacing), loss)) {
                return false;
            }
            previous = next;
        }
        return true;
    }

    private static int addOffsets(double[] breaks, int from, double[] radii, double spacing) {
        for (double radius : radii) {
            double remainder = radius / spacing - Mth.floor(radius / spacing);
            breaks[from++] = Math.min(remainder, 1 - remainder);
        }
        return from;
    }

    private static int count(double[] radii, double offset, double spacing) {
        int blocks = 0;
        for (double radius : radii) {
            double scaled = radius / spacing;
            blocks += Math.max(0, Mth.ceil(scaled - offset - EPSILON) + Mth.ceil(scaled + offset - EPSILON) - 1);
        }
        return blocks;
    }

    private static boolean enough(int before, int after, double loss) {
        return after + EPSILON >= (1 - loss) * before;
    }
}
