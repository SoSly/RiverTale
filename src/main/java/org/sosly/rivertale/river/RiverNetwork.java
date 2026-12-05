package org.sosly.rivertale.river;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.Boundary;
import org.sosly.rivertale.core.BoundaryType;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.density.SampleProvider;
import org.sosly.rivertale.metric.Store;
import org.sosly.rivertale.metric.Timer;
import org.sosly.rivertale.river.Flowline.Lake;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.world.LakeFloodplain;
import org.sosly.rivertale.world.LakeFloodplain.Fill;
import org.sosly.rivertale.world.RiverShaping;

final class RiverNetwork {
    private RiverNetwork() {
    }

    static Map<RegionPos, RiverRegion> build(Set<RegionPos> roots, Runnable checkCancelled, long meanderSeed) {
        return build(roots, checkCancelled, meanderSeed, null);
    }

    static Map<RegionPos, RiverRegion> build(Set<RegionPos> roots, Runnable checkCancelled, long meanderSeed,
                                             @Nullable Function<ChunkPos, int[]> lakeTerrain) {
        Timer.Record timer = Store.getAlwaysOnTimer(RiverNetwork.class, "build").start();
        try {
            PreparedRiverData data = RiverPreparation.prepare(roots, checkCancelled);
            SampleProvider terrain = SampleCache.get().provider();
            ToIntFunction<BlockPos> ground = pos -> terrain.estimatedHeight(pos.getX(), pos.getZ());
            Function<ChunkPos, int[]> lakeGround = lakeTerrain == null ? chunk -> LakeFloodplain.sample(chunk, ground) : lakeTerrain;
            return assemble(roots, data, ground, lakeGround, meanderSeed, checkCancelled);
        } finally {
            timer.stop();
        }
    }

    static Map<RegionPos, RiverRegion> assemble(Set<RegionPos> roots, PreparedRiverData data, ToIntFunction<BlockPos> crossingHeight) {
        return assemble(roots, data, crossingHeight, chunk -> LakeFloodplain.sample(chunk, crossingHeight), 0, () -> { });
    }

    private static Map<RegionPos, RiverRegion> assemble(Set<RegionPos> roots, PreparedRiverData data,
                                                        ToIntFunction<BlockPos> ground, Function<ChunkPos, int[]> lakeGround,
                                                        long meanderSeed, Runnable checkCancelled) {
        checkCancelled.run();
        FlowlinePreparation.Result traced = FlowlinePreparation.prepare(roots, new FlowlineTracer(data), checkCancelled);
        checkCancelled.run();
        List<Flowline> flowlines = WatershedPreparation.gather(traced);
        checkCancelled.run();
        List<Watershed> topology = WatershedBuilder.build(flowlines);
        data = withLakes(data, flowlines, topology);
        List<Lake> lakes = flowlines.stream().flatMap(path -> path.lakes().stream()).distinct().toList();
        Floods floods = planFloods(roots, lakes, data, lakeGround, meanderSeed, checkCancelled);
        Map<CellPos, CellPos> seaCrossings = seaCrossings(flowlines, data);
        List<Watershed> watersheds = new ArrayList<>();
        CommonConfig config = CommonConfig.get();
        for (Watershed watershed : topology) {
            checkCancelled.run();
            watersheds.add(watershed.withElevations(data, config.riseRunRatio(), ground, floods.surfaces())
                .withFlowAccumulation(config.sourceFlow(), config.flowPerCell()));
        }
        checkCancelled.run();
        Map<CellPos, CellData> classified = qualifyWatersheds(watersheds, data, checkCancelled);
        int seaLevel = data.seaLevel();
        List<Watershed> planned = watersheds.stream()
            .map(watershed -> watershed.withWaterlines(classified, ground, seaLevel, meanderSeed,
                floods.surfaces(), seaCrossings, checkCancelled)).toList();
        Map<RegionPos, List<Flowline>> pathsByRegion = index(roots, flowlines, Flowline::cells);
        Map<RegionPos, List<Watershed>> watershedsByRegion = index(roots, planned, Watershed::allCells);
        Map<RegionPos, List<Lake>> lakesByRegion = index(roots, lakes, lake -> lake.depths().keySet());
        Map<RegionPos, RiverRegion> result = new HashMap<>();
        for (RegionPos pos : roots) {
            result.put(pos, RiverRegion.snapshot(pos, data, classified, pathsByRegion.getOrDefault(pos, List.of()),
                watershedsByRegion.getOrDefault(pos, List.of()), lakesByRegion.getOrDefault(pos, List.of()),
                floods.regions().getOrDefault(pos, Map.of())));
        }
        return result;
    }

    private static Map<CellPos, CellPos> seaCrossings(List<Flowline> paths, PreparedRiverData data) {
        Map<CellPos, CellPos> crossings = new HashMap<>();
        for (Flowline path : paths) {
            CellPos shore = path.terminus();
            if (shore == null || crossings.containsKey(shore) || path.lakes().stream().noneMatch(Lake::forcedOutlet)) {
                continue;
            }
            data.region(shore.getRegion()).boundaries().stream()
                .filter(boundary -> boundary.type() == BoundaryType.OCEAN && boundary.land().equals(shore))
                .map(Boundary::water).min(Comparator.comparingLong(CellPos::toLong))
                .ifPresent(water -> crossings.put(shore, water));
        }
        return crossings;
    }

    private static Floods planFloods(Set<RegionPos> roots, List<Lake> lakes, PreparedRiverData data,
                                      Function<ChunkPos, int[]> ground, long seed, Runnable checkCancelled) {
        Map<CellPos, Integer> surfaces = new HashMap<>();
        Map<RegionPos, Map<ChunkPos, List<Fill>>> regions = new HashMap<>();
        Set<Map<CellPos, Integer>> footprints = new HashSet<>();
        Map<ChunkPos, int[]> sampledGround = new HashMap<>();
        int seaY = data.seaLevel() - 1;
        for (Lake lake : lakes) {
            Map<CellPos, CellData> members = new HashMap<>();
            lake.depths().forEach((pos, depth) -> {
                CellData member = data.cells().get(pos);
                if (member != null && isLake(member.feature()) && member.cell().overFill() == depth) {
                    members.put(pos, member);
                }
            });
            if (members.isEmpty() || !footprints.add(lake.depths())) {
                continue;
            }
            CellData member = members.values().iterator().next();
            int preferredY = Math.max(seaY, member.height() + member.cell().overFill() - 1);
            Set<CellPos> ocean = new HashSet<>();
            members.keySet().stream().map(CellPos::getRegion).distinct().map(data.regions()::get).filter(Objects::nonNull)
                .flatMap(region -> region.boundaries().stream()).filter(boundary -> boundary.type() == BoundaryType.OCEAN)
                .map(Boundary::water).forEach(ocean::add);
            LakeFloodplain.Result flood = LakeFloodplain.plan(lake, members, chunk -> sampledGround.computeIfAbsent(chunk, ground),
                seed, preferredY, seaY,
                point -> !ocean.isEmpty() && ocean.contains(new CellPos(point)), checkCancelled);
            members.keySet().forEach(pos -> surfaces.merge(pos, flood.surfaceY() + 1, Math::min));
            flood.byRegion().forEach((region, chunks) -> {
                if (!roots.contains(region)) {
                    return;
                }
                Map<ChunkPos, List<Fill>> fills = regions.computeIfAbsent(region, ignored -> new HashMap<>());
                chunks.forEach((chunk, columns) -> fills.computeIfAbsent(chunk, ignored -> new ArrayList<>())
                    .add(new Fill(flood.surfaceY(), columns)));
            });
        }
        return new Floods(surfaces, regions);
    }

    private static boolean isLake(Feature feature) {
        return feature == Feature.KETTLE || feature == Feature.ENDORHEIC;
    }

    private record Floods(Map<CellPos, Integer> surfaces, Map<RegionPos, Map<ChunkPos, List<Fill>>> regions) {}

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
