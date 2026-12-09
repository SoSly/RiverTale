package org.sosly.rivertale.terrain;

import javax.annotation.Nullable;

/** A bed, bank, or bounded face cut at one world-space column. */
public record CarveProposal(int x, int z, double bedY, double influence, boolean bedCeiling,
                            @Nullable BankProfile bank, @Nullable FaceCut face, @Nullable WaterFill water, int roofY,
                            @Nullable CaveSection cave) {
    public CarveProposal(int x, int z, double bedY, double influence) {
        this(x, z, bedY, influence, false, null, null, null, Integer.MAX_VALUE, null);
    }

    public static CarveProposal wetBed(int x, int z, double bedY, double influence, int waterY, int current) {
        return wetBed(x, z, bedY, influence, waterY, current, 0);
    }

    public static CarveProposal wetBed(int x, int z, double bedY, double influence, int waterY, int current, int surfaceLowering) {
        return tunnelBed(x, z, bedY, influence, waterY, current, surfaceLowering, Integer.MAX_VALUE);
    }

    public static CarveProposal tunnelBed(int x, int z, double bedY, double influence, int waterY, int current,
                                          int surfaceLowering, int roofY) {
        return new CarveProposal(x, z, bedY, influence, false, null, null, new WaterFill(waterY, current, surfaceLowering, false), roofY, null);
    }

    public static CarveProposal lakeBed(int x, int z, double bedY, double influence, int waterY, int still) {
        return new CarveProposal(x, z, bedY, influence, false, null, null, new WaterFill(waterY, still, 0, true), Integer.MAX_VALUE, null);
    }

    public static CarveProposal flood(int x, int z, int waterY, int still) {
        return wetBed(x, z, Double.NaN, 1, waterY, still);
    }

    public static CarveProposal bank(int x, int z, double referenceY, double distance, double reach) {
        return new CarveProposal(x, z, Double.NaN, 1, false, new BankProfile(referenceY, distance, reach), null, null,
            Integer.MAX_VALUE, null);
    }

    public static CarveProposal cave(int x, int z, CaveSection cave) {
        return new CarveProposal(x, z, Double.NaN, 1, false, null, null, null, Integer.MAX_VALUE, cave);
    }

    public static CarveProposal face(int x, int z, int minY, int maxY) {
        return new CarveProposal(x, z, Double.NaN, 1, false, null, new FaceCut(minY, maxY), null, Integer.MAX_VALUE, null);
    }

    public static CarveProposal wetFace(int x, int z, int minY, int maxY, int current) {
        return wetFace(x, z, new FaceCut(minY, maxY), current);
    }

    public static CarveProposal wetFace(int x, int z, FaceCut face, int current) {
        return new CarveProposal(x, z, Double.NaN, 1, false, null, face, new WaterFill(face.maxY(), current, 0, false), Integer.MAX_VALUE, null);
    }

    public CarveProposal asBedCeiling() {
        return new CarveProposal(x, z, bedY, influence, true, null, null, water, roofY, null);
    }

    /** Inclusive face interval. Open surface columns also remove the cap above their highest wet interval. */
    public record FaceCut(int minY, int maxY, boolean openSurface) {
        public FaceCut(int minY, int maxY) {
            this(minY, maxY, false);
        }
    }

    public record WaterFill(int topY, int current, int surfaceLowering, boolean lakeBowl) {}
}
