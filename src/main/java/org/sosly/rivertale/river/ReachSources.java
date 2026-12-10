package org.sosly.rivertale.river;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.sosly.rivertale.cell.CellType;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.river.PreparedRiverData.Step;

final class ReachSources {
    private final RiverGraph graph;
    private final Runnable checkCancelled;
    private final Map<Mode, Map<CellPos, Integer>> visited = new EnumMap<>(Mode.class);
    private final Map<CellPos, Set<CellPos>> spills = new HashMap<>();
    private final int lakeCap = CommonConfig.get().maxLakeCells();
    private final int nudgingLimit = CommonConfig.get().nudgingLimit();

    ReachSources(RiverGraph graph, Runnable checkCancelled) {
        this.graph = graph;
        this.checkCancelled = checkCancelled;
        for (Mode mode : Mode.values()) {
            visited.put(mode, new HashMap<>());
        }
    }

    Set<CellPos> upstreamOf(Collection<CellPos> targets) {
        Set<CellPos> sources = new HashSet<>();
        ArrayDeque<Visit> pending = new ArrayDeque<>();
        targets.forEach(pos -> pending.add(new Visit(pos, 0, Mode.NATURAL)));
        while (!pending.isEmpty()) {
            checkCancelled.run();
            Visit current = pending.remove();
            CellPos pos = current.pos();
            if (!graph.canCross(pos.getRegion(), pos.getRegion()) || graph.isDivide(pos)) {
                continue;
            }
            Map<CellPos, Integer> states = visited.get(current.mode());
            if (states.getOrDefault(pos, Integer.MAX_VALUE) <= current.away()) {
                continue;
            }
            states.put(pos, current.away());
            if (current.mode() == Mode.NATURAL && graph.cell(pos).feature().type == CellType.SOURCE) {
                sources.add(pos);
            }
            for (FlowDirection direction : FlowDirection.D8) {
                CellPos before = pos.relative(direction);
                if (graph.canCross(before.getRegion(), pos.getRegion())) {
                    predecessors(current, before, pending);
                }
            }
            if (lakeCap > 0 && current.mode() != Mode.WALL) {
                spills.computeIfAbsent(pos, this::lakeInlets).forEach(inlet -> pending.add(new Visit(inlet, 0, Mode.NATURAL)));
            }
        }
        return sources;
    }

    private void predecessors(Visit current, CellPos before, ArrayDeque<Visit> pending) {
        CellPos target = current.pos();
        if (current.mode() != Mode.WALL && graph.seaCuts(before).stream().anyMatch(step -> step.pos().equals(target))) {
            pending.add(new Visit(before, 0, Mode.NATURAL));
        }
        for (Step step : graph.traceSteps(before, true)) {
            if (!step.pos().equals(target)) {
                continue;
            }
            int away = step.approaching() ? 0 : current.away() + 1;
            if (away > graph.awayStepAllowance()) {
                continue;
            }
            if (step.wall()) {
                pending.add(new Visit(before, away, Mode.WALL));
            } else if (current.mode() == Mode.NATURAL || graph.entersDepression(before, target)) {
                pending.add(new Visit(before, away, Mode.NATURAL));
            } else if (retainsWall(before, step)) {
                pending.add(new Visit(before, away, Mode.WALL));
            }
        }
    }

    private boolean retainsWall(CellPos before, Step step) {
        int rise = graph.cell(step.pos()).height() - graph.cell(before).height();
        return step.approaching() && rise >= 0 && rise <= nudgingLimit;
    }

    private Set<CellPos> lakeInlets(CellPos target) {
        Set<CellPos> inlets = new HashSet<>();
        Set<CellPos> visited = new HashSet<>();
        ArrayDeque<LakeVisit> pending = new ArrayDeque<>();
        pending.add(new LakeVisit(target, 0));
        visited.add(target);
        while (!pending.isEmpty()) {
            checkCancelled.run();
            LakeVisit visit = pending.remove();
            graph.lakeInlets(visit.pos()).forEach((from, plan) -> {
                if (plan.closed().containsKey(target) || plan.spills().stream().anyMatch(spill -> spill.route().contains(target)
                    || spill.overFill().containsKey(target))) {
                    inlets.add(from);
                }
            });
            if (visit.distance() == lakeCap) {
                continue;
            }
            for (FlowDirection direction : FlowDirection.D8) {
                CellPos previous = visit.pos().relative(direction);
                if (graph.canCross(previous.getRegion(), visit.pos().getRegion()) && visited.add(previous)) {
                    pending.add(new LakeVisit(previous, visit.distance() + 1));
                }
            }
        }
        return inlets;
    }

    private enum Mode { NATURAL, WALL }

    private record Visit(CellPos pos, int away, Mode mode) {}

    private record LakeVisit(CellPos pos, int distance) {}
}
