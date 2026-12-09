package org.sosly.rivertale.river;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToIntFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellType;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.cell.feature.SteepFacePlanning;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.PreparedRiverData.CellData;

final class WaterlinePlanner {
    private WaterlinePlanner() {}

    static SubterraneanPlanner.Result plan(Watershed watershed, Map<CellPos, CellData> classified,
                                           ToIntFunction<BlockPos> ground, ToIntFunction<BlockPos> roofGround, int seaLevel, long seed,
                                           Map<CellPos, Integer> lakeSurfaces, ShoreOutlets outlets,
                                           Runnable checkCancelled) {
        List<CellPos> ordered = watershed.outletToSources();
        Collections.reverse(ordered);
        Map<CellPos, WaterlineReach> exits = new HashMap<>();
        Map<CellPos, List<WaterlineReach>> planned = new HashMap<>();
        for (CellPos pos : ordered) {
            checkCancelled.run();
            List<CellPos> upstream = watershed.upstream(pos).stream().sorted(Comparator.comparingLong(CellPos::toLong)).toList();
            Cell cell = classified.get(pos).cell();
            List<Cell> entries = upstream.stream().map(entry -> classified.get(entry).cell()).toList();
            Optional<Cell> exit = Optional.ofNullable(watershed.downstream(pos)).map(next -> classified.get(next).cell());
            CellPos sea = outlets.crossings().get(pos);
            if (exit.isEmpty() && sea != null) {
                exit = Optional.of(new Cell(sea, Set.of()).withCellY(seaLevel));
            }
            List<RiverSpline> paths = cell.feature().handler.buildWaterlineSplines(cell, entries, exit, seed, seaLevel);
            if (exit.isEmpty()) {
                paths = outlets.connect(cell, paths, seaLevel);
            }
            List<WaterlineReach> reaches;
            if (lakeSurfaces.containsKey(pos)) {
                reaches = planLake(paths, upstream, exits, ground, seaLevel, cell.cellY().orElseThrow(), exit.isPresent());
            } else {
                List<WaterlineReach> entering = upstream.stream().filter(exits::containsKey).map(exits::get).toList();
                double entranceY = join(entering);
                ToIntFunction<BlockPos> terrain = spillCrossings(pos, upstream, lakeSurfaces, ground);
                reaches = planCell(paths, terrain, seaLevel, entranceY);
            }
            if (!reaches.isEmpty()) {
                planned.put(pos, List.copyOf(reaches));
                if (exit.isPresent()) {
                    exits.put(pos, reaches.get(reaches.size() - 1));
                }
            }
        }
        Map<CellPos, Integer> standingWater = new HashMap<>(lakeSurfaces);
        outlets.water().forEach((cell, top) -> {
            if (top.getY() >= seaLevel) {
                standingWater.merge(cell, top.getY() + 1, Math::max);
            }
        });
        extendLakesUpriver(watershed, planned, standingWater, seaLevel, checkCancelled);
        SubterraneanPlanner.Result tunnels = SubterraneanPlanner.plan(watershed, planned, ground, roofGround, lakeSurfaces.keySet(),
            seed, pos -> canStartSwallet(classified.get(pos)), checkCancelled);
        Map<CellPos, List<RiverSpline>> surfaces = SurfaceTaperPlanner.plan(watershed, tunnels.waterlines(), checkCancelled);
        Map<CellPos, List<RiverSpline>> fitted = SteepFacePlanning.fit(surfaces, watershed, pos -> classified.get(pos).cell(),
            roofGround, checkCancelled);
        return new SubterraneanPlanner.Result(fitted, tunnels.features());
    }

    private static boolean canStartSwallet(@Nullable CellData data) {
        if (data == null) {
            return true;
        }
        Feature feature = data.feature();
        return feature.type != CellType.SOURCE && feature != Feature.WATERFALL;
    }

    private static void extendLakesUpriver(Watershed watershed, Map<CellPos, List<WaterlineReach>> planned,
                                           Map<CellPos, Integer> lakeSurfaces, int seaLevel, Runnable checkCancelled) {
        if (lakeSurfaces.isEmpty()) {
            return;
        }
        Map<CellPos, Integer> minimums = new HashMap<>();
        for (CellPos pos : watershed.outletToSources()) {
            checkCancelled.run();
            Integer surface = lakeSurfaces.get(pos);
            if (surface == null) {
                surface = minimums.get(watershed.downstream(pos));
                if (surface == null) {
                    continue;
                }
            }
            minimums.put(pos, surface);
            double waterY = RiverSpline.waterlineY(surface, seaLevel);
            for (WaterlineReach path : planned.getOrDefault(pos, List.of())) {
                path.raiseTo(waterY);
            }
        }
    }

    private static List<WaterlineReach> planLake(List<RiverSpline> paths, List<CellPos> upstream, Map<CellPos, WaterlineReach> exits,
                                                 ToIntFunction<BlockPos> ground, int seaLevel, int surface, boolean hasExit) {
        List<WaterlineReach> reaches = new ArrayList<>();
        for (int i = 0; i < upstream.size(); i++) {
            WaterlineReach previous = exits.get(upstream.get(i));
            double entrance = previous == null ? Double.POSITIVE_INFINITY : previous.endY();
            WaterlineReach inlet = new WaterlineReach(paths.get(i), ground, seaLevel, entrance);
            if (previous != null) {
                previous.lowerEnd(inlet.pointAt(0).y);
            }
            reaches.add(inlet);
        }
        if (hasExit) {
            reaches.add(new WaterlineReach(paths.get(paths.size() - 1), ignored -> surface, seaLevel, Double.POSITIVE_INFINITY));
        }
        return reaches;
    }

    private static ToIntFunction<BlockPos> spillCrossings(CellPos pos, List<CellPos> upstream, Map<CellPos, Integer> lakeSurfaces,
                                                             ToIntFunction<BlockPos> ground) {
        Map<BlockPos, Integer> sills = new HashMap<>();
        for (CellPos entry : upstream) {
            Integer surface = lakeSurfaces.get(entry);
            if (surface != null) {
                sills.put(entry.getCrossingBlockPosition(pos, 0), surface);
            }
        }
        return sills.isEmpty() ? ground : point -> Math.max(ground.applyAsInt(point), sills.getOrDefault(point, Integer.MIN_VALUE));
    }

    static List<WaterlineReach> planCell(List<RiverSpline> paths, ToIntFunction<BlockPos> ground, int seaLevel, double entranceY) {
        Map<Join, List<WaterlineReach>> endpoints = new HashMap<>();
        List<WaterlineReach> reaches = new ArrayList<>();
        for (RiverSpline path : paths) {
            List<WaterlineReach> upstream = endpoints.getOrDefault(Join.at(path.pointAt(0)), List.of());
            double limit = Math.min(entranceY, join(upstream));
            WaterlineReach reach = new WaterlineReach(path, ground, seaLevel, limit);
            double startY = reach.pointAt(0).y;
            upstream.forEach(previous -> previous.lowerEnd(startY));
            reaches.add(reach);
            endpoints.computeIfAbsent(Join.at(path.pointAt(1)), key -> new ArrayList<>()).add(reach);
        }
        endpoints.values().forEach(WaterlinePlanner::join);
        return reaches;
    }

    private static double join(List<WaterlineReach> upstream) {
        double minimum = upstream.stream().mapToDouble(WaterlineReach::endY).min().orElse(Double.POSITIVE_INFINITY);
        upstream.forEach(reach -> reach.lowerEnd(minimum));
        return minimum;
    }

    private record Join(long x, long z) {
        private static Join at(Vec3 point) {
            return new Join(Math.round(point.x * 1_000_000), Math.round(point.z * 1_000_000));
        }
    }
}
