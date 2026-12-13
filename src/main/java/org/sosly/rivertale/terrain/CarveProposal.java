package org.sosly.rivertale.terrain;

import javax.annotation.Nullable;

/** A bed, bank, or bounded face cut at one world-space column. */
public record CarveProposal(int x, int z, double bedY, double influence, boolean bedCeiling,
                            @Nullable BankProfile bank, @Nullable FaceCut face, @Nullable WaterFill water, int roofY,
                            @Nullable CaveSection cave, boolean lushCave) {
    public CarveProposal(int x, int z, double bedY, double influence) {
        this(x, z, bedY, influence, false, null, null, null, Integer.MAX_VALUE, null, false);
    }

    public static CarveProposal wetBed(int x, int z, double bedY, double influence, int waterY, int current) {
        return wetBed(x, z, bedY, influence, waterY, current, 0);
    }

    public static CarveProposal wetBed(int x, int z, double bedY, double influence, int waterY, int current, int surfaceLowering) {
        return tunnelBed(x, z, bedY, influence, waterY, current, surfaceLowering, Integer.MAX_VALUE);
    }

    public static CarveProposal tunnelBed(int x, int z, double bedY, double influence, int waterY, int current,
                                          int surfaceLowering, int roofY) {
        return new CarveProposal(x, z, bedY, influence, false, null, null, new WaterFill(waterY, current, surfaceLowering, false), roofY, null, false);
    }

    public static CarveProposal lakeBed(int x, int z, double bedY, double influence, int waterY, int still) {
        return new CarveProposal(x, z, bedY, influence, false, null, null, new WaterFill(waterY, still, 0, true), Integer.MAX_VALUE, null, false);
    }

    public static CarveProposal flood(int x, int z, int waterY, int still) {
        return wetBed(x, z, Double.NaN, 1, waterY, still);
    }

    public static CarveProposal bank(int x, int z, double referenceY, double distance, double reach) {
        return new CarveProposal(x, z, Double.NaN, 1, false, new BankProfile(referenceY, distance, reach), null, null,
            Integer.MAX_VALUE, null, false);
    }

    public static CarveProposal cave(int x, int z, CaveSection cave) {
        return new CarveProposal(x, z, Double.NaN, 1, false, null, null, null, Integer.MAX_VALUE, cave, false);
    }

    public static CarveProposal face(int x, int z, int minY, int maxY) {
        return new CarveProposal(x, z, Double.NaN, 1, false, null, new FaceCut(minY, maxY), null, Integer.MAX_VALUE, null, false);
    }

    public static CarveProposal wetFace(int x, int z, int minY, int maxY, int current) {
        return new CarveProposal(x, z, Double.NaN, 1, false, null, new FaceCut(minY, maxY), new WaterFill(maxY, current, 0, false), Integer.MAX_VALUE, null, false);
    }

    public CarveProposal withWaterSpeed(WaterSpeed speed) {
        return withFlow(speed, null);
    }

    public CarveProposal withFlow(WaterSpeed speed, @Nullable SurfaceFlow surfaceFlow) {
        if (water == null) {
            throw new IllegalStateException("A dry cut cannot carry water speed");
        }
        return new CarveProposal(x, z, bedY, influence, bedCeiling, bank, face,
            new WaterFill(water.topY(), water.current(), water.surfaceLowering(), water.lakeBowl(), speed, surfaceFlow), roofY, cave, lushCave);
    }

    public CarveProposal withWaterTop(int topY) {
        if (water == null) {
            throw new IllegalStateException("A dry cut cannot carry a water top");
        }
        return new CarveProposal(x, z, bedY, influence, bedCeiling, bank, face,
            new WaterFill(topY, water.current(), water.surfaceLowering(), water.lakeBowl(), water.speed(), water.surfaceFlow()), roofY, cave, lushCave);
    }

    public CarveProposal asBedCeiling() {
        return new CarveProposal(x, z, bedY, influence, true, null, null, water, roofY, null, lushCave);
    }

    public CarveProposal withLushCave() {
        return new CarveProposal(x, z, bedY, influence, bedCeiling, bank, face, water, roofY, cave, true);
    }

    /** Inclusive face interval. Water is placed only within this interval, even when the column is cleared to the sky. */
    public record FaceCut(int minY, int maxY) {}

    public record WaterFill(int topY, int current, int surfaceLowering, boolean lakeBowl, @Nullable WaterSpeed speed,
                            @Nullable SurfaceFlow surfaceFlow) {
        public WaterFill(int topY, int current, int surfaceLowering, boolean lakeBowl) {
            this(topY, current, surfaceLowering, lakeBowl, null, null);
        }
    }

    /** Width in blocks times representative surface speed in blocks per tick. */
    public record SurfaceFlow(double rate, boolean rapids) {}
}
