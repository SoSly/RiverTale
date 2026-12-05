package org.sosly.rivertale.river;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.density.SampleProvider;
import org.sosly.rivertale.metric.Store;
import org.sosly.rivertale.metric.Timer;
import org.sosly.rivertale.river.Flowline.Lake;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.world.RiverShaping;

final class RiverNetwork {
    private RiverNetwork() {
    }

    static Map<RegionPos, RiverRegion> build(Set<RegionPos> roots, Runnable checkCancelled, long meanderSeed) {
        Timer.Record timer = Store.getAlwaysOnTimer(RiverNetwork.class, "build").start();
        try {
            PreparedRiverData data = RiverPreparation.prepare(roots, checkCancelled);
            SampleProvider terrain = SampleCache.get().provider();
            return assemble(roots, data, pos -> terrain.estimatedHeight(pos.getX(), pos.getZ()), meanderSeed, checkCancelled);
        } finally {
            timer.stop();
        }
    }

    static Map<RegionPos, RiverRegion> assemble(Set<RegionPos> roots, PreparedRiverData data, ToIntFunction<BlockPos> crossingHeight) {
        return assemble(roots, data, crossingHeight, 0, () -> { });
    }

    private static Map<RegionPos, RiverRegion> assemble(Set<RegionPos> roots, PreparedRiverData data,
                                                        ToIntFunction<BlockPos> ground, long meanderSeed, Runnable checkCancelled) {
        checkCancelled.run();
        FlowlinePreparation.Result traced = FlowlinePreparation.prepare(roots, new FlowlineTracer(data), checkCancelled);
        checkCancelled.run();
        List<Flowline> flowlines = WatershedPreparation.gather(traced);
        checkCancelled.run();
        List<Watershed> topology = WatershedBuilder.build(flowlines);
        data = withLakes(data, flowlines, topology);
        List<Watershed> watersheds = new ArrayList<>();
        CommonConfig config = CommonConfig.get();
        for (Watershed watershed : topology) {
            checkCancelled.run();
            watersheds.add(watershed.withElevations(data, config.riseRunRatio(), ground)
                .withFlowAccumulation(config.sourceFlow(), config.flowPerCell()));
        }
        checkCancelled.run();
        Map<CellPos, CellData> classified = qualifyWatersheds(watersheds, data, checkCancelled);
        int seaLevel = data.seaLevel();
        List<Watershed> planned = watersheds.stream()
            .map(watershed -> watershed.withWaterlines(classified, ground, seaLevel, meanderSeed, checkCancelled)).toList();
        Map<RegionPos, List<Flowline>> pathsByRegion = index(roots, flowlines, Flowline::cells);
        Map<RegionPos, List<Watershed>> watershedsByRegion = index(roots, planned, Watershed::allCells);
        List<Lake> lakes = flowlines.stream().flatMap(path -> path.lakes().stream()).distinct().toList();
        Map<CellPos, Integer> lakeInletCaps = lakeInletCaps(lakes, planned, data.cells());
        Map<RegionPos, List<Lake>> lakesByRegion = index(roots, lakes, lake -> lake.depths().keySet());
        Map<RegionPos, RiverRegion> result = new HashMap<>();
        for (RegionPos pos : roots) {
            result.put(pos, RiverRegion.snapshot(pos, data, classified, pathsByRegion.getOrDefault(pos, List.of()),
                watershedsByRegion.getOrDefault(pos, List.of()), lakesByRegion.getOrDefault(pos, List.of()), lakeInletCaps));
        }
        return result;
    }

    static Map<CellPos, Integer> lakeInletCaps(List<Lake> lakes, List<Watershed> watersheds, Map<CellPos, CellData> cells) {
        if (lakes.isEmpty()) {
            return Map.of();
        }
        Map<CellPos, Watershed> routes = new HashMap<>();
        for (Watershed watershed : watersheds) {
            for (CellPos member : watershed.allCells()) {
                routes.put(member, watershed);
            }
        }
        Map<CellPos, Integer> caps = new HashMap<>();
        for (Lake lake : lakes) {
            int level = Integer.MAX_VALUE;
            for (CellPos member : lake.depths().keySet()) {
                Watershed watershed = routes.get(member);
                if (watershed == null) {
                    continue;
                }
                for (CellPos entry : watershed.upstream(member)) {
                    List<RiverSpline> paths = watershed.waterlineSplines(entry);
                    if (!lake.depths().containsKey(entry) && !paths.isEmpty()) {
                        level = Math.min(level, Mth.floor(paths.get(paths.size() - 1).pointAt(1).y));
                    }
                }
            }
            if (level == Integer.MAX_VALUE) {
                continue;
            }
            for (Map.Entry<CellPos, Integer> member : lake.depths().entrySet()) {
                CellData selected = cells.get(member.getKey());
                if (selected != null && selected.cell().overFill() == member.getValue()) {
                    caps.merge(member.getKey(), level, Math::min);
                }
            }
        }
        return caps;
    }

    static PreparedRiverData withLakes(PreparedRiverData data, List<Flowline> paths, List<Watershed> topology) {
        if (paths.stream().allMatch(path -> path.lakes().isEmpty())) {
            return data;
        }
        Map<CellPos, CellPos> downstream = new HashMap<>();
        for (Watershed watershed : topology) {
            for (CellPos pos : watershed.allCells()) {
                downstream.put(pos, watershed.downstream(pos));
            }
        }
        Map<CellPos, CellData> cells = new HashMap<>(data.cells());
        for (Flowline path : paths) {
            for (Lake lake : path.lakes()) {
                Set<CellPos> footprint = lake.depths().keySet();
                if (footprint.stream().noneMatch(downstream::containsKey)) {
                    continue;
                }
                Feature feature = drainsOutside(footprint, downstream) ? Feature.KETTLE : Feature.ENDORHEIC;
                lake.depths().forEach((pos, depth) -> {
                    CellData raw = cells.get(pos);
                    Cell cell = raw.cell();
                    if (cell.overFill() > depth || (cell.overFill() == depth && cell.feature() == Feature.ENDORHEIC)) {
                        return;
                    }
                    cells.put(pos, new CellData(cell.withOverFill(depth).withFeature(feature), raw.height()));
                });
            }
        }
        return new PreparedRiverData(data.regions(), cells, data.routing(), data.moves(), data.incoming(), data.sources(),
            data.awayStepAllowance(), data.seaLevel(), data.lakes(), data.seaCuts());
    }

    private static boolean drainsOutside(Set<CellPos> footprint, Map<CellPos, CellPos> downstream) {
        for (CellPos pos : footprint) {
            CellPos next = downstream.get(pos);
            if (next != null && !footprint.contains(next)) {
                return true;
            }
        }
        return false;
    }

    private static Map<CellPos, CellData> qualifyWatersheds(List<Watershed> watersheds, PreparedRiverData data, Runnable checkCancelled) {
        Map<CellPos, CellData> classified = new HashMap<>();
        for (Watershed watershed : watersheds) {
            List<CellPos> cells = watershed.outletToSources();
            Collections.reverse(cells);
            for (CellPos pos : cells) {
                checkCancelled.run();
                CellData cell = data.cell(pos);
                Cell elevated = watershed.elevatedCell(pos);
                if (elevated.feature() == Feature.NONE) {
                    elevated = elevated.withFeature(RiverShaping.qualify(pos, watershed).feature());
                }
                classified.put(pos, new CellData(elevated, cell.height()));
            }
        }
        return classified;
    }

    private static <T> Map<RegionPos, List<T>> index(Set<RegionPos> roots, List<T> features,
                                                     Function<T, Collection<CellPos>> cells) {
        Map<RegionPos, List<T>> result = new HashMap<>();
        for (T feature : features) {
            cells.apply(feature).stream().map(CellPos::getRegion).distinct().filter(roots::contains)
                .forEach(region -> result.computeIfAbsent(region, ignored -> new ArrayList<>()).add(feature));
        }
        return result;
    }
}
