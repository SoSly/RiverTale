package org.sosly.rivertale.region;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import org.sosly.rivertale.cell.CellCache;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.density.SampleCache;

public class RegionExplorer {

    public static Set<Region> discover(BlockPos blockPos) {
        RegionPos regionPos = new RegionPos(blockPos);

        if (regionPos.containsOutOfBoundsCells()) {
            return Set.of();
        }

        Region currentRegion = RegionCache.get().getOrCompute(regionPos);
        RegionType type = currentRegion.type();

        if (type == RegionType.OCEANIC) {
            return Set.of();
        }

        if (type == RegionType.INLAND) {
            return discoverInland(currentRegion);
        }

        Set<Region> workingSet = new HashSet<>();
        workingSet.add(currentRegion);

        for (FlowDirection dir : FlowDirection.D4) {
            RegionPos neighborPos = regionPos.relative(dir);
            if (neighborPos.containsOutOfBoundsCells()) {
                continue;
            }

            if (type == RegionType.FLUVIAL
                && RegionTypeCache.get().getOrCompute(neighborPos, SampleCache.get()) != RegionType.COASTAL) {
                continue;
            }

            Region neighbor = RegionCache.get().getOrCompute(neighborPos);

            boolean shouldAdd = false;
            if (type == RegionType.COASTAL && neighbor.type() == RegionType.FLUVIAL) {
                shouldAdd = borderCellsFlowToward(neighbor.pos(), currentRegion.pos(), dir.opposite());
            } else if (type == RegionType.FLUVIAL && neighbor.type() == RegionType.COASTAL) {
                shouldAdd = borderCellsFlowToward(currentRegion.pos(), neighbor.pos(), dir);
            }

            if (!shouldAdd) {
                continue;
            }

            workingSet.add(neighbor);
        }

        return workingSet;
    }

    public static Set<Region> downstream(RegionPos origin, Function<RegionPos, RegionType> types,
                                         Function<RegionPos, Region> regions, Function<CellPos, List<FlowDirection>> flow) {
        RegionType originType = types.apply(origin);
        if (originType == RegionType.OCEANIC) {
            return Set.of();
        }
        Set<Region> downstream = new HashSet<>();
        Set<RegionPos> found = new HashSet<>();
        ArrayDeque<RegionPos> pending = new ArrayDeque<>();
        found.add(origin);
        pending.add(origin);
        while (!pending.isEmpty()) {
            RegionPos current = pending.remove();
            RegionType type = types.apply(current);
            downstream.add(regions.apply(current));
            if (type == RegionType.COASTAL) {
                continue;
            }
            for (FlowDirection direction : FlowDirection.D4) {
                RegionPos next = current.relative(direction);
                if (next.containsOutOfBoundsCells() || found.contains(next) || !type.drainsTo(types.apply(next))) {
                    continue;
                }
                if (originType == RegionType.FLUVIAL && !borderCellsFlowToward(current, next, direction, flow)) {
                    continue;
                }
                found.add(next);
                pending.add(next);
            }
        }
        return downstream;
    }

    private static Set<Region> discoverInland(Region current) {
        Set<Region> neighbors = adjacentRegions(current);
        Set<Region> fluvial = new HashSet<>();
        for (Region neighbor : neighbors) {
            if (neighbor.type() == RegionType.FLUVIAL) {
                fluvial.add(neighbor);
            }
        }

        Set<Region> workingSet = new HashSet<>();
        workingSet.add(current);
        if (fluvial.isEmpty()) {
            workingSet.addAll(neighbors);
            return workingSet;
        }

        workingSet.addAll(fluvial);
        for (Region region : fluvial) {
            for (Region neighbor : adjacentRegions(region)) {
                if (neighbor.type() == RegionType.COASTAL) {
                    workingSet.add(neighbor);
                }
            }
        }
        return workingSet;
    }

    private static Set<Region> adjacentRegions(Region region) {
        Set<Region> neighbors = new HashSet<>();
        for (FlowDirection direction : FlowDirection.D4) {
            RegionPos pos = region.pos().relative(direction);
            if (!pos.containsOutOfBoundsCells()) {
                neighbors.add(RegionCache.get().getOrCompute(pos));
            }
        }
        return neighbors;
    }
    private static boolean borderCellsFlowToward(RegionPos source, RegionPos target, FlowDirection edgeDirection) {
        CellCache cells = CellCache.get();
        return borderCellsFlowToward(source, target, edgeDirection, pos -> cells.getOrComputeWithFlow(pos).flowDirections());
    }

    private static boolean borderCellsFlowToward(RegionPos source, RegionPos target, FlowDirection edgeDirection,
                                                  Function<CellPos, List<FlowDirection>> flow) {
        for (CellPos cellPos : source.getBorderCells(edgeDirection)) {
            for (FlowDirection flowDir : flow.apply(cellPos)) {
                CellPos neighborPos = cellPos.relative(flowDir);
                if (!target.contains(neighborPos)) {
                    continue;
                }
                return true;
            }
        }

        return false;
    }
}
