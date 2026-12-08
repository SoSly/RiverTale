package org.sosly.rivertale.terrain;

import net.minecraft.util.Mth;

public record BankProfile(double referenceY, double distance, double reach, double maxCut) {
    public static final int MAX_CHANNEL_HALF_WIDTH = 16;
    public static final int MAX_CHANNEL_BANK_REACH = 2 * MAX_CHANNEL_HALF_WIDTH;
    public static final int BASIN_REACH = 16;
    private static final int VALLEY_RISE = 10;
    private static final int GORGE_RISE = 26;
    private static final int GORGE_BENCHES = 3;

    public BankProfile(double referenceY, double distance, double reach) {
        this(referenceY, distance, reach, Double.POSITIVE_INFINITY);
    }

    public static double channelReach(double halfWidth) {
        return Mth.clamp(2 * halfWidth, 8, MAX_CHANNEL_BANK_REACH);
    }

    public double targetY(int groundY) {
        double reference = Math.max(referenceY, groundY - maxCut);
        double rise = groundY - reference;
        if (rise <= 0 || distance >= reach) {
            return groundY;
        }
        double gorgeShare = smooth((rise - VALLEY_RISE) / (GORGE_RISE - VALLEY_RISE));
        double valley = smooth(distance / reach);
        double gorge = gorgeRise(distance / (reach / 2));
        return reference + rise * Mth.lerp(gorgeShare, valley, gorge);
    }

    private static double gorgeRise(double t) {
        double progress = Mth.clamp(t, 0, 1) * (GORGE_BENCHES + 1);
        int completed = Mth.floor(progress);
        double ramp = smooth(2 * (progress - completed));
        return (completed + ramp) / (GORGE_BENCHES + 1);
    }

    private static double smooth(double value) {
        double t = Mth.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
