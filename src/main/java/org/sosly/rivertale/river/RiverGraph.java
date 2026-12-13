package org.sosly.rivertale.river;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellType;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.Boundary;
import org.sosly.rivertale.core.BoundaryType;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.metric.Store;
import org.sosly.rivertale.metric.Timer;
import org.sosly.rivertale.region.Region;
import org.sosly.rivertale.region.RegionExplorer;
import org.sosly.rivertale.region.RegionType;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.river.PreparedRiverData.Routing;
import org.sosly.rivertale.river.PreparedRiverData.Step;

final class RiverGraph implements TraceTerrain {
    private final Function<RegionPos, Collection<Region>> regionProvider;
    private final Function<RegionPos, Region> regionLoader;
    private final Function<RegionPos, RegionType> typeLoader;
    private final boolean directed;
    private final Map<RegionPos, RegionType> types = new HashMap<>();
    private final Function<CellPos, Cell> cellLoader;
    private final Map<RegionPos, Region> preparedRegions = new HashMap<>();
    private final Map<CellPos, CellData> preparedCells = new HashMap<>();
    private final Map<RegionPos, Routing> routing = new HashMap<>();
    private final Map<CellPos, List<Step>> moves = new HashMap<>();
    private final Map<CellPos, List<CellPos>> incoming = new HashMap<>();
    private final Map<RegionPos, List<CellPos>> sources = new HashMap<>();
    private final long fallbackDistanceSquared;
    private final int awayStepAllowance;
    private final int seaLevel;
    private final boolean enableNudging;
    private final int nudgingLimit;
    private final Map<CellPos, List<Step>> wallMoves = new HashMap<>();
    private final Map<CellPos, List<Step>> seaCuts = new HashMap<>();
    private final Map<LakePlan.Inlet, LakePlan> lakes = new HashMap<>();
    private final Map<CellPos, Map<CellPos, LakePlan>> lakeInlets = new HashMap<>();

    RiverGraph(Function<RegionPos, Region> regionLoader, Function<RegionPos, Collection<Region>> regionProvider,
               Function<CellPos, Cell> cellLoader, int fallback, int awayStepAllowance, int seaLevel) {
        this(regionLoader, pos -> regionLoader.apply(pos).type(), regionProvider, null, cellLoader, fallback, awayStepAllowance, seaLevel);
    }

    static RiverGraph directed(Function<RegionPos, Region> regionLoader, Function<RegionPos, RegionType> typeLoader,
                               Function<CellPos, List<FlowDirection>> borderFlow, Function<CellPos, Cell> cellLoader,
                               int fallback, int awayStepAllowance, int seaLevel) {
        return new RiverGraph(regionLoader, typeLoader, null, borderFlow, cellLoader, fallback, awayStepAllowance, seaLevel);
    }

    private RiverGraph(Function<RegionPos, Region> regionLoader, Function<RegionPos, RegionType> typeLoader,
                       Function<RegionPos, Collection<Region>> regionProvider, Function<CellPos, List<FlowDirection>> borderFlow,
                       Function<CellPos, Cell> cellLoader, int fallback, int awayStepAllowance, int seaLevel) {
        this.regionLoader = regionLoader;
        this.typeLoader = typeLoader;
        this.directed = regionProvider == null;
        this.regionProvider = directed ? pos -> RegionExplorer.downstream(pos, this::type, this::region, borderFlow) : regionProvider;
        this.cellLoader = cellLoader;
        this.fallbackDistanceSquared = (long) fallback * fallback;
        this.awayStepAllowance = awayStepAllowance;
        this.seaLevel = seaLevel;
        this.enableNudging = CommonConfig.get().enableNudging();
        this.nudgingLimit = CommonConfig.get().nudgingLimit();
    }

    Region region(RegionPos pos) {
        return preparedRegions.computeIfAbsent(pos, regionLoader);
    }

    @Override
    public RegionType type(RegionPos pos) {
        Region loaded = preparedRegions.get(pos);
        return loaded == null ? types.computeIfAbsent(pos, typeLoader) : loaded.type();
    }

    boolean canCross(RegionPos from, RegionPos to) {
        if (from.containsOutOfBoundsCells() || to.containsOutOfBoundsCells()) {
            return false;
        }
        if (from.equals(to)) {
            return type(from) != RegionType.OCEANIC;
        }
        long distance = Math.abs((long) from.x() - to.x()) + Math.abs((long) from.z() - to.z());
        return distance == 1 && type(from).drainsTo(type(to));
    }

    @Override
    public CellData cell(CellPos pos) {
        return preparedCells.computeIfAbsent(pos, key -> {
            Cell value = cellLoader.apply(key);
            return new CellData(value, value.averageEstimatedTerrainHeight());
        });
    }

    List<CellPos> sources(RegionPos pos) {
        return sources.computeIfAbsent(pos, key -> {
            Region region = region(key);
            if (!hasDestinations(key)) {
                return List.of();
            }
            List<CellPos> found = new ArrayList<>();
            for (CellPos cell : region.cells()) {
                if (cell(cell).feature().type == CellType.SOURCE) {
                    found.add(cell);
                }
            }
            return List.copyOf(found);
        });
    }

    PreparedRiverData terrain(Set<RegionPos> roots, List<Flowline> paths, Runnable checkCancelled) {
        Map<RegionPos, Region> regions = new HashMap<>();
        Map<CellPos, CellData> cells = new HashMap<>();
        for (RegionPos root : roots) {
            checkCancelled.run();
            Region region = region(root);
            regions.put(root, region);
            region.cells().forEach(pos -> cells.put(pos, cell(pos)));
        }
        for (Flowline path : paths) {
            path.cells().forEach(pos -> retain(pos, regions, cells, checkCancelled));
            path.lakes().forEach(lake -> lake.depths().keySet().forEach(pos -> retain(pos, regions, cells, checkCancelled)));
        }
        recordPreparationMetrics();
        return new PreparedRiverData(regions, cells, Map.of(), Map.of(), Map.of(), Map.of(), awayStepAllowance, seaLevel());
    }

    private void retain(CellPos pos, Map<RegionPos, Region> regions, Map<CellPos, CellData> cells, Runnable checkCancelled) {
        checkCancelled.run();
        regions.put(pos.getRegion(), region(pos.getRegion()));
        cells.put(pos, cell(pos));
    }

    private void recordPreparationMetrics() {
        Store.getDistribution(RiverPreparation.class, "regions").record(preparedRegions.size());
        Store.getDistribution(RiverPreparation.class, "cells").record(preparedCells.size());
        Store.getDistribution(RiverPreparation.class, "candidateCells").record(moves.size());
    }

    PreparedRiverData finish() {
        recordPreparationMetrics();
        Map<CellPos, List<Step>> preparedMoves = new HashMap<>(moves);
        wallMoves.forEach((from, walls) -> {
            List<Step> combined = new ArrayList<>(steps(from));
            for (Step wall : walls) {
                if (combined.stream().noneMatch(step -> step.pos().equals(wall.pos()))) {
                    combined.add(wall);
                    List<CellPos> previous = incoming.get(wall.pos());
                    if (previous != null && !previous.contains(from)) {
                        previous.add(from);
                    }
                }
            }
            preparedMoves.put(from, combined);
        });
        return new PreparedRiverData(preparedRegions, preparedCells, routing, preparedMoves, incoming, sources,
            awayStepAllowance, seaLevel, lakes, seaCuts);
    }

    @Override
    public Routing routing(RegionPos pos) {
        return routing.computeIfAbsent(pos, key -> {
            region(key);
            Timer.Record timer = Store.getTimer(RiverGraph.class, "routing").start();
            try {
                Collection<Region> regions = key.containsOutOfBoundsCells() ? List.of() : regionProvider.apply(key);
                regions.forEach(region -> preparedRegions.put(region.pos(), region));
                Map<RegionPos, Region> byPosition = new HashMap<>();
                regions.forEach(region -> byPosition.put(region.pos(), region));
                Set<RegionPos> destinations = downstreamRegions(key, byPosition);
                Set<RegionPos> allowed = new HashSet<>();
                for (RegionPos destination : destinations) {
                    if (canEnterRegion(byPosition.get(key), byPosition.get(destination))) {
                        allowed.add(destination);
                    }
                }
                Set<CellPos> termini = new HashSet<>();
                Set<CellPos> waterCells = new HashSet<>();
                Set<CellPos> oceanOutlets = new HashSet<>();
                for (Region region : regions) {
                    for (Boundary boundary : region.boundaries()) {
                        waterCells.add(boundary.water());
                        if (destinations.contains(region.pos()) && destinations.contains(boundary.land().getRegion())) {
                            termini.add(boundary.land());
                            if (boundary.type() == BoundaryType.OCEAN) {
                                oceanOutlets.add(boundary.land());
                            }
                        }
                    }
                }
                List<CellPos> ordered = termini.stream().sorted(Comparator.comparingInt(CellPos::x)
                    .thenComparingInt(CellPos::z)).toList();
                return new Routing(allowed, ordered, termini, waterCells, oceanOutlets);
            } finally {
                timer.stop();
            }
        });
    }

    private Set<RegionPos> downstreamRegions(RegionPos origin, Map<RegionPos, Region> regions) {
        if (!regions.containsKey(origin)) {
            return Set.of();
        }
        Set<RegionPos> found = new HashSet<>();
        ArrayDeque<RegionPos> pending = new ArrayDeque<>();
        found.add(origin);
        pending.add(origin);
        while (!pending.isEmpty()) {
            Region current = regions.get(pending.remove());
            for (FlowDirection direction : FlowDirection.D4) {
                Region neighbor = regions.get(current.pos().relative(direction));
                if (neighbor != null && canEnterRegion(current, neighbor) && found.add(neighbor.pos())) {
                    pending.add(neighbor.pos());
                }
            }
        }
        return found;
    }

    private boolean canEnterRegion(Region from, Region to) {
        if (from.pos().equals(to.pos())) {
            return true;
        }
        long distance = Math.abs((long) from.pos().x() - to.pos().x()) + Math.abs((long) from.pos().z() - to.pos().z());
        return distance == 1 && from.type().drainsTo(to.type());
    }

    List<CellPos> predecessors(CellPos target) {
        return incoming.computeIfAbsent(target, this::findPredecessors);
    }

    private List<CellPos> findPredecessors(CellPos target) {
        if (target.getRegion().containsOutOfBoundsCells()) {
            return List.of();
        }
        routing(target.getRegion());
        if (isDivide(target)) {
            return List.of();
        }
        List<CellPos> predecessors = new ArrayList<>();
        for (FlowDirection direction : FlowDirection.D8) {
            CellPos previous = target.relative(direction);
            if (directed && !canCross(previous.getRegion(), target.getRegion())) {
                continue;
            }
            if (steps(previous).stream().noneMatch(step -> step.pos().equals(target))) {
                continue;
            }
            if (!isDivide(previous)) {
                predecessors.add(previous);
            }
        }
        return predecessors;
    }

    @Override
    public int awayStepAllowance() {
        return awayStepAllowance;
    }

    boolean movesAway(CellPos from, CellPos to) {
        return steps(from).stream().anyMatch(step -> step.pos().equals(to) && !step.approaching());
    }

    boolean hasDestinations(RegionPos pos) {
        return !routing(pos).termini().isEmpty();
    }

    boolean isDivide(CellPos pos) {
        return cell(pos).feature() == Feature.DIVIDE;
    }

    private boolean isTerminus(CellPos pos) {
        return routing(pos.getRegion()).terminusCells().contains(pos);
    }

    List<Step> steps(CellPos pos) {
        return moves.computeIfAbsent(pos, key -> {
            Routing local = routing(key.getRegion());
            if (local.termini().isEmpty() || !allows(local, key) || isTerminus(key)) {
                return List.of();
            }
            return candidates(key, nearestTerminus(key), local);
        });
    }

    @Override
    public List<Step> traceSteps(CellPos pos, boolean walls) {
        List<Step> regular = steps(pos);
        if (!walls) {
            return regular;
        }
        List<Step> wall = wallSteps(pos);
        if (wall.isEmpty()) {
            return regular;
        }
        List<Step> combined = new ArrayList<>(regular);
        for (Step step : wall) {
            if (regular.stream().noneMatch(next -> next.pos().equals(step.pos()))) {
                combined.add(step);
            }
        }
        return combined;
    }

    @Override
    public int seaLevel() {
        return seaLevel;
    }

    @Override
    public List<Step> seaCuts(CellPos from) {
        if ((directed ? type(from.getRegion()) : region(from.getRegion()).type()) != RegionType.COASTAL) {
            return List.of();
        }
        return seaCuts.computeIfAbsent(from, this::coastalCandidates);
    }

    private List<Step> coastalCandidates(CellPos from) {
        Routing local = routing(from.getRegion());
        if (local.oceanOutlets().isEmpty() || !allows(local, from) || local.oceanOutlets().contains(from)) {
            return List.of();
        }
        CellPos target = local.oceanOutlets().stream().min(Comparator.<CellPos>comparingLong(outlet -> distanceSquared(from, outlet))
            .thenComparingInt(CellPos::x).thenComparingInt(CellPos::z)).orElseThrow();
        long distance = distanceSquared(from, target);
        List<Step> cuts = new ArrayList<>();
        for (FlowDirection direction : FlowDirection.D8) {
            CellPos next = from.relative(direction);
            if (makesProgress(next, target, distance, local)) {
                cuts.add(new Step(next, 0, true));
            }
        }
        cuts.sort(Comparator.comparingInt(step -> cell(step.pos()).height()));
        return List.copyOf(cuts);
    }

    boolean entersDepression(CellPos from, CellPos to) {
        return cell(to).height() < cell(from).height() && cell(to).flowDirections().isEmpty() && !isTerminus(to);
    }

    List<Step> wallSteps(CellPos from) {
        return wallMoves.computeIfAbsent(from, pos -> {
            if (!enableNudging || !hasDestinations(pos.getRegion()) || isTerminus(pos)) {
                return List.of();
            }
            Routing local = routing(pos.getRegion());
            if (directed && !allows(local, pos)) {
                return List.of();
            }
            CellPos target = nearestTerminus(pos);
            long distance = distanceSquared(pos, target);
            List<Step> walls = new ArrayList<>();
            for (FlowDirection dir : FlowDirection.D8) {
                CellPos next = pos.relative(dir);
                if (!makesProgress(next, target, distance, local) || isDivide(next)) {
                    continue;
                }
                long rise = (long) cell(next).height() - cell(pos).height();
                if (rise >= 0 && rise <= nudgingLimit) {
                    walls.add(new Step(next, rise, true, true));
                }
            }
            walls.sort(Comparator.comparingLong(Step::nudgingRise).thenComparingLong(step -> distanceSquared(step.pos(), target)));
            return walls;
        });
    }

    @Override
    public List<LakePlan> lakesAt(CellPos entry) {
        return List.copyOf(lakeInlets(entry).values());
    }

    Map<CellPos, LakePlan> lakeInlets(CellPos entry) {
        return lakeInlets.computeIfAbsent(entry, this::findLakeInlets);
    }

    private Map<CellPos, LakePlan> findLakeInlets(CellPos entry) {
        if (CommonConfig.get().maxLakeCells() == 0 || !cell(entry).flowDirections().isEmpty() || isTerminus(entry)) {
            return Map.of();
        }
        Map<CellPos, LakePlan> plans = new HashMap<>();
        for (FlowDirection direction : FlowDirection.D8) {
            CellPos from = entry.relative(direction);
            if (!canCross(from.getRegion(), entry.getRegion())) {
                continue;
            }
            for (Step step : steps(from)) {
                if (!step.pos().equals(entry)) {
                    continue;
                }
                LakePlan plan = lake(from, step);
                if (plan != null) {
                    plans.put(from, plan);
                }
            }
        }
        return Map.copyOf(plans);
    }

    @Override
    public LakePlan lake(CellPos from, Step step) {
        CellPos entry = step.pos();
        int cap = CommonConfig.get().maxLakeCells();
        if (cap == 0 || step.wall()) {
            return null;
        }
        int bottom = cell(entry).height();
        if (bottom >= cell(from).height() || isTerminus(entry) || !cell(entry).flowDirections().isEmpty()) {
            return null;
        }
        return lakes.computeIfAbsent(new LakePlan.Inlet(from, entry), key -> {
            List<Step> choices = steps(from);
            int ceiling = Integer.MAX_VALUE;
            for (int i = choices.indexOf(step) + 1; i < choices.size(); i++) {
                CellPos alternate = choices.get(i).pos();
                if (!isDivide(alternate) && cell(alternate).height() >= bottom) {
                    ceiling = cell(alternate).height();
                    break;
                }
            }
            List<LakeFill.Spill> exits = new ArrayList<>();
            LakeFill fill = new LakeFill(this::lakeNeighbors, pos -> cell(pos).height());
            LakeFill.Result result = fill.resolve(entry, ceiling, cap, spill -> {
                CellPos lip = spill.lip();
                if (isTerminus(lip) || steps(lip).stream().anyMatch(exit -> !spill.overFill().containsKey(exit.pos())
                    && !isDivide(exit.pos()) && cell(exit.pos()).height() < cell(lip).height())) {
                    exits.add(spill);
                }
                return false;
            });
            return new LakePlan(exits, result.closed());
        });
    }

    private List<CellPos> lakeNeighbors(CellPos from) {
        Routing local = routing(from.getRegion());
        List<CellPos> neighbors = new ArrayList<>();
        for (FlowDirection dir : FlowDirection.D8) {
            CellPos next = from.relative(dir);
            if (!next.getRegion().containsOutOfBoundsCells() && allows(local, next) && !isDivide(next)) {
                neighbors.add(next);
            }
        }
        return neighbors;
    }

    private CellPos nearestTerminus(CellPos from) {
        CellPos nearest = null;
        long bestDistance = Long.MAX_VALUE;
        for (CellPos terminus : routing(from.getRegion()).termini()) {
            long distance = distanceSquared(from, terminus);
            if (distance < bestDistance) {
                nearest = terminus;
                bestDistance = distance;
            }
        }
        return nearest;
    }

    private List<Step> candidates(CellPos current, CellPos target, Routing local) {
        long distance = distanceSquared(current, target);

        Map<CellPos, Step> candidates = new LinkedHashMap<>();
        CellData cell = cell(current);
        for (FlowDirection direction : cell.flowDirections()) {
            CellPos next = current.relative(direction);
            if (allows(local, next)) {
                candidates.put(next, new Step(next, 0, distanceSquared(next, target) < distance));
            }
        }

        if (enableNudging) {
            int currentHeight = cell.height();
            FlowDirection toward = FlowDirection.toward(current, target);
            for (FlowDirection direction : cell.flowDirections()) {
                CellPos next = current.relative(direction.rotateToward(toward));
                if (candidates.containsKey(next) || !makesProgress(next, target, distance, local)) {
                    continue;
                }
                long rise = (long) cell(next).height() - currentHeight;
                if (rise <= nudgingLimit) {
                    candidates.put(next, new Step(next, Math.max(0, rise), true));
                }
            }
        }
        if (distance <= fallbackDistanceSquared) {
            CellPos direct = forceTowardTerminus(current, target, distance, local);
            if (direct != null) {
                candidates.putIfAbsent(direct, new Step(direct, 0, true));
            }
        }
        return List.copyOf(candidates.values());
    }

    private CellPos forceTowardTerminus(CellPos current, CellPos target, long distance, Routing local) {
        CellPos nearest = null;
        long bestDistance = distance;
        for (FlowDirection direction : FlowDirection.D8) {
            CellPos next = current.relative(direction);
            if (!makesProgress(next, target, bestDistance, local)) {
                continue;
            }
            nearest = next;
            bestDistance = distanceSquared(next, target);
        }
        return nearest;
    }

    private boolean makesProgress(CellPos next, CellPos target, long distance, Routing local) {
        return distanceSquared(next, target) < distance && allows(local, next);
    }

    private boolean allows(Routing local, CellPos pos) {
        if (!local.allows(pos)) {
            return false;
        }
        if (!directed) {
            return true;
        }
        Cell cell = cell(pos).cell();
        return !cell.isOcean() && !cell.isBasin(seaLevel);
    }

    private static long distanceSquared(CellPos from, CellPos to) {
        long dx = (long) to.x() - from.x();
        long dz = (long) to.z() - from.z();
        return dx * dx + dz * dz;
    }
}
