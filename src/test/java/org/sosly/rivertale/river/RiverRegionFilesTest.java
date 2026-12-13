package org.sosly.rivertale.river;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.cell.feature.WaterfallHideout;
import org.sosly.rivertale.core.Boundary;
import org.sosly.rivertale.core.BoundaryType;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.region.Region;
import org.sosly.rivertale.region.RegionType;
import org.sosly.rivertale.river.Flowline.Lake;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.river.Watershed.Geometry;
import org.sosly.rivertale.terrain.LakeFloodplain.Fill;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class RiverRegionFilesTest {
    private static final RegionPos ROOT = new RegionPos(-2, 3);

    @TempDir
    Path world;

    @Test
    void reopensTheFinalizedNetworkWithoutCallingTheBuilder() {
        RiverRegion original = network();
        RiverRegionCache before = cache(true, Map.of(ROOT, original));
        try {
            assertEquals(original, before.getOrBuild(ROOT));
        } finally {
            before.shutdown();
        }

        RiverRegionCache reopened = cache(true, Map.of());
        try {
            RiverRegion restored = reopened.getOrBuild(ROOT);
            assertEquals(original.region(), restored.region());
            assertEquals(original.cells(), restored.cells());
            assertEquals(original.flowlines(), restored.flowlines());
            assertEquals(original.lakes(), restored.lakes());
            assertEquals(original.lakeWaterlines(), restored.lakeWaterlines());
            assertEquals(original.lakeFills(), restored.lakeFills());

            Watershed expected = original.watersheds().get(0);
            Watershed actual = restored.watersheds().get(0);
            assertEquals(expected.links(), actual.links());
            for (CellPos pos : expected.allCells()) {
                assertEquals(expected.accumulation(pos), actual.accumulation(pos));
                assertEquals(expected.elevatedCell(pos), actual.elevatedCell(pos));
                assertEquals(expected.flow(pos), actual.flow(pos));
                assertEquals(expected.tags(pos), actual.tags(pos));
                assertEquals(expected.plungePoolEnd(pos), actual.plungePoolEnd(pos));
                assertEquals(expected.waterfallHideout(pos), actual.waterfallHideout(pos));
                assertEquals(expected.hasSpillway(pos), actual.hasSpillway(pos));
                assertEquals(expected.waterlineSplines(pos).stream().map(SplineEncoding::encode).toList(),
                    actual.waterlineSplines(pos).stream().map(SplineEncoding::encode).toList());
            }
        } finally {
            reopened.shutdown();
        }
    }

    @Test
    void readOnlyPreparationLoadsSavedRootsAndBuildsOnlyMissingRoots() throws Exception {
        RegionPos saved = ROOT.relative(FlowDirection.WEST);
        RiverRegionFiles readOnly = new RiverRegionFiles(directory(), false);
        new RiverRegionFiles(directory(), true).save(saved, empty(saved));
        Set<RegionPos> missing = new HashSet<>(ROOT.neighborhood());
        missing.remove(saved);
        CompletableFuture<Set<RegionPos>> built = new CompletableFuture<>();
        RiverRegionCache cache = new RiverRegionCache((roots, checkCancelled) -> {
            built.complete(roots);
            Map<RegionPos, RiverRegion> snapshots = new HashMap<>();
            roots.forEach(pos -> snapshots.put(pos, empty(pos)));
            return snapshots;
        }, readOnly);
        try {
            cache.prepareNearby(ROOT);
            assertEquals(missing, built.get(5, TimeUnit.SECONDS));
            for (RegionPos pos : ROOT.neighborhood()) {
                assertEquals(empty(pos), cache.getOrBuild(pos));
            }
        } finally {
            cache.shutdown();
        }
        assertEquals(empty(saved), readOnly.load(saved));
        for (RegionPos pos : missing) {
            assertNull(readOnly.load(pos));
        }
    }

    @Test
    void aWorldWithNoNetworkFilesCanStillBuildReadOnlyOnEveryOpen() {
        for (int open = 0; open < 2; open++) {
            RiverRegionCache cache = cache(false, Map.of(ROOT, empty(ROOT)));
            try {
                assertEquals(empty(ROOT), cache.getOrBuild(ROOT));
                assertFalse(Files.exists(directory()));
            } finally {
                cache.shutdown();
            }
        }
    }

    @Test
    void emptyRegionsAreSavedAndDoNotNeedToBeBuiltAgain() {
        RiverRegionCache before = cache(true, Map.of(ROOT, empty(ROOT)));
        try {
            before.getOrBuild(ROOT);
        } finally {
            before.shutdown();
        }
        RiverRegionCache reopened = cache(true, Map.of());
        try {
            assertEquals(empty(ROOT), reopened.getOrBuild(ROOT));
            assertTrue(Files.isDirectory(directory()));
        } finally {
            reopened.shutdown();
        }
    }

    private RiverRegionCache cache(boolean writable, Map<RegionPos, RiverRegion> available) {
        return new RiverRegionCache((roots, checkCancelled) -> {
            if (!available.keySet().containsAll(roots)) {
                fail("Unexpected network build for " + roots);
            }
            return available;
        }, new RiverRegionFiles(directory(), writable));
    }

    private Path directory() {
        return world.resolve("data").resolve("rivertale");
    }

    private static RiverRegion empty(RegionPos pos) {
        return new RiverRegion(new Region(pos, RegionType.OCEANIC), Map.of(), List.of(), List.of());
    }

    private static RiverRegion network() {
        CellPos shore = ROOT.getMinCell();
        CellPos upstream = shore.relative(FlowDirection.WEST);
        CellPos water = shore.relative(FlowDirection.EAST);
        Region region = new Region(ROOT, RegionType.COASTAL, List.of(new Boundary(shore, water, BoundaryType.OCEAN)));
        ChunkPos chunk = new ChunkPos(-99, 161);
        Cell elevated = new Cell(upstream, Set.of(chunk), List.of(FlowDirection.EAST, FlowDirection.SOUTH), Feature.WATERFALL,
            OptionalInt.of(93), 0, Set.of());
        Cell lakeCell = new Cell(shore, Set.of(), List.of(), Feature.KETTLE, OptionalInt.of(70), 5, Set.of());
        var cells = Map.of(upstream, new CellData(elevated.withAddedTags(Set.of(CellTag.SWALLET)), 100), shore, new CellData(lakeCell, 65));
        Lake lake = new Lake(Feature.KETTLE, Map.of(shore, 5), true);
        var line = new Flowline(List.of(upstream, shore), shore, true, List.of(lake));
        var closed = new Flowline(List.of(shore), null, true, List.of());
        var path = new WaterlineReach(SplineShape.line(new Vec3(-99, 93, 161), new Vec3(-65, 70, 160)),
            pos -> 99, 63, Double.POSITIVE_INFINITY);
        path.lowerEnd(68);
        var cave = new WaterfallHideout(new Vec3(-76, 79, 160), new Vec3(-1, 0, 0), 5.5, 77);
        var geometry = new Geometry(Map.of(upstream, elevated, shore, lakeCell), Map.of(upstream, 0.0, shore, 1.75),
            Map.of(upstream, List.of(path)), Map.of(upstream, Set.of(CellTag.SWALLET, CellTag.RESURGENCE)),
            Map.of(upstream, 0.125), Map.of(upstream, cave), Set.of(shore));
        Watershed watershed = Watershed.fromLinks(shore, Map.of(upstream, shore)).withGeometry(geometry);
        BitSet columns = new BitSet();
        columns.set(15);
        columns.set(255);
        return new RiverRegion(region, cells, List.of(line, closed), List.of(watershed), List.of(lake), Map.of(shore, 69),
            Map.of(chunk, List.of(new Fill(69, columns))));
    }
}
