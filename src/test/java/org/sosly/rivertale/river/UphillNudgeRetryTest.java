package org.sosly.rivertale.river;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.river.PreparedRiverData.Routing;
import org.sosly.rivertale.river.PreparedRiverData.Step;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UphillNudgeRetryTest {
    private final CellPos fork = new CellPos(0, 0);
    private final CellPos dip = new CellPos(1, 0);
    private final CellPos rise = new CellPos(2, 0);
    private final CellPos alternate = new CellPos(1, 1);
    private final CellPos third = new CellPos(0, 1);
    private final CellPos outlet = new CellPos(3, 1);
    private final Map<CellPos, CellData> cells = new HashMap<>();
    private final Map<CellPos, List<Step>> moves = new HashMap<>();
    private final Map<LakePlan.Inlet, LakePlan> lakes = new HashMap<>();

    @Test
    void retriesTheDownhillForkEvenAfterALargeDrop() {
        originalWithClimb();
        cell(alternate, 130, step(outlet));

        assertEquals(List.of(fork, alternate, outlet), trace().cells());
    }

    @Test
    void aFailedTrialResumesTheNudgeWithoutTryingAThirdBranch() {
        originalWithClimb();
        cell(fork, 150, step(dip), step(alternate), step(third));
        cell(alternate, 130);
        cell(third, 140, step(outlet));

        assertEquals(List.of(fork, dip, rise, outlet), trace().cells());
    }

    @Test
    void aTrialCanKeepGoingBeyondTheOrdinaryBacktrackDistance() {
        originalWithClimb();
        CellPos corner = new CellPos(1, 2);
        CellPos south = new CellPos(2, 2);
        CellPos southEast = new CellPos(3, 2);
        CellPos east = new CellPos(4, 2);
        CellPos north = new CellPos(4, 1);
        cell(alternate, 130, step(corner));
        cell(corner, 125, step(south));
        cell(south, 120, step(southEast));
        cell(southEast, 115, step(east));
        cell(east, 110, step(north));
        cell(north, 105, step(outlet));

        assertEquals(List.of(fork, alternate, corner, south, southEast, east, north, outlet), trace().cells());
    }

    @Test
    void anAlternatesUphillNudgeRetriesItsOwnPreviousFork() {
        originalWithClimb();
        CellPos otherDip = new CellPos(2, 1);
        CellPos otherRise = new CellPos(3, 0);
        CellPos otherAlternate = new CellPos(2, 2);
        cell(alternate, 130, step(otherDip), step(otherAlternate));
        cell(otherDip, 80, new Step(otherRise, 1, true));
        cell(otherRise, 81);
        cell(otherAlternate, 120, step(outlet));

        assertEquals(List.of(fork, alternate, otherAlternate, outlet), trace().cells());
    }

    @Test
    void aNestedRetryDoesNotRetryTheAlreadyTriedBranchAtTheSameFork() {
        originalWithClimb();
        CellPos otherRise = new CellPos(2, 1);
        cell(fork, 150, step(dip), step(alternate), step(third));
        cell(alternate, 130, new Step(otherRise, 1, true));
        cell(otherRise, 131);
        cell(third, 140, step(outlet));

        assertEquals(List.of(fork, third, outlet), trace().cells());
    }

    @Test
    void doesNotLookTwoCellsBackForAFork() {
        originalWithClimb();
        CellPos middle = new CellPos(0, 1);
        cell(fork, 150, step(middle), step(alternate));
        cell(middle, 145, step(dip));
        cell(alternate, 130, step(outlet));

        assertEquals(List.of(fork, middle, dip, rise, outlet), trace().cells());
    }

    @Test
    void anUphillStepWithoutANudgeDoesNotTriggerARetry() {
        originalWithClimb();
        cell(dip, 100, step(rise));
        cell(alternate, 130, step(outlet));

        assertEquals(List.of(fork, dip, rise, outlet), trace().cells());
    }

    @Test
    void flatAndDownhillStepsDoNotTriggerARetry() {
        originalWithClimb();
        cell(dip, 101, step(rise));
        cell(alternate, 130, step(outlet));
        assertEquals(List.of(fork, dip, rise, outlet), trace().cells());

        cell(dip, 102, step(rise));
        assertEquals(List.of(fork, dip, rise, outlet), trace().cells());
    }

    @Test
    void anAlternateEndingInAClosedBasinDoesNotReplaceTheNudge() {
        originalWithClimb();
        cell(alternate, 130);
        lakes.put(new LakePlan.Inlet(fork, alternate), new LakePlan(List.of(), Map.of(alternate, 4)));

        Flowline route = trace();
        assertEquals(List.of(fork, dip, rise, outlet), route.cells());
        assertTrue(route.lakes().isEmpty());
    }

    @Test
    void aTrialCanConfirmDrainageThroughALakeSpill() {
        originalWithClimb();
        CellPos lip = new CellPos(2, 1);
        cell(alternate, 130);
        cell(lip, 134, step(outlet));
        Map<CellPos, Integer> depths = Map.of(alternate, 4);
        LakeFill.Spill spill = new LakeFill.Spill(List.of(alternate, lip), depths);
        lakes.put(new LakePlan.Inlet(fork, alternate), new LakePlan(List.of(spill), depths));

        Flowline route = trace();
        assertEquals(List.of(fork, alternate, lip, outlet), route.cells());
        assertEquals(List.of(new Flowline.Lake(Feature.KETTLE, depths)), route.lakes());
    }

    private void originalWithClimb() {
        cell(fork, 150, step(dip), step(alternate));
        cell(dip, 100, new Step(rise, 1, true));
        cell(rise, 101, step(outlet));
    }

    private Step step(CellPos pos) {
        return new Step(pos, 0, true);
    }

    private void cell(CellPos pos, int height, Step... steps) {
        cells.put(pos, new CellData(new Cell(pos, Set.of()), height));
        moves.put(pos, List.of(steps));
    }

    private Flowline trace() {
        cell(outlet, 63);
        RegionPos region = fork.getRegion();
        var routing = new Routing(Set.of(region), List.of(outlet), Set.of(outlet), Set.of());
        var data = new PreparedRiverData(Map.of(), cells, Map.of(region, routing), moves, Map.of(), Map.of(), 1, 63, lakes);
        return new FlowlineTracer(data).trace(fork);
    }
}
