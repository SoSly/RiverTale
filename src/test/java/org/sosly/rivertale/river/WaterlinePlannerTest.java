package org.sosly.rivertale.river;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.networking.WaterlinePreviewData;
import org.sosly.rivertale.region.Region;
import org.sosly.rivertale.region.RegionType;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.terrain.CarveProposal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaterlinePlannerTest {
    @Test
    void samplesEveryFourHorizontalBlocksWithASeparateEndSample() {
        RiverSpline reach = t -> new Vec3(13 * t, 240 - 12 * t, 0);
        List<BlockPos> samples = new ArrayList<>();
        WaterlineReach waterline = new WaterlineReach(reach, pos -> {
            samples.add(pos);
            return pos.getX() == 4 ? 224 : 228;
        }, 63, Double.POSITIVE_INFINITY);

        assertEquals(List.of(new BlockPos(0, 0, 0), new BlockPos(4, 0, 0), new BlockPos(8, 0, 0),
            new BlockPos(12, 0, 0), new BlockPos(13, 0, 0)), samples);
        assertEquals(new Vec3(2, 225, 0), waterline.pointAt(2.0 / 13));
        assertEquals(new Vec3(4, 223, 0), waterline.pointAt(4.0 / 13));
        assertEquals(new Vec3(8, 223, 0), waterline.pointAt(8.0 / 13));
        assertEquals(new Vec3(13, 223, 0), waterline.pointAt(1));
    }

    @Test
    void keepsThePlannedProfileWhenItIsAlreadyLowerButNeverDropsBelowTheSeaFloor() {
        RiverSpline planned = t -> new Vec3(12 * t, 100 - 6 * t, 0);
        WaterlineReach highGround = new WaterlineReach(planned, pos -> 228, 63, Double.POSITIVE_INFINITY);
        WaterlineReach lowGround = new WaterlineReach(planned, pos -> pos.getX() == 4 ? 58 : 228, 63,
            Double.POSITIVE_INFINITY);

        assertEquals(planned.pointAt(0.25), highGround.pointAt(0.25));
        assertEquals(62, lowGround.pointAt(4.0 / 12).y);
        assertEquals(62, lowGround.pointAt(1).y);
    }

    @Test
    void nativeOutletsContinueIntoTheWaterColumnAtItsOwnLevel() {
        CellPos upstream = new CellPos(0, 0);
        CellPos shore = new CellPos(1, 0);
        Watershed topology = Watershed.fromLinks(shore, Map.of(upstream, shore));
        var cells = Map.of(upstream, cell(upstream, Feature.RUN, 100), shore, cell(shore, Feature.RUN, 85));
        for (int localTop : List.of(61, 62, 72)) {
            BlockPos wet = new BlockPos(shore.getMaxBlockX() + 3, localTop, shore.getMiddleBlockZ());
            var targets = new ShoreOutlets(Map.of(), Map.of(shore, wet));
            var plan = topology.withWaterlines(cells, pos -> pos.getX() < wet.getX() ? 90 : 55,
                63, 1L, Map.of(), targets, ignored -> false, () -> { });
            var reaches = plan.waterlineSplines(shore);
            assertEquals(wet, BlockPos.containing(reaches.get(reaches.size() - 1).pointAt(1)));
        }
    }

    @Test
    void bothBranchesJoinTheSameWaterlineAndTheStemCantRiseFromIt() {
        List<RiverSpline> paths = List.of(t -> new Vec3(8 * t, 90, 8 - 8 * t),
            t -> new Vec3(8 * t, 90, 8 * t - 8), t -> new Vec3(8 + 8 * t, 90, 0));
        List<WaterlineReach> reaches = WaterlinePlanner.planCell(paths,
            pos -> pos.getZ() < 0 && pos.getX() > 1 ? 80 : 100, 63, Double.POSITIVE_INFINITY);

        Vec3 join = new Vec3(8, 79, 0);
        assertEquals(90, reaches.get(0).pointAt(0).y);
        assertEquals(join, reaches.get(0).pointAt(1));
        assertEquals(join, reaches.get(1).pointAt(1));
        assertEquals(join, reaches.get(2).pointAt(0));
        assertEquals(79, reaches.get(2).endY());
    }

    @Test
    void lowersTheWholeWaterfallProfileWithoutMovingItsPathAndSharesTheExitDownstream() {
        CellPos source = new CellPos(-4, 0);
        CellPos falls = new CellPos(-3, 0);
        CellPos outlet = new CellPos(-2, 0);
        Watershed topology = Watershed.fromLinks(outlet, Map.of(source, falls, falls, outlet));
        Map<CellPos, CellData> classified = Map.of(source, cell(source, Feature.RUN, 100),
            falls, cell(falls, Feature.WATERFALL, 100), outlet, cell(outlet, Feature.RUN, 85));
        List<RiverSpline> original = Feature.WATERFALL.handler.buildWaterlineSplines(classified.get(falls).cell(),
            List.of(classified.get(source).cell()), Optional.of(classified.get(outlet).cell()), 42, 63);
        Watershed watershed = topology.withWaterlines(classified,
            pos -> pos.getX() > falls.getMinBlockX() && pos.getX() < falls.getMaxBlockX() ? 81 : 110, 63, 42, () -> { });
        List<RiverSpline> adjusted = watershed.waterlineSplines(falls);

        assertEquals(original.size(), adjusted.size());
        double lastY = 99;
        for (int i = 0; i < adjusted.size(); i++) {
            for (int step = 0; step <= 20; step++) {
                double t = step / 20.0;
                Vec3 point = adjusted.get(i).pointAt(t);
                assertEquals(original.get(i).pointAt(t).x, point.x);
                assertEquals(original.get(i).pointAt(t).z, point.z);
                assertTrue(point.y <= lastY);
                lastY = point.y;
            }
        }
        Vec3 exit = adjusted.get(adjusted.size() - 1).pointAt(1);
        assertEquals(80, exit.y);
        assertEquals(exit, watershed.waterlineSplines(outlet).get(0).pointAt(0));

        Region region = new Region(falls.getRegion(), RegionType.FLUVIAL);
        RiverRegion view = new RiverRegion(region, classified, List.of(), List.of(watershed));
        CompoundTag encoded = WaterlinePreviewData.encode(view);
        List<List<Vec3>> preview = WaterlinePreviewData.decode(encoded, region.pos(), CommonConfig.get().cellsPerRegion()).get(falls);
        List<Vec3> last = preview.get(preview.size() - 1);
        assertEquals(exit, last.get(last.size() - 1));
    }

    @Test
    void spreadsTheMountainWaterfallsDropWithoutChangingTheMeanderOrDownstreamCrossing() {
        CellPos source = new CellPos(0, 0);
        CellPos approach = new CellPos(1, 0);
        CellPos mountain = new CellPos(2, 0);
        CellPos valley = new CellPos(3, 0);
        Watershed topology = Watershed.fromLinks(valley, Map.of(source, approach, approach, mountain, mountain, valley));
        Map<CellPos, CellData> classified = Map.of(source, cell(source, Feature.SPRING, 120), approach, cell(approach, Feature.RUN, 101),
            mountain, cell(mountain, Feature.WATERFALL, 101), valley, cell(valley, Feature.RUN, 89));
        Watershed planned = topology.withWaterlines(classified, pos -> {
            if (pos.getX() < approach.getMinBlockX() + 8) {
                return 101;
            }
            return pos.getX() < mountain.getMaxBlockX() - 4 ? 140 : 89;
        }, 63, 42, () -> { });

        assertEquals(CellTag.SWALLET, CellTag.dominantUnderground(planned.tags(approach)).orElseThrow());
        assertEquals(CellTag.RESURGENCE, CellTag.dominantUnderground(planned.tags(mountain)).orElseThrow());
        assertTrue(planned.tags(valley).isEmpty());
        List<RiverSpline> fallPaths = planned.waterlineSplines(mountain);
        assertTrue(fallPaths.get(0).tunnelClearanceAt(0) >= 3);
        RiverSpline smoothed = fallPaths.get(2);
        RiverSpline waterfall = Feature.WATERFALL.handler.buildWaterlineSplines(classified.get(mountain).cell(),
            List.of(classified.get(approach).cell()), Optional.of(classified.get(valley).cell()), 42, 63).get(2);
        assertEquals(waterfall.pointAt(0.5).x, smoothed.pointAt(0.5).x);
        assertEquals(waterfall.pointAt(0.5).z, smoothed.pointAt(0.5).z);
        assertTrue(smoothed.tunnelClearanceAt(0.5) >= 3);
        double middleDrop = smoothed.pointAt(0).y - smoothed.pointAt(1).y;
        assertTrue(middleDrop > 0 && middleDrop < 1);
        Vec3 exit = fallPaths.get(fallPaths.size() - 1).pointAt(1);
        assertEquals(88, exit.y);
        assertEquals(exit, planned.waterlineSplines(valley).get(0).pointAt(0));
    }

    @Test
    void attachesThePoolToTheFinalWaterfallWithoutChangingTheWaterlineUsedForPreview() {
        CellPos source = new CellPos(-1, 0);
        CellPos falls = new CellPos(0, 0);
        CellPos outlet = new CellPos(1, 0);
        Map<CellPos, CellData> classified = Map.of(source, cell(source, Feature.RUN, 100),
            falls, cell(falls, Feature.WATERFALL, 100), outlet, cell(outlet, Feature.RUN, 81));
        Cell waterfall = classified.get(falls).cell();
        List<RiverSpline> raw = Feature.WATERFALL.handler.buildWaterlineSplines(waterfall,
            List.of(classified.get(source).cell()), Optional.of(classified.get(outlet).cell()), 42, 63);
        BlockPos foot = BlockPos.containing(raw.get(3).pointAt(0));
        ToIntFunction<BlockPos> ground = point -> point.getX() < foot.getX() ? 100 : 81;
        PreparedRiverData terrain = new PreparedRiverData(Map.of(), classified, Map.of(), Map.of(), Map.of(), Map.of(), 0, 63);
        Watershed topology = Watershed.fromLinks(outlet, Map.of(source, falls, falls, outlet))
            .withElevations(terrain, 0, ground).withFlowAccumulation(1, 0);
        Watershed valley = topology.withWaterlines(classified, ground, 63, 42, () -> { });
        BlockPos fittedFoot = BlockPos.containing(valley.waterlineSplines(falls).get(3).pointAt(0));
        Watershed lake = topology.withWaterlines(classified, ground, 63, 42, Map.of(), new ShoreOutlets(Map.of(), Map.of()),
            fittedFoot::equals, () -> { });

        assertTrue(valley.plungePoolEnd(falls).isPresent());
        assertTrue(lake.plungePoolEnd(falls).isEmpty());
        assertTrue(valley.plungePoolEnd(outlet).isEmpty());
        assertEquals(lake.waterlineSplines(falls).stream().map(RiverSpline::previewPoints).toList(),
            valley.waterlineSplines(falls).stream().map(RiverSpline::previewPoints).toList());
        ChunkPos chunk = new ChunkPos(fittedFoot.east(4));
        List<CarveProposal> pool = Feature.WATERFALL.handler.carve(waterfall, valley, chunk, 42, 63);
        List<CarveProposal> normal = Feature.WATERFALL.handler.carve(waterfall, lake, chunk, 42, 63);
        double poolFloor = deepestBed(pool, 80);
        assertTrue(poolFloor <= 75.5);
        assertTrue(deepestBed(normal, 80) > poolFloor + 1);
    }

    private static double deepestBed(List<CarveProposal> cuts, int waterY) {
        return cuts.stream().filter(cut -> cut.face() == null && cut.water() != null && cut.water().topY() == waterY)
            .mapToDouble(CarveProposal::bedY).min().orElseThrow();
    }

    @Test
    void setsTheWetFaceBackEvenWhenTheEstimatedCenterlineIsFullySupported() {
        CellPos source = new CellPos(-1, 0);
        CellPos falls = new CellPos(0, 0);
        CellPos outlet = new CellPos(1, 0);
        Map<CellPos, CellData> classified = Map.of(source, cell(source, Feature.RUN, 100),
            falls, cell(falls, Feature.WATERFALL, 100), outlet, cell(outlet, Feature.RUN, 81));
        PreparedRiverData data = new PreparedRiverData(Map.of(), classified, Map.of(), Map.of(), Map.of(), Map.of(), 0, 63);
        ToIntFunction<BlockPos> estimate = ignored -> 101;
        Watershed topology = Watershed.fromLinks(outlet, Map.of(source, falls, falls, outlet))
            .withElevations(data, 0, estimate).withFlowAccumulation(1, 0);
        Watershed fitted = topology.withWaterlines(classified, estimate, 63, 42, () -> { });
        RiverSpline face = fitted.waterlineSplines(falls).get(2);
        Cell cell = classified.get(falls).cell();
        RiverSpline raw = Feature.WATERFALL.handler.buildWaterlineSplines(cell,
            List.of(classified.get(source).cell()), Optional.of(classified.get(outlet).cell()), 42, 63).get(2);
        List<Vec3> preview = face.previewPoints();
        assertEquals(fitted.waterlineSplines(falls).get(1).pointAt(1), preview.get(0));
        assertEquals(fitted.waterlineSplines(falls).get(3).pointAt(0), preview.get(preview.size() - 1));
        assertTrue(face.pointAt(0.5).x < raw.pointAt(0.5).x);
        ChunkPos chunk = new ChunkPos(BlockPos.containing(face.pointAt(0.5)));
        assertTrue(Feature.WATERFALL.handler.carve(cell, fitted, chunk, 42, 63).stream()
            .anyMatch(cut -> cut.face() != null && cut.water() == null));
    }

    @Test
    void everySourceTypeRejectsSwalletsButCoverCanStartOneInTheDownstreamCell() {
        CellPos source = new CellPos(2, 0);
        CellPos mountain = new CellPos(1, 0);
        CellPos valley = new CellPos(0, 0);
        Watershed topology = Watershed.fromLinks(valley, Map.of(source, mountain, mountain, valley));
        for (Feature feature : List.of(Feature.SNOWMELT, Feature.SEEP, Feature.CRATER, Feature.SPRING)) {
            Map<CellPos, CellData> classified = Map.of(source, cell(source, feature, 100),
                mountain, cell(mountain, Feature.RUN, 99), valley, cell(valley, Feature.RUN, 89));
            Watershed plan = topology.withWaterlines(classified, pos -> pos.getX() > valley.getMiddleBlockX() ? 145 : 89,
                63, 42, () -> { });

            assertOpenCell(plan, source, feature);
            assertStartsDownstream(plan, mountain);
        }
    }

    @Test
    void qualifyingCoverStartsSwalletInTheWaterfallCellWithoutClosingTheSource() {
        CellPos source = new CellPos(3, 0);
        CellPos falls = new CellPos(2, 0);
        CellPos mountain = new CellPos(1, 0);
        CellPos valley = new CellPos(0, 0);
        Watershed topology = Watershed.fromLinks(valley, Map.of(source, falls, falls, mountain, mountain, valley));
        Map<CellPos, CellData> classified = Map.of(source, cell(source, Feature.SNOWMELT, 120), falls, cell(falls, Feature.WATERFALL, 120),
            mountain, cell(mountain, Feature.RUN, 94), valley, cell(valley, Feature.RUN, 89));
        Watershed plan = topology.withWaterlines(classified, pos -> pos.getX() > valley.getMiddleBlockX() ? 160 : 89,
            63, 42, () -> { });

        assertOpenCell(plan, source, Feature.SNOWMELT);
        assertEquals(CellTag.SWALLET, CellTag.dominantUnderground(plan.tags(falls)).orElseThrow());
        assertTrue(plan.waterlineSplines(falls).stream().anyMatch(reach -> reach.tunnelClearanceAt(0.5) > 0));
    }

    @Test
    void preservesEveryRoleWhenATunnelEntersAndExitsInTheWaterfallCell() {
        CellPos source = new CellPos(0, 0);
        CellPos falls = new CellPos(1, 0);
        CellPos valley = new CellPos(2, 0);
        Map<CellPos, CellData> classified = Map.of(source, cell(source, Feature.SNOWMELT, 120),
            falls, cell(falls, Feature.WATERFALL, 120), valley, cell(valley, Feature.RUN, 89));
        ToIntFunction<BlockPos> ground = pos -> {
            int x = pos.getX();
            if (x < falls.getMiddleBlockX() - 8) {
                return 120;
            }
            return x < falls.getMiddleBlockX() + 8 ? 160 : 89;
        };
        PreparedRiverData data = new PreparedRiverData(Map.of(), classified, Map.of(), Map.of(), Map.of(), Map.of(), 0, 63);
        Watershed plan = Watershed.fromLinks(valley, Map.of(source, falls, falls, valley))
            .withElevations(data, 0, ground).withFlowAccumulation(1, 0)
            .withWaterlines(classified, ground, 63, 42, () -> { });
        Set<CellTag> tags = Set.of(CellTag.SWALLET, CellTag.SUBTERRANEAN, CellTag.RESURGENCE);
        assertEquals(tags, plan.tags(falls));
        assertEquals(CellTag.RESURGENCE, CellTag.dominantUnderground(plan.tags(falls)).orElseThrow());
        assertTrue(plan.tags(source).isEmpty());
        assertTrue(plan.tags(valley).isEmpty());

        Cell waterfall = classified.get(falls).cell();
        Cell tagged = waterfall.withAddedTags(plan.tags(falls));
        assertEquals(Feature.WATERFALL, tagged.feature());
        assertEquals(tags, tagged.withCellY(115).withOverFill(2).withFlowDirections(List.of()).withFeature(Feature.RUN).tags());
        ChunkPos chunk = new ChunkPos(new BlockPos(falls.getMiddleBlockX(), 0, falls.getMiddleBlockZ()));
        List<CarveProposal> cuts = waterfall.feature().handler.carve(waterfall, plan, chunk, 42, 63);
        assertTrue(cuts.stream().anyMatch(CarveProposal::lushCave));
        assertTrue(cuts.stream().filter(CarveProposal::lushCave)
            .allMatch(cut -> cut.cave() != null || cut.roofY() != Integer.MAX_VALUE));
        assertTrue(cuts.stream().anyMatch(cut -> cut.water() != null && !cut.lushCave()));
        assertTrue(plan.waterfallHideout(falls).isEmpty());
        assertEquals(cuts, tagged.feature().handler.carve(tagged, plan, chunk, 42, 63));
        Watershed.Geometry geometry = plan.geometry();
        Watershed baseline = plan.withGeometry(new Watershed.Geometry(geometry.elevations(), geometry.flows(), geometry.waterlines(),
            Map.of(falls, Set.of(CellTag.SUBTERRANEAN, CellTag.RESURGENCE)), geometry.plungePoolEnds(), Map.of(), geometry.spillways()));
        List<CarveProposal> original = waterfall.feature().handler.carve(waterfall, baseline, chunk, 42, 63);
        assertEquals(original.size(), cuts.size());
        for (int i = 0; i < original.size(); i++) {
            CarveProposal cut = original.get(i);
            assertEquals(cuts.get(i), cuts.get(i).lushCave() ? cut.withLushCave() : cut);
        }
    }

    @Test
    void selectsAnEnclosedPocketOnARealFittedWaterfallWithoutChangingItsCourse() {
        CellPos source = new CellPos(-1, 0);
        CellPos falls = new CellPos(0, 0);
        CellPos outlet = new CellPos(0, 1);
        Map<CellPos, CellData> classified = Map.of(source, cell(source, Feature.RUN, 100),
            falls, cell(falls, Feature.WATERFALL, 100), outlet, cell(outlet, Feature.RUN, 81));
        ToIntFunction<BlockPos> ground = pos -> pos.getX() + pos.getZ() < 2 * falls.getMiddleBlockX() + 3 ? 100 : 81;
        PreparedRiverData data = new PreparedRiverData(Map.of(), classified, Map.of(), Map.of(), Map.of(), Map.of(), 0, 63);
        Watershed topology = Watershed.fromLinks(outlet, Map.of(source, falls, falls, outlet))
            .withElevations(data, 0, ground).withFlowAccumulation(1, 0);
        for (long seed = 0; seed < 100; seed++) {
            Watershed plan = topology.withWaterlines(classified, ground, 63, seed, () -> { });
            if (plan.waterfallHideout(falls).isEmpty()) {
                continue;
            }
            assertTrue(plan.tags(falls).isEmpty());
            Cell waterfall = classified.get(falls).cell();
            BlockPos point = BlockPos.containing(plan.waterfallHideout(falls).orElseThrow().entrance());
            ChunkPos chunk = new ChunkPos(point);
            List<CarveProposal> cuts = waterfall.feature().handler.carve(waterfall, plan, chunk, seed, 63);
            assertTrue(cuts.stream().anyMatch(CarveProposal::lushCave));
            assertTrue(cuts.stream().filter(CarveProposal::lushCave).noneMatch(cut -> cut.water() != null));
            assertTrue(cuts.stream().anyMatch(cut -> cut.face() != null && cut.water() != null));
            return;
        }
        throw new AssertionError("No seeded hideout on the fitted waterfall");
    }

    private static void assertOpenCell(Watershed plan, CellPos cell, Feature feature) {
        assertTrue(plan.tags(cell).isEmpty(), feature.name());
        List<RiverSpline> paths = plan.waterlineSplines(cell);
        assertFalse(paths.isEmpty(), feature.name());
        for (RiverSpline reach : paths) {
            for (int i = 0; i <= 20; i++) {
                assertEquals(0, reach.tunnelClearanceAt(i / 20.0), feature.name());
            }
        }
    }

    private static void assertStartsDownstream(Watershed plan, CellPos cell) {
        RiverSpline downstream = plan.waterlineSplines(cell).get(0);
        assertEquals(0, downstream.tunnelClearanceAt(0));
        assertTrue(downstream.tunnelClearanceAt(0.1) > 0);
        assertEquals(CellTag.SWALLET, CellTag.dominantUnderground(plan.tags(cell)).orElseThrow());
    }

    private static CellData cell(CellPos pos, Feature feature, int height) {
        return new CellData(new Cell(pos, Set.of()).withFeature(feature).withCellY(height), height);
    }
}
