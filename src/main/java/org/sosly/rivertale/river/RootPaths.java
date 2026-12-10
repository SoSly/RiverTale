package org.sosly.rivertale.river;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.sosly.rivertale.cell.feature.Waterfall;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.terrain.BankProfile;
import org.sosly.rivertale.world.LakeFloodplain;

final class RootPaths {
    private static final Comparator<CellPos> CELL_ORDER = Comparator.comparingInt(CellPos::x).thenComparingInt(CellPos::z);
    private final Set<RegionPos> roots;
    private final RiverGraph graph;
    private final ReachSources incoming;
    private final Function<CellPos, Flowline> trace;
    private final Set<Flowline> selected = new HashSet<>();
    private final ArrayDeque<Flowline> pending = new ArrayDeque<>();
    private final Set<CellPos> reaches = new HashSet<>();
    private final Set<CellPos> squares = new HashSet<>();
    private final Map<CellPos, Set<Flowline>> pathsAt = new HashMap<>();
    private final Map<CellPos, Set<Flowline>> diagonalsAt = new HashMap<>();
    private final Runnable checkCancelled;
    private final int channelReach;
    private final boolean raisesUpstream;

    RootPaths(Set<RegionPos> roots, RiverGraph graph, Function<CellPos, Flowline> trace, Runnable checkCancelled) {
        this.roots = roots;
        this.graph = graph;
        this.incoming = new ReachSources(graph, checkCancelled);
        this.trace = trace;
        this.checkCancelled = checkCancelled;
        CommonConfig config = CommonConfig.get();
        int shore = config.cellBlocks() / 2 + 8 + BankProfile.MAX_CHANNEL_HALF_WIDTH + BankProfile.MAX_CHANNEL_BANK_REACH;
        channelReach = Math.max(shore, Waterfall.POOL_SEARCH_REACH);
        raisesUpstream = config.riseRunRatio() > 0 || config.maxLakeCells() > 0;
    }

    List<Flowline> select() {
        Set<CellPos> targets = new HashSet<>();
        for (RegionPos root : roots) {
            checkCancelled.run();
            targets.addAll(graph.region(root).cells());
        }
        reaches.addAll(targets);
        inspect(targets);
        while (!pending.isEmpty()) {
            checkCancelled.run();
            targets.clear();
            while (!pending.isEmpty()) {
                requestJunctions(pending.remove(), targets);
            }
            inspect(targets);
        }
        return selected.stream().sorted(Comparator.comparing(path -> path.cells().get(0), CELL_ORDER)).toList();
    }

    private void inspect(Set<CellPos> targets) {
        for (CellPos source : incoming.upstreamOf(targets).stream().sorted(CELL_ORDER).toList()) {
            checkCancelled.run();
            Flowline path = trace.apply(source);
            if (path.isValid() && !path.cells().isEmpty()) {
                index(path);
            }
        }
    }

    private void index(Flowline path) {
        for (CellPos cell : path.cells()) {
            index(cell, path, reaches, pathsAt);
        }
        path.lakes().forEach(lake -> lake.depths().keySet().forEach(cell -> index(cell, path, reaches, pathsAt)));
        for (int i = 1; i < path.cells().size(); i++) {
            CellPos square = square(path.cells().get(i - 1), path.cells().get(i));
            if (square != null) {
                index(square, path, squares, diagonalsAt);
            }
        }
    }

    private void index(CellPos pos, Flowline path, Set<CellPos> junctions, Map<CellPos, Set<Flowline>> paths) {
        paths.computeIfAbsent(pos, ignored -> new HashSet<>()).add(path);
        if (junctions.contains(pos)) {
            include(path);
        }
    }

    private void include(Flowline path) {
        if (selected.add(path)) {
            pending.add(path);
        }
    }

    private void requestJunctions(Flowline path, Set<CellPos> targets) {
        boolean supportsRoot = false;
        for (int i = 0; i < path.cells().size(); i++) {
            CellPos cell = path.cells().get(i);
            boolean near = affectsRoots(cell, channelReach);
            supportsRoot |= near;
            if (near || (supportsRoot && (raisesUpstream || canChangeOutlet(path, i)))) {
                junction(cell, targets);
            }
            if (i > 0 && supportsRoot) {
                crossing(path.cells().get(i - 1), cell, targets);
            }
        }
        path.lakes().forEach(lake -> lake.depths().keySet().forEach(cell -> {
            if (affectsRoots(cell, LakeFloodplain.SEARCH_REACH)) {
                junction(cell, targets);
            }
        }));
    }

    private boolean canChangeOutlet(Flowline path, int index) {
        if (index == path.cells().size() - 1) {
            return false;
        }
        CellPos chosen = path.cells().get(index + 1);
        return graph.steps(path.cells().get(index)).stream().anyMatch(step -> !step.pos().equals(chosen));
    }

    private boolean affectsRoots(CellPos cell, int reach) {
        for (RegionPos root : roots) {
            if (cell.getMinBlockX() < root.getMaxBlockX() + reach && cell.getMaxBlockX() > root.getMinBlockX() - reach
                && cell.getMinBlockZ() < root.getMaxBlockZ() + reach && cell.getMaxBlockZ() > root.getMinBlockZ() - reach) {
                return true;
            }
        }
        return false;
    }

    private void junction(CellPos cell, Set<CellPos> targets) {
        if (reaches.add(cell)) {
            pathsAt.getOrDefault(cell, Set.of()).forEach(this::include);
            targets.add(cell);
        }
    }

    private void crossing(CellPos from, CellPos to, Set<CellPos> targets) {
        CellPos square = square(from, to);
        if (square == null || !squares.add(square)) {
            return;
        }
        diagonalsAt.getOrDefault(square, Set.of()).forEach(this::include);
        targets.add(square);
        targets.add(square.relative(FlowDirection.EAST));
        targets.add(square.relative(FlowDirection.SOUTH));
        targets.add(square.relative(FlowDirection.SOUTHEAST));
    }

    private static CellPos square(CellPos from, CellPos to) {
        if (from.x() == to.x() || from.z() == to.z()) {
            return null;
        }
        return new CellPos(Math.min(from.x(), to.x()), Math.min(from.z(), to.z()));
    }
}
