package org.sosly.rivertale.river;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellTag;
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
        return build(roots, new FinalizedPaths(), checkCancelled, meanderSeed);
    }

    static Map<RegionPos, RiverRegion> build(Set<RegionPos> roots, FinalizedPaths paths, Runnable checkCancelled, long meanderSeed) {
        Timer.Record timer = Store.getAlwaysOnTimer(RiverNetwork.class, "build").start();
        try {
            RiverPreparation.Selection selected = RiverPreparation.select(roots, paths, checkCancelled);
            SampleProvider terrain = SampleCache.get().provider();
            ToIntFunction<BlockPos> ground = pos -> terrain.estimatedHeight(pos.getX(), pos.getZ());
            return assemble(roots, selected, ground, terrain::shoreOutlet, meanderSeed, checkCancelled, paths);
        } finally {
            timer.stop();
        }
    }

    static Map<RegionPos, RiverRegion> assemble(Set<RegionPos> roots, PreparedRiverData data, ToIntFunction<BlockPos> crossingHeight) {
        FlowlinePreparation.Result traced = FlowlinePreparation.prepare(roots, new FlowlineTracer(data), () -> { });
        RiverPreparation.Selection selection = new RiverPreparation.Selection(data, WatershedPreparation.gather(traced));
        return assemble(roots, selection, crossingHeight, shore -> Optional.empty(), 0, () -> { }, null);
    }

    static Map<RegionPos, RiverRegion> assemble(Set<RegionPos> roots, RiverPreparation.Selection selected, ToIntFunction<BlockPos> ground,
                                                Function<Boundary, Optional<BlockPos>> shoreOutlet, long meanderSeed,
                                                Runnable checkCancelled, @Nullable FinalizedPaths finalized) {
        checkCancelled.run();
        PreparedRiverData data = selected.terrain();
        List<Flowline> tracedPaths = selected.paths();
        Map<ChunkPos, int[]> estimated = new HashMap<>();
        Function<ChunkPos, int[]> lakeGround = chunk -> estimated.computeIfAbsent(chunk, pos -> LakeFloodplain.sample(pos, ground));
        Set<List<CellPos>> forcedRoutes = new HashSet<>();
        for (Flowline path : tracedPaths) {
            if (path.lakes().stream().anyMatch(Lake::forcedOutlet)) {
                forcedRoutes.add(path.cells());
            }
        }
        List<Flowline> paths = tracedPaths;
        while (true) {
            Drainage drainage = retainDrainage(roots, paths, data, lakeGround, meanderSeed, checkCancelled);
            ShoreOutlets seaCrossings = shoreOutlets(drainage.flowlines(), forcedRoutes, drainage.data(), shoreOutlet);
            ReachPlan plan = planWatersheds(drainage, ground, seaCrossings, meanderSeed, checkCancelled, finalized);
            Set<Set<CellPos>> drainedLakes = swalletLakes(drainage.lakes(), plan.watersheds(), checkCancelled);
            if (drainedLakes.isEmpty()) {
                if (finalized != null) {
                    finalized.retain(plan.geometry());
                }
                return snapshots(roots, drainage, plan.classified(), plan.watersheds());
            }
            paths = removeLakes(drainage.flowlines(), drainedLakes);
        }
    }

    private static ReachPlan planWatersheds(Drainage drainage, ToIntFunction<BlockPos> ground, ShoreOutlets seaCrossings,
                                             long seed, Runnable checkCancelled, @Nullable FinalizedPaths finalized) {
        Floods floods = drainage.floods();
        List<Watershed> watersheds = new ArrayList<>();
        Map<CellPos, CellData> classified = new HashMap<>();
        Map<FinalizedPaths.Context, FinalizedPaths.Geometry> geometries = new HashMap<>();
        for (Watershed topology : drainage.topology()) {
            checkCancelled.run();
            ShoreOutlets outlets = outletsFor(topology, seaCrossings);
            FinalizedPaths.Context context = new FinalizedPaths.Context(topology.links(), outlets, drainage.lakes(),
                floods.surfaces(), floods.primaryByChunk());
            FinalizedPaths.Geometry geometry = finalized == null ? null : finalized.geometry(context);
            if (geometry == null) {
                geometry = planGeometry(topology, drainage, ground, outlets, seed, checkCancelled, finalized == null);
                geometries.put(context, geometry);
            }
            classified.putAll(geometry.classified());
            watersheds.add(topology.withGeometry(geometry.reaches()));
        }
        return new ReachPlan(classified, watersheds, geometries);
    }

    private static ShoreOutlets outletsFor(Watershed topology, ShoreOutlets outlets) {
        Map<CellPos, CellPos> crossings = new HashMap<>();
        Map<CellPos, BlockPos> water = new HashMap<>();
        outlets.crossings().forEach((pos, crossing) -> {
            if (topology.contains(pos)) {
                crossings.put(pos, crossing);
            }
        });
        outlets.water().forEach((pos, point) -> {
            if (topology.contains(pos)) {
                water.put(pos, point);
            }
        });
        return new ShoreOutlets(Map.copyOf(crossings), Map.copyOf(water));
    }

    private static FinalizedPaths.Geometry planGeometry(Watershed topology, Drainage drainage, ToIntFunction<BlockPos> ground,
                                                         ShoreOutlets outlets, long seed, Runnable checkCancelled,
                                                         boolean legacyClassification) {
        PreparedRiverData data = drainage.data();
        Floods floods = drainage.floods();
        CommonConfig config = CommonConfig.get();
        Watershed elevated = topology.withElevations(data, config.riseRunRatio(), ground, floods.surfaces())
            .withFlowAccumulation(config.sourceFlow(), config.flowPerCell());
        Map<CellPos, CellData> classified = qualifyWatershed(elevated, data, checkCancelled, legacyClassification);
        Watershed planned = elevated.withWaterlines(classified, ground, data.seaLevel(), seed, floods.surfaces(), outlets,
            floods::contains, checkCancelled);
        Watershed.Geometry geometry = planned.geometry();
        geometry.tags().forEach((pos, tags) -> classified.computeIfPresent(pos,
            (key, cell) -> new CellData(cell.cell().withAddedTags(tags), cell.height())));
        return new FinalizedPaths.Geometry(geometry, classified);
    }

    private static Set<Set<CellPos>> swalletLakes(List<Lake> lakes, List<Watershed> watersheds, Runnable checkCancelled) {
        if (lakes.isEmpty()) {
            return Set.of();
        }
        Map<CellPos, Watershed> lakeOutlets = new HashMap<>();
        for (Watershed watershed : watersheds) {
            checkCancelled.run();
            for (CellPos cell : watershed.allCells()) {
                if (watershed.hasSpillway(cell)) {
                    lakeOutlets.put(cell, watershed);
                }
            }
        }
        Set<Set<CellPos>> removed = new HashSet<>();
        for (Lake lake : lakes) {
            checkCancelled.run();
            if (lake.depths().keySet().stream().anyMatch(cell -> opensIntoSwallet(cell, lakeOutlets.get(cell)))) {
                removed.add(lake.depths().keySet());
            }
        }
        return removed;
    }

    private static boolean opensIntoSwallet(CellPos outlet, @Nullable Watershed watershed) {
        return watershed != null
            && CellTag.dominantUnderground(watershed.tags(watershed.downstream(outlet))).orElse(null) == CellTag.SWALLET;
    }

    private static List<Flowline> removeLakes(List<Flowline> paths, Set<Set<CellPos>> removed) {
        return paths.stream().map(path -> {
            List<Lake> lakes = path.lakes().stream().filter(lake -> !removed.contains(lake.depths().keySet())).toList();
            return lakes.size() == path.lakes().size() ? path : new Flowline(path.cells(), path.terminus(), path.isValid(), lakes);
        }).toList();
    }

    private static Map<RegionPos, RiverRegion> snapshots(Set<RegionPos> roots, Drainage drainage, Map<CellPos, CellData> classified,
                                                        List<Watershed> watersheds) {
        Map<RegionPos, List<Flowline>> paths = index(roots, drainage.flowlines(), Flowline::cells);
        Map<RegionPos, List<Watershed>> plans = index(roots, watersheds, Watershed::allCells);
        Map<RegionPos, List<Lake>> lakes = index(roots, drainage.lakes(), lake -> lake.depths().keySet());
        Floods floods = drainage.floods();
        Map<RegionPos, RiverRegion> result = new HashMap<>();
        for (RegionPos pos : roots) {
            result.put(pos, RiverRegion.snapshot(pos, drainage.data(), classified, paths.getOrDefault(pos, List.of()),
                plans.getOrDefault(pos, List.of()), lakes.getOrDefault(pos, List.of()), floods.surfaces(),
                floods.regions().getOrDefault(pos, Map.of())));
        }
        return result;
    }

    private static Drainage retainDrainage(Set<RegionPos> roots, List<Flowline> paths, PreparedRiverData terrain,
                                            Function<ChunkPos, int[]> ground, long seed, Runnable checkCancelled) {
        while (true) {
            checkCancelled.run();
            List<Watershed> topology = WatershedBuilder.build(paths);
            PreparedRiverData data = withLakes(terrain, paths, topology);
            List<Lake> lakes = paths.stream().flatMap(path -> path.lakes().stream()).distinct().toList();
            Floods floods = planFloods(roots, lakes, data, ground, seed, checkCancelled);
            if (floods.rejected().isEmpty()) {
                return new Drainage(data, paths, topology, lakes, floods);
            }
            paths = prune(paths, floods.rejected(), checkCancelled);
        }
    }

    private static List<Flowline> prune(List<Flowline> paths, Set<CellPos> rejected, Runnable checkCancelled) {
        Map<CellPos, List<Flowline>> byCell = new HashMap<>();
        Map<CellPos, List<Flowline>> byCrossing = new HashMap<>();
        for (Flowline path : paths) {
            checkCancelled.run();
            occupied(path).forEach(cell -> byCell.computeIfAbsent(cell, ignored -> new ArrayList<>()).add(path));
            crossings(path).forEach(square -> byCrossing.computeIfAbsent(square, ignored -> new ArrayList<>()).add(path));
        }
        Set<Flowline> removed = new HashSet<>();
        ArrayDeque<Flowline> pending = new ArrayDeque<>();
        enqueue(rejected, byCell, removed, pending);
        while (!pending.isEmpty()) {
            checkCancelled.run();
            Flowline path = pending.remove();
            enqueue(occupied(path), byCell, removed, pending);
            enqueue(crossings(path), byCrossing, removed, pending);
        }
        return paths.stream().filter(path -> !removed.contains(path)).toList();
    }

    private static void enqueue(Collection<CellPos> positions, Map<CellPos, List<Flowline>> index,
                                Set<Flowline> removed, ArrayDeque<Flowline> pending) {
        for (CellPos pos : positions) {
            List<Flowline> paths = index.remove(pos);
            if (paths == null) {
                continue;
            }
            for (Flowline path : paths) {
                if (removed.add(path)) {
                    pending.add(path);
                }
            }
        }
    }

    private static Collection<CellPos> occupied(Flowline path) {
        if (path.lakes().isEmpty()) {
            return path.cells();
        }
        Set<CellPos> occupied = new HashSet<>(path.cells());
        path.lakes().forEach(lake -> occupied.addAll(lake.depths().keySet()));
        return occupied;
    }

    private static Set<CellPos> crossings(Flowline path) {
        Set<CellPos> squares = new HashSet<>();
        for (int i = 1; i < path.cells().size(); i++) {
            CellPos from = path.cells().get(i - 1);
            CellPos to = path.cells().get(i);
            if (from.x() != to.x() && from.z() != to.z()) {
                squares.add(new CellPos(Math.min(from.x(), to.x()), Math.min(from.z(), to.z())));
            }
        }
        return squares;
    }

    private static ShoreOutlets shoreOutlets(List<Flowline> paths, Set<List<CellPos>> forcedRoutes, PreparedRiverData data,
                                              Function<Boundary, Optional<BlockPos>> resolve) {
        Map<CellPos, CellPos> crossings = new HashMap<>();
        Map<CellPos, BlockPos> water = new HashMap<>();
        Set<CellPos> checked = new HashSet<>();
        for (Flowline path : paths) {
            CellPos shore = path.terminus();
            if (shore == null) {
                continue;
            }
            if (checked.add(shore)) {
                data.region(shore.getRegion()).boundaries().stream().filter(b -> b.land().equals(shore))
                    .sorted(Comparator.comparingLong(b -> b.water().toLong())).map(resolve).flatMap(Optional::stream)
                    .findFirst().ifPresent(point -> water.put(shore, point));
            }
            if (water.containsKey(shore) || crossings.containsKey(shore) || !forcedRoutes.contains(path.cells())) {
                continue;
            }
            data.region(shore.getRegion()).boundaries().stream()
                .filter(boundary -> boundary.type() == BoundaryType.OCEAN && boundary.land().equals(shore))
                .map(Boundary::water).min(Comparator.comparingLong(CellPos::toLong))
                .ifPresent(neighbor -> crossings.put(shore, neighbor));
        }
        return new ShoreOutlets(crossings, water);
    }

    private static Floods planFloods(Set<RegionPos> roots, List<Lake> lakes, PreparedRiverData data,
                                      Function<ChunkPos, int[]> ground, long seed, Runnable checkCancelled) {
        Map<CellPos, Integer> surfaces = new HashMap<>();
        Map<RegionPos, Map<ChunkPos, List<Fill>>> regions = new HashMap<>();
        Map<ChunkPos, List<Fill>> primaryByChunk = new HashMap<>();
        Set<Map<CellPos, Integer>> footprints = new HashSet<>();
        Set<CellPos> rejected = new HashSet<>();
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
            LakeFloodplain.Result flood = LakeFloodplain.plan(lake, members, ground, seed, preferredY, seaY,
                point -> !ocean.isEmpty() && ocean.contains(new CellPos(point)), checkCancelled);
            if (flood.byRegion().isEmpty()) {
                rejected.addAll(lake.depths().keySet());
                continue;
            }
            members.keySet().forEach(pos -> surfaces.merge(pos, flood.surfaceY() + 1, Math::min));
            flood.primaryColumns().forEach((chunk, columns) -> primaryByChunk.computeIfAbsent(chunk, ignored -> new ArrayList<>())
                .add(new Fill(flood.surfaceY(), columns)));
            flood.byRegion().forEach((region, chunks) -> {
                if (roots.contains(region)) {
                    Map<ChunkPos, List<Fill>> fills = regions.computeIfAbsent(region, ignored -> new HashMap<>());
                    chunks.forEach((chunk, columns) -> fills.computeIfAbsent(chunk, ignored -> new ArrayList<>())
                        .add(new Fill(flood.surfaceY(), columns)));
                }
            });
        }
        return new Floods(surfaces, regions, primaryByChunk, rejected);
    }

    private static boolean isLake(Feature feature) {
        return feature == Feature.KETTLE || feature == Feature.ENDORHEIC;
    }

    private record Drainage(PreparedRiverData data, List<Flowline> flowlines, List<Watershed> topology, List<Lake> lakes,
                            Floods floods) {}

    private record ReachPlan(Map<CellPos, CellData> classified, List<Watershed> watersheds,
                             Map<FinalizedPaths.Context, FinalizedPaths.Geometry> geometry) {}

    private record Floods(Map<CellPos, Integer> surfaces, Map<RegionPos, Map<ChunkPos, List<Fill>>> regions,
                          Map<ChunkPos, List<Fill>> primaryByChunk, Set<CellPos> rejected) {
        boolean contains(BlockPos point) {
            return primaryByChunk.getOrDefault(new ChunkPos(point), List.of()).stream().anyMatch(fill -> fill.covers(point));
        }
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

    private static Map<CellPos, CellData> qualifyWatershed(Watershed watershed, PreparedRiverData data,
                                                         Runnable checkCancelled, boolean legacyClassification) {
        Map<CellPos, CellData> classified = new HashMap<>();
        List<CellPos> cells = watershed.outletToSources();
        Collections.reverse(cells);
        for (CellPos pos : cells) {
            checkCancelled.run();
            CellData cell = data.cell(pos);
            Cell elevated = watershed.elevatedCell(pos);
            if (elevated.feature() == Feature.NONE || elevated.feature() == Feature.SNOWMELT) {
                Feature feature = legacyClassification ? RiverShaping.qualify(pos, watershed).feature()
                    : Feature.classify(elevated, watershed).feature();
                elevated = elevated.withFeature(feature);
            }
            classified.put(pos, new CellData(elevated, cell.height()));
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
