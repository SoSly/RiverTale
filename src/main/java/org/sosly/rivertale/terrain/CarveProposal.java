package org.sosly.rivertale.terrain;

import javax.annotation.Nullable;

/** A bed or bank cut at one world-space column. */
public record CarveProposal(int x, int z, double bedY, double influence, boolean bedCeiling, @Nullable BankProfile bank) {
    public CarveProposal(int x, int z, double bedY, double influence) {
        this(x, z, bedY, influence, false, null);
    }

    public static CarveProposal bank(int x, int z, double referenceY, double distance, double reach) {
        return new CarveProposal(x, z, Double.NaN, 1, false, new BankProfile(referenceY, distance, reach));
    }

    public CarveProposal asBedCeiling() {
        return new CarveProposal(x, z, bedY, influence, true, null);
    }
}
