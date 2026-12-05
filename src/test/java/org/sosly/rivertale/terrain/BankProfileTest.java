package org.sosly.rivertale.terrain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BankProfileTest {
    @Test
    void channelReachScalesWithWidthWithinTheApprovedLimits() {
        assertEquals(8, BankProfile.channelReach(1.5));
        assertEquals(17, BankProfile.channelReach(8.5));
        assertEquals(32, BankProfile.channelReach(20));
    }

    @Test
    void changesFromValleyToGorgeAccordingToRiseAboveTheWaterline() {
        BankProfile profile = new BankProfile(80, 4, 16);
        assertEquals(81.5625, profile.targetY(90));
        assertEquals(85.90625, profile.targetY(98));
        assertEquals(93, profile.targetY(106));
        assertEquals(96, profile.targetY(112));
        assertEquals(185.90625, new BankProfile(180, 4, 16).targetY(198));
    }

    @Test
    void gorgeHasThreeBenchesAndMeetsTheGroundAtHalfTheValleyReach() {
        for (int bench = 1; bench <= 3; bench++) {
            double start = 4 * (bench - 1) + 2.5;
            double y = 80 + 12 * bench;
            assertEquals(y, new BankProfile(80, start, 32).targetY(128));
            assertEquals(y, new BankProfile(80, start + 1, 32).targetY(128));
        }
        assertEquals(128, new BankProfile(80, 16, 32).targetY(128));
        assertTrue(new BankProfile(80, 16, 32).targetY(90) < 90);
        assertEquals(90, new BankProfile(80, 32, 32).targetY(90));
        assertEquals(79, new BankProfile(80, 0, 32).targetY(79));
    }
}
