package org.sosly.rivertale.river;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.config.CacheConfig;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.config.SourceConfig;
import org.sosly.rivertale.core.Boundary;
import org.sosly.rivertale.core.BoundaryType;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.density.SampleProvider;
import org.sosly.rivertale.region.Region;
import org.sosly.rivertale.region.RegionType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class LakeRoutingTest {
    private final CellPos source = new CellPos(2, 3);
    private final CellPos entry = new CellPos(3, 2);
    private final CellPos pocket = new CellPos(3, 1);
    private final CellPos lip = new CellPos(4, 2);
    private final CellPos outlet = new CellPos(6, 2);
    private final Map<CellPos, Cell> terrain = new HashMap<>();
    private CommonConfig original;
    private RiverWorld world;

    @BeforeEach
    void setUp() {
        original = CommonConfig.get();
        CommonConfig.set(new CommonConfig(8, 1, 1, false, false, 0, 0, 10, SourceConfig.DEFAULT, CacheConfig.DEFAULT));
        world = new RiverWorld().regions(List.of(new Region(source.getRegion(), RegionType.COASTAL,
            List.of(new Boundary(outlet, new CellPos(7, 2), BoundaryType.OCEAN)))));
        world.cells(pos -> terrain.computeIfAbsent(pos, p -> RiverWorld.land(p, 131, Feature.RUN, List.of())));
        cell(source, 130, FlowDirection.NORTHEAST);
        cell(entry, 119);
        cell(pocket, 121, FlowDirection.SOUTH);
        cell(outlet, 110);
    }

    @AfterEach
    void tearDown() {
        world.close();
        CommonConfig.set(original);
    }

    @Test
    void kettleColorsTheSidePocketWithoutAddingARiverConnection() {
        cell(lip, 123, FlowDirection.EAST);
        CellPos slope = new CellPos(5, 2);
        cell(slope, 122, FlowDirection.EAST);
        RiverRegion region = build(pos -> 131);
        assertEquals(List.of(source, entry, lip, slope, outlet), region.flowlines().get(0).cells());
        assertEquals(Feature.KETTLE, region.cells().get(pocket).feature());
        assertEquals(2, region.cells().get(pocket).cell().overFill());
        assertEquals(4, region.cells().get(entry).cell().overFill());
        assertEquals(List.of(new Flowline.Lake(Feature.KETTLE, Map.of(entry, 4, pocket, 2))), region.lakes());
        assertEquals(lip, region.watershedAt(source).downstream(entry));
        assertNull(region.watershedAt(pocket));
        assertTrue(region.cells().get(pocket).cell().cellY().isEmpty());
    }

    @Test
    void closedCoastalLakeKeepsItsFootprintAndCutsAnOutletAtTheSpillLevel() {
        cell(lip, 124, FlowDirection.WEST);
        cell(new CellPos(4, 1), 125, FlowDirection.SOUTHWEST);
        CellPos fifth = new CellPos(5, 1);
        cell(fifth, 128, FlowDirection.WEST);

        CellPos sill = new CellPos(4, 3);
        BlockPos entrance = source.getCrossingBlockPosition(entry, 0);
        BlockPos exit = entry.getCrossingBlockPosition(sill, 0);
        RiverRegion region = build(pos -> pos.equals(entrance) || pos.equals(exit) ? 117 : 131);

        Flowline path = region.flowlines().get(0);
        assertEquals(List.of(source, entry, sill, new CellPos(5, 3), outlet), path.cells());
        assertEquals(List.of(new Flowline.Lake(Feature.KETTLE,
            Map.of(entry, 9, pocket, 7, lip, 4, new CellPos(4, 1), 3), true)), region.lakes());
        assertEquals(Feature.KETTLE, region.cells().get(pocket).feature());
        assertEquals(Map.of(entry, 127, pocket, 127, lip, 127, new CellPos(4, 1), 127), region.lakeWaterlines());
        assertFalse(region.lakeFills().isEmpty());
        assertTrue(region.lakeFills().values().stream().flatMap(List::stream).allMatch(fill -> fill.surfaceY() == 127));

        Watershed watershed = region.watershedAt(source);
        assertEquals(outlet, watershed.terminus(source).orElseThrow());
        assertTrue(watershed.hasSpillway(entry));
        assertEquals(128, watershed.cellY(sill).orElseThrow());
        var spillway = watershed.waterlineSplines(entry).get(1);
        assertEquals(127, spillway.pointAt(0).y);
        var sourcePaths = watershed.waterlineSplines(source);
        assertEquals(127, sourcePaths.get(sourcePaths.size() - 1).pointAt(1).y);
        assertEquals(127, watershed.waterlineSplines(entry).get(0).pointAt(0).y);
        assertEquals(spillway.pointAt(1), watershed.waterlineSplines(sill).get(0).pointAt(0));
        assertEquals(62, watershed.waterlineSplines(outlet).get(0).pointAt(1).y);
    }

    @Test
    void buildUsesEstimatesForLakeFloodingAndDownstreamSwallets() {
        cell(lip, 124, FlowDirection.WEST);
        cell(new CellPos(4, 1), 125, FlowDirection.SOUTHWEST);
        cell(new CellPos(5, 1), 128, FlowDirection.WEST);
        CellPos sill = new CellPos(4, 3);
        BlockPos entrance = source.getCrossingBlockPosition(entry, 0);
        BlockPos exit = entry.getCrossingBlockPosition(sill, 0);
        ToIntFunction<BlockPos> openGround = pos -> pos.equals(entrance) || pos.equals(exit) ? 117 : 131;
        RiverRegion retained = buildWithEstimates(openGround);
        RiverRegion drained = buildWithEstimates(pos -> sill.equals(new CellPos(pos)) && !pos.equals(exit)
            ? 170 : openGround.applyAsInt(pos));
        RiverRegion resurfaced = buildWithEstimates(pos -> sill.equals(new CellPos(pos))
            && Math.abs(pos.getX() - sill.getMiddleBlockX()) <= 2 ? 170 : openGround.applyAsInt(pos));

        assertFalse(retained.lakeFills().isEmpty());
        assertTrue(retained.watershedAt(source).hasSpillway(entry));
        assertTrue(retained.watershedAt(source).tags(sill).isEmpty());
        assertTrue(drained.lakeFills().isEmpty());
        assertFalse(drained.watershedAt(source).hasSpillway(entry));
        assertEquals(retained.flowlines().get(0).cells(), drained.flowlines().get(0).cells());
        assertEquals(retained.lakeWaterlines(), resurfaced.lakeWaterlines());
        assertTrue(resurfaced.watershedAt(source).hasSpillway(entry));
        assertEquals(Set.of(CellTag.SWALLET, CellTag.SUBTERRANEAN, CellTag.RESURGENCE), resurfaced.cells().get(sill).cell().tags());
    }

    @Test
    void aLakeThatExitsIntoASwalletLosesTheWholeBowlWithoutLosingTheRiver() {
        cell(lip, 124, FlowDirection.WEST);
        cell(new CellPos(4, 1), 125, FlowDirection.SOUTHWEST);
        cell(new CellPos(5, 1), 128, FlowDirection.WEST);
        CellPos sill = new CellPos(4, 3);
        CellPos slope = new CellPos(5, 3);
        BlockPos entrance = source.getCrossingBlockPosition(entry, 0);
        BlockPos exit = entry.getCrossingBlockPosition(sill, 0);
        ToIntFunction<BlockPos> ground = pos -> {
            if (pos.equals(entrance) || pos.equals(exit)) {
                return 117;
            }
            return sill.equals(new CellPos(pos)) ? 170 : 131;
        };
        RiverRegion region = build(ground);

        assertEquals(List.of(source, entry, sill, slope, outlet), region.flowlines().get(0).cells());
        assertTrue(region.flowlines().get(0).lakes().isEmpty());
        assertTrue(region.lakes().isEmpty());
        assertTrue(region.lakeWaterlines().isEmpty());
        assertTrue(region.lakeFills().isEmpty());
        for (CellPos cell : List.of(entry, pocket, lip, new CellPos(4, 1))) {
            assertEquals(0, region.cells().get(cell).cell().overFill());
            assertEquals(Feature.RUN, region.cells().get(cell).feature());
        }
        Watershed watershed = region.watershedAt(source);
        assertEquals(outlet, watershed.terminus(source).orElseThrow());
        assertFalse(watershed.hasSpillway(entry));
        assertTrue(watershed.cellY(entry).orElseThrow() < 128);
        var coast = watershed.waterlineSplines(outlet).get(0).pointAt(1);
        assertEquals(outlet.getCrossingBlockPosition(new CellPos(7, 2), 0).getX(), coast.x);
        assertEquals(62, coast.y);
    }

    @Test
    void aSeparateUpstreamLakeKeepsItsOwnOutlet() {
        CellPos head = new CellPos(1, 3);
        CellPos betweenLakes = new CellPos(2, 2);
        CellPos sill = new CellPos(4, 3);
        cell(head, 135, FlowDirection.EAST);
        cell(betweenLakes, 130, FlowDirection.EAST);
        var upstreamLake = new Flowline.Lake(Feature.KETTLE, Map.of(source, 0));
        var lakeToDrain = new Flowline.Lake(Feature.KETTLE, Map.of(entry, 9, pocket, 7), true);
        List<CellPos> channel = List.of(head, source, betweenLakes, entry, sill, new CellPos(5, 3), outlet);
        var throughBoth = new Flowline(channel, outlet, true, List.of(upstreamLake, lakeToDrain));
        var root = source.getRegion();
        var data = world.prepare(root, head).data();
        BlockPos spill = entry.getCrossingBlockPosition(sill, 0);
        ToIntFunction<BlockPos> ground = pos -> {
            if (pos.equals(spill)) {
                return 117;
            }
            return sill.equals(new CellPos(pos)) ? 170 : 131;
        };

        try (var traces = mockStatic(SourceTrace.class)) {
            traces.when(() -> SourceTrace.trace(any(Region.class), any(FlowlineTracer.class)))
                .thenAnswer(call -> call.getArgument(0, Region.class).pos().equals(root) ? List.of(throughBoth) : List.of());
            RiverRegion region = RiverNetwork.assemble(Set.of(root), data, ground).get(root);

            assertEquals(List.of(new Flowline(channel, outlet, true, List.of(upstreamLake))), region.flowlines());
            assertEquals(List.of(upstreamLake), region.lakes());
            assertEquals(Map.of(source, 129), region.lakeWaterlines());
            assertTrue(region.watershedAt(head).hasSpillway(source));
            assertFalse(region.watershedAt(head).hasSpillway(entry));
        }
    }

    @Test
    void aDrainedLakeRemovesInletsCrossingsAndSharedDownstreamRoutes() {
        CellPos sill = new CellPos(4, 3);
        CellPos confluence = new CellPos(5, 3);
        terrain.put(confluence, RiverWorld.land(confluence, 131, Feature.CONFLUENCE, List.of()));
        var lake = new Flowline.Lake(Feature.KETTLE, Map.of(entry, 9, pocket, 7), true);
        var throughLake = new Flowline(List.of(source, entry, sill, confluence, outlet), outlet, true, List.of(lake));
        var inlet = path(new CellPos(3, 0), pocket, entry, sill, confluence, outlet);
        var downstreamTributary = path(new CellPos(6, 4), confluence, outlet);
        var crossing = path(new CellPos(2, 2), new CellPos(3, 3), new CellPos(3, 4));
        var separate = path(new CellPos(0, 6), new CellPos(1, 6), new CellPos(2, 6));
        var candidates = List.of(throughLake, inlet, downstreamTributary, crossing, separate);
        var root = source.getRegion();
        var data = world.prepare(root, source).data();
        try (var traces = mockStatic(SourceTrace.class)) {
            traces.when(() -> SourceTrace.trace(any(Region.class), any(FlowlineTracer.class)))
                .thenAnswer(call -> call.getArgument(0, Region.class).pos().equals(root) ? candidates : List.of());
            RiverRegion wet = RiverNetwork.assemble(Set.of(root), data, pos -> 131).get(root);
            assertEquals(Set.copyOf(candidates), Set.copyOf(wet.flowlines()));
            assertFalse(wet.lakeFills().isEmpty());

            RiverRegion dry = RiverNetwork.assemble(Set.of(root), data, pos -> 80).get(root);
            assertEquals(List.of(separate), dry.flowlines());
            assertTrue(dry.lakes().isEmpty());
            assertTrue(dry.lakeWaterlines().isEmpty());
            assertTrue(dry.lakeFills().isEmpty());
            assertEquals(1, dry.watersheds().size());
            assertEquals(Set.copyOf(separate.cells()), dry.watersheds().get(0).allCells());
            for (Flowline rejected : List.of(throughLake, inlet, downstreamTributary, crossing)) {
                for (CellPos pos : rejected.cells()) {
                    assertNull(dry.watershedAt(pos));
                    assertEquals(0, dry.cells().get(pos).cell().overFill());
                }
            }
            assertEquals(Feature.RUN, dry.cells().get(entry).feature());
            assertEquals(Feature.RUN, dry.cells().get(pocket).feature());
        }
    }

    @Test
    void fifthCellEndsAnInlandWatershedAtAnEndorheicLake() {
        world.regions(List.of(new Region(source.getRegion(), RegionType.INLAND,
            List.of(new Boundary(outlet, new CellPos(7, 2), BoundaryType.BASIN)))));
        cell(lip, 124, FlowDirection.WEST);
        cell(new CellPos(4, 1), 125, FlowDirection.SOUTHWEST);
        CellPos fifth = new CellPos(5, 1);
        cell(fifth, 128, FlowDirection.WEST);
        RiverRegion region = build(pos -> 131);
        assertEquals(List.of(source, entry), region.flowlines().get(0).cells());
        assertEquals(entry, region.watershedAt(source).terminus(source).orElseThrow());
        assertEquals(Feature.ENDORHEIC, region.cells().get(entry).feature());
        assertEquals(9, region.cells().get(entry).cell().overFill());
        assertEquals(4, region.cells().values().stream().filter(c -> c.feature() == Feature.ENDORHEIC).count());
        assertFalse(region.watershedAt(source).contains(fifth));
        assertEquals(0, region.cells().get(fifth).cell().overFill());
    }

    @Test
    void consecutiveOneBlockWallsReachTheShoreWithoutFilling() {
        CommonConfig.set(new CommonConfig(8, 1, 1, false, true, 1, 0, 10, SourceConfig.DEFAULT, CacheConfig.DEFAULT));
        cell(source, 66, FlowDirection.NORTHEAST);
        cell(entry, 63);
        cell(lip, 64, FlowDirection.WEST);
        CellPos crest = new CellPos(5, 2);
        cell(crest, 65, FlowDirection.EAST, FlowDirection.WEST);
        cell(outlet, 63);
        RiverRegion region = build();
        Flowline path = region.flowlines().get(0);
        assertEquals(List.of(source, entry, lip, crest, outlet), path.cells());
        assertTrue(path.lakes().isEmpty());
        assertEquals(0, region.cells().get(entry).cell().overFill());
    }

    @Test
    void twoBlockSecondWallFallsBackToFillingFromTheOriginalHeight() {
        CommonConfig.set(new CommonConfig(8, 1, 1, false, true, 1, 0, 10, SourceConfig.DEFAULT, CacheConfig.DEFAULT));
        cell(source, 70, FlowDirection.NORTHEAST);
        cell(entry, 63);
        cell(lip, 64, FlowDirection.WEST);
        CellPos crest = new CellPos(5, 2);
        cell(crest, 66, FlowDirection.EAST, FlowDirection.WEST);
        cell(outlet, 63);
        RiverRegion region = build(pos -> 67);
        assertEquals(outlet, region.watershedAt(source).terminus(source).orElseThrow());
        assertEquals(Feature.KETTLE, region.cells().get(entry).feature());
        assertEquals(3, region.cells().get(entry).cell().overFill());
        assertEquals(2, region.cells().get(lip).cell().overFill());
    }

    @Test
    void retriesTheNextLowestCutWhenTheCheapestOneWouldRevisitTheRiver() {
        Flowline path = cutAroundBlockedBranch(4);

        assertTrue(path.isValid());
        assertEquals(List.of(new CellPos(5, 1), new CellPos(5, 2), lip, new CellPos(3, 2),
            new CellPos(4, 3), new CellPos(5, 3), outlet), path.cells());
        assertTrue(path.lakes().isEmpty());
    }

    @Test
    void failsWithoutPublishingALakeWhenBacktrackingIsDisabled() {
        Flowline path = cutAroundBlockedBranch(0);

        assertFalse(path.isValid());
        assertTrue(path.lakes().isEmpty());
    }

    private Flowline cutAroundBlockedBranch(int backtrackCells) {
        CommonConfig.set(new CommonConfig(8, 1, 1, false, false, 0, 0, 10, 0.25, 1, 0.5,
            SourceConfig.DEFAULT, CacheConfig.DEFAULT, false, 64, 0, backtrackCells, 4));
        CellPos head = new CellPos(5, 1);
        CellPos bend = new CellPos(5, 2);
        CellPos sink = new CellPos(3, 2);
        CellPos cheapDeadEnd = new CellPos(4, 1);
        CellPos alternate = new CellPos(4, 3);
        CellPos descent = new CellPos(5, 3);
        cell(head, 130, FlowDirection.SOUTH);
        cell(bend, 120, FlowDirection.WEST);
        cell(lip, 115, FlowDirection.WEST);
        cell(sink, 90);
        cell(cheapDeadEnd, 100);
        cell(alternate, 110);
        cell(descent, 95);
        cell(outlet, 80);

        return world.prepare(head.getRegion(), head).trace(head);
    }

    private static Flowline path(CellPos... cells) {
        return new Flowline(List.of(cells), cells[cells.length - 1], true);
    }

    private RiverRegion build() {
        return build(pos -> RiverWorld.LAND_HEIGHT);
    }

    private RiverRegion build(ToIntFunction<BlockPos> crossingHeight) {
        FlowlineTracer tracer = world.prepare(source.getRegion(), source);
        return RiverNetwork.assemble(Set.of(source.getRegion()), tracer.data(), crossingHeight).get(source.getRegion());
    }

    private RiverRegion buildWithEstimates(ToIntFunction<BlockPos> ground) {
        SampleProvider provider = mock(SampleProvider.class);
        when(provider.estimatedHeight(anyInt(), anyInt())).thenAnswer(call ->
            ground.applyAsInt(new BlockPos(call.getArgument(0, Integer.class), 0, call.getArgument(1, Integer.class))));
        SampleCache cache = mock(SampleCache.class);
        when(cache.provider()).thenReturn(provider);
        var root = source.getRegion();
        world.prepare(root, source);
        try (var samples = mockStatic(SampleCache.class)) {
            samples.when(SampleCache::get).thenReturn(cache);
            return RiverNetwork.build(Set.of(root), new FinalizedPaths(), () -> { }, 0, world.seaLevel(), world::classify).get(root);
        }
    }

    private void cell(CellPos pos, int y, FlowDirection... flow) {
        terrain.put(pos, RiverWorld.land(pos, y, Feature.RUN, List.of(flow)));
    }
}
