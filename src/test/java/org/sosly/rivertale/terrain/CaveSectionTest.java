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
            wall.cutFace(x, 508, 140, cuts);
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
    void bothExposedFlanksHaveReliefBeyondTheRegularRiverBank() {
        BankProfile bank = new BankProfile(80, 4, 16);
        for (int z : List.of(-10, 10)) {
            Set<Integer> floors = new HashSet<>();
            for (int x = -16; x <= 16; x++) {
                CaveSection mouth = CaveSection.at(x, z, 10, 6, 5, 0, bank);
                List<CarveProposal> cuts = new ArrayList<>();
                mouth.cutFace(x, z, 140, cuts);
                int floor = cuts.get(0).face().minY() - 1;
                assertTrue(floor >= bank.referenceY());
                floors.add(floor);
            }
            assertTrue(floors.size() > 1);
            assertTrue(floors.stream().anyMatch(floor -> floor < bank.targetY(140)));
        }
    }
}
