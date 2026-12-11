package org.sosly.rivertale.terrain;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveSectionTest {
    @Test
    void upperWallStepsBackWithoutUndercuttingItself() {
        BankProfile bank = new BankProfile(80, 0, 16);
        int previous = 80;
        for (int inward = 0; inward <= 20; inward++) {
            int x = -26 + inward;
            CaveSection wall = CaveSection.at(x, 508, 0, 6, 5, inward / 20.0, bank);
            List<CarveProposal> cuts = new ArrayList<>();
            wall.cutFace(x, 508, 140, bank.targetY(140), cuts);
            assertTrue(cuts.size() <= 1, "The wall has an isolated shelf at " + x);
            int surface = 140;
            if (!cuts.isEmpty()) {
                assertEquals(140, cuts.get(0).face().maxY());
                surface = cuts.get(0).face().minY() - 1;
            }
            assertTrue(surface >= previous);
            assertTrue(surface - previous <= 10, "The wall should step back rather than end in a sheer cut");
            previous = surface;
        }
        assertEquals(140, previous);
    }

    @Test
    void bothFlanksStartAtTheRiverBankAndHaveReliefFartherIntoTheMouth() {
        BankProfile bank = new BankProfile(80, 4, 16);
        double bankY = bank.targetY(140);
        for (int z : List.of(-10, 10)) {
            Set<Integer> floors = new HashSet<>();
            for (int x = -16; x <= 16; x++) {
                List<CarveProposal> cuts = new ArrayList<>();
                CaveSection.at(x, z, 10, 6, 5, 0, bank).cutFace(x, z, 140, bankY, cuts);
                assertEquals(Math.round(bankY) + 1, cuts.get(0).face().minY());
                cuts.clear();
                CaveSection.at(x, z, 10, 6, 5, 0.22, bank).cutFace(x, z, 140, bankY, cuts);
                floors.add(cuts.get(0).face().minY() - 1);
            }
            assertTrue(floors.size() > 1);
        }
    }

    @Test
    void sideOpeningStartsAboveTheBankAndReturnsToTheInteriorShelf() {
        BankProfile bank = new BankProfile(80, 2, 12);
        List<CarveProposal> cuts = new ArrayList<>();
        new CaveSection(0, bank, 8, 1).cutSide(0, 0, 100, 85, cuts);
        new CaveSection(1, bank, 8, 1).cutSide(0, 0, 100, 85, cuts);
        assertEquals(new CarveProposal.FaceCut(86, 88), cuts.get(0).face());
        assertEquals(new CarveProposal.FaceCut(82, 88), cuts.get(1).face());
    }
}
