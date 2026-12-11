package org.sosly.rivertale.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellType;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.RiverSpline;

record WatershedPreview(List<List<Vec3>> paths, Map<CellPos, List<List<Vec3>>> waterlines) {
    static WatershedPreview build(Collection<ClientRegionCache.Region> regions, long seed, int seaLevel) {
        Map<CellPos, List<List<Vec3>>> planned = new HashMap<>();
        for (ClientRegionCache.Region region : regions) {
            planned.putAll(region.waterlines());
        }
        if (!planned.isEmpty()) {
            return new WatershedPreview(planned.values().stream().flatMap(List::stream).toList(), Map.copyOf(planned));
        }
        return fallback(regions, seed, seaLevel);
    }

    private static WatershedPreview fallback(Collection<ClientRegionCache.Region> regions, long seed, int seaLevel) {
        Map<CellPos, ClientRegionCache.Edge> edges = new HashMap<>();
        Map<CellPos, Feature> features = new HashMap<>();
        for (ClientRegionCache.Region region : regions) {
            region.edges().forEach(edge -> edges.put(edge.from(), edge));
            region.cells().forEach(cell -> features.put(cell.pos(), cell.displayType() == CellType.UNDERGROUND ? Feature.NONE : cell.feature()));
        }
        Map<CellPos, Cell> cells = new HashMap<>();
        Map<CellPos, List<Cell>> entries = new HashMap<>();
        Map<CellPos, Cell> exits = new HashMap<>();
        for (ClientRegionCache.Edge edge : edges.values()) {
            Cell from = cells.computeIfAbsent(edge.from(), pos -> cell(pos, edge.fromY(), features));
            Cell to = cells.computeIfAbsent(edge.to(), pos -> cell(pos, edge.toY(), features));
            entries.computeIfAbsent(to.pos(), pos -> new ArrayList<>()).add(from);
            exits.put(from.pos(), to);
        }
        entries.values().forEach(branches -> branches.sort(Comparator.comparingLong(cell -> cell.pos().toLong())));
        List<List<Vec3>> paths = new ArrayList<>();
        for (Cell cell : cells.values()) {
            List<Cell> incoming = entries.getOrDefault(cell.pos(), List.of());
            Optional<Cell> exit = Optional.ofNullable(exits.get(cell.pos()));
            for (RiverSpline spline : cell.feature().handler.buildWaterlineSplines(cell, incoming, exit, seed, seaLevel)) {
                paths.add(spline.previewPoints());
            }
        }
        return new WatershedPreview(paths, Map.of());
    }

    Optional<Vec3> exitAt(CellPos pos) {
        List<List<Vec3>> reaches = waterlines.get(pos);
        if (reaches == null || reaches.isEmpty()) {
            return Optional.empty();
        }
        List<Vec3> lastReach = reaches.get(reaches.size() - 1);
        return Optional.of(lastReach.get(lastReach.size() - 1));
    }

    private static Cell cell(CellPos pos, int y, Map<CellPos, Feature> features) {
        return new Cell(pos, Set.of(), List.of(), features.getOrDefault(pos, Feature.NONE), OptionalInt.of(y));
    }

}
