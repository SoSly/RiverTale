package org.sosly.rivertale.river;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.PreparedRiverData.Step;

/** Identifies downstream searches that see the same barriers, regardless of how the river arrived. */
final class SpillSearch {
    private final TraceTerrain data;
    private final Runnable checkCancelled;

    SpillSearch(TraceTerrain data) {
        this(data, () -> { });
    }

    SpillSearch(TraceTerrain data, Runnable checkCancelled) {
        this.data = data;
        this.checkCancelled = checkCancelled;
    }

    Outlet outlet(CellPos lip, Set<CellPos> excluded) {
        Set<CellPos> barriers = new HashSet<>();
        Set<CellPos> visited = new HashSet<>();
        ArrayDeque<CellPos> pending = new ArrayDeque<>();
        visited.add(lip);
        pending.add(lip);
        boolean shore = false;
        while (!pending.isEmpty()) {
            checkCancelled.run();
            CellPos pos = pending.remove();
            if (data.routing(pos.getRegion()).terminusCells().contains(pos)) {
                shore = true;
                continue;
            }
            List<Step> steps = data.canSpillThrough(pos) ? data.traceSteps(pos, true) : List.of();
            for (Step step : steps) {
                if (!data.canSpillThrough(step.pos()) || data.cell(step.pos()).feature() == Feature.DIVIDE
                    || (pos.equals(lip) && data.cell(step.pos()).height() >= data.cell(lip).height())) {
                    continue;
                }
                if (excluded.contains(step.pos())) {
                    barriers.add(step.pos());
                } else if (visited.add(step.pos())) {
                    pending.add(step.pos());
                }
            }
            for (LakePlan lake : data.lakesAt(pos)) {
                for (CellPos member : lake.closed().keySet()) {
                    if (excluded.contains(member)) {
                        barriers.add(member);
                    }
                }
                for (LakeFill.Spill spill : lake.spills()) {
                    boolean blocked = false;
                    for (CellPos member : spill.overFill().keySet()) {
                        if (excluded.contains(member)) {
                            blocked = true;
                            barriers.add(member);
                        }
                    }
                    if (excluded.contains(spill.lip())) {
                        barriers.add(spill.lip());
                    } else if (!blocked && visited.add(spill.lip())) {
                        pending.add(spill.lip());
                    }
                }
            }
        }
        return new Outlet(lip, Set.copyOf(barriers), shore);
    }

    record Outlet(CellPos lip, Set<CellPos> barriers, boolean possibleShore) {
    }
}
