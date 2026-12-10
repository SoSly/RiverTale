package org.sosly.rivertale.river;

import java.util.List;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.region.RegionType;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.river.PreparedRiverData.Routing;
import org.sosly.rivertale.river.PreparedRiverData.Step;

interface TraceTerrain {
    CellData cell(CellPos pos);

    RegionType type(RegionPos pos);

    Routing routing(RegionPos pos);

    List<Step> traceSteps(CellPos pos, boolean walls);

    List<Step> seaCuts(CellPos pos);

    LakePlan lake(CellPos from, Step step);

    List<LakePlan> lakesAt(CellPos entry);

    default boolean canSpillThrough(CellPos pos) {
        return true;
    }

    int awayStepAllowance();

    int seaLevel();
}
