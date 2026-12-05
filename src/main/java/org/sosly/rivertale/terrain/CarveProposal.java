package org.sosly.rivertale.terrain;

import javax.annotation.Nullable;

/** A bed, bank, or bounded face cut at one world-space column. */
public record CarveProposal(int x, int z, double bedY, double influence, boolean bedCeiling,
                            @Nullable BankProfile bank, @Nullable FaceCut face, @Nullable WaterFill water) {
    public CarveProposal(int x, int z, double bedY, double influence) {
        this(x, z, bedY, influence, false, null, null, null);
    }

    public static CarveProposal wetBed(int x, int z, double bedY, double influence, int waterY, int current) {
        return wetBed(x, z, bedY, influence, waterY, current, 0);
    }

    public static CarveProposal wetBed(int x, int z, double bedY, double influence, int waterY, int current, int surfaceLowering) {
        return new CarveProposal(x, z, bedY, influence, false, null, null, new WaterFill(waterY, current, surfaceLowering));
    }

    public static CarveProposal flood(int x, int z, int waterY, int still) {
        return wetBed(x, z, Double.NaN, 1, waterY, still);
    }

    public static CarveProposal bank(int x, int z, double referenceY, double distance, double reach) {
        return new CarveProposal(x, z, Double.NaN, 1, false, new BankProfile(referenceY, distance, reach), null, null);
    }

    public static CarveProposal face(int x, int z, int minY, int maxY) {
        return new CarveProposal(x, z, Double.NaN, 1, false, null, new FaceCut(minY, maxY), null);
    }

    public static CarveProposal wetFace(int x, int z, int minY, int maxY, int current) {
        return new CarveProposal(x, z, Double.NaN, 1, false, null, new FaceCut(minY, maxY), new WaterFill(maxY, current, 0));
    }

    public CarveProposal asBedCeiling() {
        return new CarveProposal(x, z, bedY, influence, true, null, null, water);
    }

    /** Inclusive block heights for a cut that leaves the rest of the column untouched. */
    public record FaceCut(int minY, int maxY) {}

    public record WaterFill(int topY, int current, int surfaceLowering) {}
}
