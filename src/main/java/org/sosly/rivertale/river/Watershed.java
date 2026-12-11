package org.sosly.rivertale.river;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.cell.feature.Waterfall;
import org.sosly.rivertale.cell.feature.WaterfallHideout;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;

public class Watershed {
    private final Map<CellPos, CellPos> downstream;
    private final Map<CellPos, Set<CellPos>> upstream;
    private final Map<CellPos, Integer> upstreamCountCache;
    private final Map<CellPos, Cell> elevatedCells;
    private final Map<CellPos, Double> flows;
    private final Map<CellPos, List<RiverSpline>> waterlines;
    private final Map<CellPos, Set<CellTag>> tags;
    private final Map<CellPos, Double> plungePoolEnds;
    private final Map<CellPos, WaterfallHideout> hideouts;
    private final Set<CellPos> spillways;

    private Watershed(CellPos terminus, Map<CellPos, CellPos> links) {
        downstream = new HashMap<>();
        upstream = new HashMap<>();
        upstreamCountCache = new HashMap<>();
        elevatedCells = Map.of();
        flows = Map.of();
        waterlines = Map.of();
        tags = Map.of();
        plungePoolEnds = Map.of();
        hideouts = Map.of();
        spillways = Set.of();
        if (links.containsKey(terminus) || links.values().stream().anyMatch(value -> value == null)) {
            throw new IllegalArgumentException("Only nonterminal downstream links are accepted");
        }
        downstream.putAll(links);
        downstream.put(terminus, null);
        for (Map.Entry<CellPos, CellPos> link : links.entrySet()) {
            if (!downstream.containsKey(link.getValue())) {
                throw new IllegalArgumentException("Every downstream cell must belong to the watershed");
            }
            upstream.computeIfAbsent(link.getValue(), key -> new HashSet<>()).add(link.getKey());
        }
        List<CellPos> ordered = outletToSources();
        if (ordered.size() != downstream.size()) {
            throw new IllegalArgumentException("Every watershed cell must drain to its terminus");
        }
        Collections.reverse(ordered);
        for (CellPos cell : ordered) {
            int count = 0;
            for (CellPos tributary : upstream(cell)) {
                count += 1 + upstreamCountCache.get(tributary);
            }
            upstreamCountCache.put(cell, count);
        }
    }

    private Watershed(Watershed topology, Map<CellPos, Cell> elevatedCells, Map<CellPos, Double> flows,
                      Map<CellPos, List<RiverSpline>> waterlines, Map<CellPos, Set<CellTag>> tags,
                      Map<CellPos, Double> plungePoolEnds, Map<CellPos, WaterfallHideout> hideouts, Set<CellPos> spillways) {
        downstream = topology.downstream;
        upstream = topology.upstream;
        upstreamCountCache = topology.upstreamCountCache;
        this.elevatedCells = Map.copyOf(elevatedCells);
        this.flows = Map.copyOf(flows);
        this.waterlines = Map.copyOf(waterlines);
        this.tags = Map.copyOf(tags);
        this.plungePoolEnds = Map.copyOf(plungePoolEnds);
        this.hideouts = Map.copyOf(hideouts);
        this.spillways = Set.copyOf(spillways);
    }

    Map<CellPos, CellPos> links() {
        return Collections.unmodifiableMap(downstream);
    }

    Geometry geometry() {
        return new Geometry(elevatedCells, flows, waterlines, tags, plungePoolEnds, hideouts, spillways);
    }

    Watershed withGeometry(Geometry geometry) {
        return new Watershed(this, geometry.elevations(), geometry.flows(), geometry.waterlines(), geometry.tags(),
            geometry.plungePoolEnds(), geometry.hideouts(), geometry.spillways());
    }

    record Geometry(Map<CellPos, Cell> elevations, Map<CellPos, Double> flows, Map<CellPos, List<RiverSpline>> waterlines,
                    Map<CellPos, Set<CellTag>> tags, Map<CellPos, Double> plungePoolEnds, Map<CellPos, WaterfallHideout> hideouts,
                    Set<CellPos> spillways) {}

    public static Watershed fromLinks(CellPos terminus, Map<CellPos, CellPos> links) {
        return new Watershed(terminus, links);
    }

    Watershed withElevations(PreparedRiverData data, double riseRunRatio, ToIntFunction<BlockPos> crossingHeight) {
        return withElevations(data, riseRunRatio, crossingHeight, Map.of());
    }

    Watershed withElevations(PreparedRiverData data, double riseRunRatio, ToIntFunction<BlockPos> crossingHeight,
                             Map<CellPos, Integer> lakeSurfaces) {
        int floor = data.seaLevel() - 1;
        List<CellPos> ordered = outletToSources();
        Map<CellPos, Integer> fixed = new HashMap<>();
        Set<CellPos> outlets = new HashSet<>();
        lakeSurfaces.forEach((pos, level) -> {
            if (!contains(pos)) {
                return;
            }
            int surface = Math.max(data.seaLevel(), level);
            fixed.put(pos, surface);
            CellPos next = downstream(pos);
            if (next != null && !lakeSurfaces.containsKey(next)) {
                fixed.merge(next, surface, Math::min);
                outlets.add(pos);
            }
        });
        Map<CellPos, Integer> assigned = terrainElevations(data, floor, ordered, crossingHeight, fixed);
        if (riseRunRatio > 0) {
            applyMinimumGrade(assigned, floor, ordered, BigDecimal.valueOf(riseRunRatio), fixed);
        }
        Map<CellPos, Cell> cells = new HashMap<>();
        assigned.forEach((pos, height) -> cells.put(pos, data.cell(pos).cell().withCellY(height)));
        return new Watershed(this, cells, flows, waterlines, tags, plungePoolEnds, hideouts, outlets);
    }

    Watershed withFlowAccumulation(double sourceFlow, double flowPerCell) {
        List<CellPos> ordered = outletToSources();
        Map<CellPos, Double> assigned = new HashMap<>();
        for (int i = ordered.size() - 1; i >= 0; i--) {
            CellPos cell = ordered.get(i);
            Double incoming = assigned.get(cell);
            double flow = incoming == null ? sourceFlow : incoming + flowPerCell;
            assigned.put(cell, flow);
            CellPos next = downstream(cell);
            if (next != null) {
                assigned.merge(next, flow, Double::sum);
            }
        }
        return new Watershed(this, elevatedCells, assigned, waterlines, tags, plungePoolEnds, hideouts, spillways);
    }

    Watershed withWaterlines(Map<CellPos, PreparedRiverData.CellData> classified, ToIntFunction<BlockPos> ground,
                            int seaLevel, long seed, Runnable checkCancelled) {
        return withWaterlines(classified, ground, seaLevel, seed, Map.of(), Map.of(), checkCancelled);
    }

    Watershed withWaterlines(Map<CellPos, PreparedRiverData.CellData> classified, ToIntFunction<BlockPos> ground,
                            int seaLevel, long seed, Map<CellPos, Integer> lakeSurfaces, Map<CellPos, CellPos> seaCrossings,
                            Runnable checkCancelled) {
        return withWaterlines(classified, ground, seaLevel, seed, lakeSurfaces, new ShoreOutlets(seaCrossings, Map.of()),
            point -> lakeSurfaces.containsKey(new CellPos(point)), checkCancelled);
    }

    Watershed withWaterlines(Map<CellPos, PreparedRiverData.CellData> classified, ToIntFunction<BlockPos> ground,
                            int seaLevel, long seed, Map<CellPos, Integer> lakeSurfaces, ShoreOutlets outlets,
                            Predicate<BlockPos> lakeWater, Runnable checkCancelled) {
        SubterraneanPlanner.Result plan = WaterlinePlanner.plan(this, classified, ground, seaLevel, seed, lakeSurfaces,
            outlets, checkCancelled);
        Map<CellPos, Double> pools = planPlungePools(classified, plan, ground, lakeWater, seed, checkCancelled);
        Map<CellPos, WaterfallHideout> caves = new HashMap<>();
        plan.waterlines().forEach((pos, reaches) -> {
            if (classified.get(pos).feature() == Feature.WATERFALL && flows.containsKey(pos)
                && !plan.tags().getOrDefault(pos, Set.of()).contains(CellTag.SWALLET)) {
                checkCancelled.run();
                WaterfallHideout.plan(pos, reaches, flows.get(pos), seed, ground).ifPresent(cave -> caves.put(pos, cave));
            }
        });
        return new Watershed(this, elevatedCells, flows, plan.waterlines(), plan.tags(), pools, caves, spillways);
    }

    private Map<CellPos, Double> planPlungePools(Map<CellPos, PreparedRiverData.CellData> classified,
                                                SubterraneanPlanner.Result plan, ToIntFunction<BlockPos> ground,
                                                Predicate<BlockPos> lakeWater, long seed, Runnable checkCancelled) {
        Map<CellPos, Double> pools = new HashMap<>();
        int size = CommonConfig.get().cellBlocks();
        plan.waterlines().forEach((pos, reaches) -> {
            if (classified.get(pos).feature() != Feature.WATERFALL || !flows.containsKey(pos) || upstream(pos).size() != 1) {
                return;
            }
            checkCancelled.run();
            double inflow = flows.get(upstream(pos).iterator().next());
            boolean swallet = plan.tags().getOrDefault(pos, Set.of()).contains(CellTag.SWALLET);
            Waterfall.planPoolEnd(reaches, inflow, flows.get(pos), size, seed ^ pos.toLong(), ground, lakeWater, swallet, checkCancelled)
                .ifPresent(end -> pools.put(pos, end));
        });
        return pools;
    }

    public Optional<WaterfallHideout> waterfallHideout(CellPos cell) {
        return Optional.ofNullable(hideouts.get(cell));
    }

    public OptionalDouble plungePoolEnd(CellPos cell) {
        Double end = plungePoolEnds.get(cell);
        return end == null ? OptionalDouble.empty() : OptionalDouble.of(end);
    }

    public Set<CellTag> tags(@Nullable CellPos cell) {
        return cell == null ? Set.of() : tags.getOrDefault(cell, Set.of());
    }

    public boolean hasUnderground(CellPos cell) {
        return CellTag.dominantUnderground(tags(cell)).isPresent();
    }

    public List<RiverSpline> waterlineSplines(CellPos cell) {
        return waterlines.getOrDefault(cell, List.of());
    }

    public OptionalDouble channelGrade(CellPos cell) {
        double fall = 0;
        double run = 0;
        for (RiverSpline path : waterlineSplines(cell)) {
            var start = path.pointAt(0);
            var end = path.pointAt(1);
            fall += Math.max(0, start.y - end.y);
            run += Math.hypot(end.x - start.x, end.z - start.z);
        }
        return run > 0 ? OptionalDouble.of(fall / run) : OptionalDouble.empty();
    }

    public boolean hasSpillway(CellPos pos) {
        return spillways.contains(pos);
    }

    private Map<CellPos, Integer> terrainElevations(PreparedRiverData data, int floor, List<CellPos> ordered,
                                                    ToIntFunction<BlockPos> crossingHeight, Map<CellPos, Integer> fixed) {
        Map<CellPos, Integer> assigned = new HashMap<>();
        for (int i = ordered.size() - 1; i >= 0; i--) {
            CellPos cell = ordered.get(i);
            Integer level = fixed.get(cell);
            if (level != null) {
                assigned.put(cell, level);
                continue;
            }
            Set<CellPos> entries = upstream(cell);
            if (entries.isEmpty()) {
                assigned.put(cell, Math.max(floor, data.cell(cell).height()));
                continue;
            }
            int cellY = Integer.MAX_VALUE;
            for (CellPos tributary : entries) {
                int terrainY = crossingHeight.applyAsInt(tributary.getCrossingBlockPosition(cell, 0));
                int entryY = Math.min(Math.max(floor, terrainY), assigned.get(tributary));
                cellY = Math.min(cellY, entryY);
            }
            assigned.put(cell, cellY);
        }
        return assigned;
    }

    private void applyMinimumGrade(Map<CellPos, Integer> assigned, int floor, List<CellPos> ordered, BigDecimal ratio,
                                   Map<CellPos, Integer> fixed) {
        Grade sea = new Grade(floor, 0);
        Map<CellPos, Grade> grades = new HashMap<>();
        for (CellPos cell : ordered) {
            CellPos nextDownstream = downstream(cell);
            Grade downstreamGrade = nextDownstream == null ? sea : grades.get(nextDownstream);
            Grade grade = new Grade(downstreamGrade.anchorY(), downstreamGrade.steps() + 1);
            int minimumY = grade.minimumY(ratio);
            int terrainY = assigned.get(cell);
            if (fixed.containsKey(cell) || terrainY > minimumY) {
                grades.put(cell, new Grade(terrainY, 0));
            } else {
                grades.put(cell, grade);
                assigned.put(cell, minimumY);
            }
        }
    }

    private record Grade(int anchorY, int steps) {
        int minimumY(BigDecimal ratio) {
            return ratio.multiply(BigDecimal.valueOf(steps)).setScale(0, RoundingMode.FLOOR)
                .add(BigDecimal.valueOf(anchorY)).intValueExact();
        }
    }

    public Cell elevatedCell(CellPos pos) {
        return elevatedCells.get(pos);
    }

    public OptionalInt cellY(CellPos cell) {
        Cell elevated = elevatedCells.get(cell);
        return elevated == null ? OptionalInt.empty() : elevated.cellY();
    }

    public OptionalDouble flow(CellPos cell) {
        Double flow = flows.get(cell);
        return flow == null ? OptionalDouble.empty() : OptionalDouble.of(flow);
    }

    public List<CellPos> outletToSources() {
        List<CellPos> ordered = new ArrayList<>();
        ArrayDeque<CellPos> pending = new ArrayDeque<>();
        downstream.keySet().stream().filter(cell -> downstream.get(cell) == null)
            .sorted(Comparator.comparingInt(CellPos::x).thenComparingInt(CellPos::z)).forEach(pending::add);
        while (!pending.isEmpty()) {
            CellPos cell = pending.remove();
            ordered.add(cell);
            upstream(cell).stream().sorted(Comparator.comparingInt(CellPos::x).thenComparingInt(CellPos::z))
                .forEach(pending::add);
        }
        return ordered;
    }

    public Set<CellPos> upstream(CellPos cell) {
        return Collections.unmodifiableSet(upstream.getOrDefault(cell, Set.of()));
    }

    public CellPos downstream(CellPos cell) {
        return downstream.get(cell);
    }

    public int accumulation(CellPos cell) {
        return upstreamCountCache.getOrDefault(cell, 0);
    }

    public Set<CellPos> allCells() {
        return Collections.unmodifiableSet(downstream.keySet());
    }

    public boolean contains(CellPos cell) {
        return downstream.containsKey(cell);
    }

    public Optional<CellPos> terminus(CellPos cell) {
        if (!downstream.containsKey(cell)) {
            return Optional.empty();
        }

        CellPos current = cell;
        while (downstream.get(current) != null) {
            current = downstream.get(current);
        }
        return Optional.of(current);
    }
}
