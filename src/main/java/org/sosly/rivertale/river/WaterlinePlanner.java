package org.sosly.rivertale.river;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.PreparedRiverData.CellData;

final class WaterlinePlanner {
    private WaterlinePlanner() {}

    static Map<CellPos, List<RiverSpline>> plan(Watershed watershed, Map<CellPos, CellData> classified,
                                                ToIntFunction<BlockPos> ground, int seaLevel, long seed, Runnable checkCancelled) {
        List<CellPos> ordered = watershed.outletToSources();
        Collections.reverse(ordered);
        Map<CellPos, WaterlineReach> exits = new HashMap<>();
        Map<CellPos, List<RiverSpline>> planned = new HashMap<>();
        for (CellPos pos : ordered) {
            checkCancelled.run();
            List<CellPos> upstream = watershed.upstream(pos).stream().sorted(Comparator.comparingLong(CellPos::toLong)).toList();
            List<WaterlineReach> entering = upstream.stream().filter(exits::containsKey).map(exits::get).toList();
            double entranceY = join(entering);
            Cell cell = classified.get(pos).cell();
            List<Cell> entries = upstream.stream().map(entry -> classified.get(entry).cell()).toList();
            Optional<Cell> exit = Optional.ofNullable(watershed.downstream(pos)).map(next -> classified.get(next).cell());
            List<RiverSpline> paths = cell.feature().handler.buildWaterlineSplines(cell, entries, exit, seed, seaLevel);
            List<WaterlineReach> reaches = planCell(paths, ground, seaLevel, entranceY);
            if (!reaches.isEmpty()) {
                planned.put(pos, List.copyOf(reaches));
                if (exit.isPresent()) {
                    exits.put(pos, reaches.get(reaches.size() - 1));
                }
            }
        }
        return SurfaceTaperPlanner.plan(watershed, planned, checkCancelled);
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
