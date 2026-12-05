package org.sosly.rivertale.terrain;

import javax.annotation.Nullable;

/** A bed, bank, or bounded face cut at one world-space column. */
public record CarveProposal(int x, int z, double bedY, double influence, boolean bedCeiling,
                            @Nullable BankProfile bank, @Nullable FaceCut face) {
    public CarveProposal(int x, int z, double bedY, double influence) {
        this(x, z, bedY, influence, false, null, null);
    }

    public static CarveProposal bank(int x, int z, double referenceY, double distance, double reach) {
        return new CarveProposal(x, z, Double.NaN, 1, false, new BankProfile(referenceY, distance, reach), null);
    }

    public static CarveProposal face(int x, int z, int minY, int maxY) {
        return new CarveProposal(x, z, Double.NaN, 1, false, null, new FaceCut(minY, maxY));
    }

    public CarveProposal asBedCeiling() {
        return new CarveProposal(x, z, bedY, influence, true, null, null);
    }

    /** Inclusive block heights for a cut that leaves the rest of the column untouched. */
    public record FaceCut(int minY, int maxY) {}
}
