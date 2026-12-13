package org.sosly.rivertale.river;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellType;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.PreparedRiverData.CellData;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SplineEncodingTest {
    @Test
    void everyFeatureWaterlineRoundTripsWithoutTerrainInputs() {
        Cell center = new Cell(new CellPos(-1, 0), Set.of()).withCellY(110);
        Cell west = new Cell(new CellPos(-2, 0), Set.of()).withCellY(115);
        Cell north = new Cell(new CellPos(-1, -1), Set.of()).withCellY(116);
        Cell east = new Cell(new CellPos(0, 0), Set.of()).withCellY(90);
        for (Feature feature : Feature.values()) {
            List<Cell> entries = feature.type == CellType.SOURCE ? List.of()
                : feature == Feature.CONFLUENCE ? List.of(west, north) : List.of(west);
            Cell exit = switch (feature) {
                case CASCADE -> east.withCellY(104);
                case RAPIDS -> east.withCellY(107);
                default -> east;
            };
            List<RiverSpline> paths = feature.handler.buildWaterlineSplines(center.withFeature(feature), entries, Optional.of(exit), 42, 63);
            assertFalse(paths.isEmpty(), feature.name());
            paths.forEach(SplineEncodingTest::roundTrip);
        }
    }

    @Test
    void terrainLimitedTunnelKeepsItsRoofAndMouth() {
        CellPos cell = new CellPos(0, 0);
        Watershed watershed = Watershed.fromLinks(cell, Map.of());
        RiverSpline base = SplineShape.line(new Vec3(0, 100, 0), new Vec3(24, 95, 0));
        List<WaterlineReach> reaches = WaterlinePlanner.planCell(List.of(base), pos -> pos.getX() > 18 ? 92 : 150,
            63, Double.POSITIVE_INFINITY);
        var plan = SubterraneanPlanner.plan(watershed, Map.of(cell, reaches), pos -> pos.getX() > 16 ? 99 : 150,
            Set.of(), 4, pos -> true, () -> { });
        RiverSpline tunnel = plan.waterlines().get(cell).get(0);
        assertTrue(tunnel.tunnelClearanceAt(0.25) > 0);
        roundTrip(tunnel);
    }

    @Test
    void surfaceTaperKeepsTheLoweringForTheSelectedWaterBlock() {
        CellPos cell = new CellPos(0, 0);
        List<RiverSpline> base = List.of(SplineShape.line(new Vec3(0, 80, 0), new Vec3(12, 80, 0)),
            SplineShape.line(new Vec3(12, 80, 0), new Vec3(13, 79, 0)),
            SplineShape.line(new Vec3(13, 79, 0), new Vec3(24, 79, 0)));
        var planned = SurfaceTaperPlanner.plan(Watershed.fromLinks(cell, Map.of()), Map.of(cell, base), () -> { });
        RiverSpline tapered = planned.get(cell).get(0);
        assertEquals(8, tapered.surfaceLoweringAt(1, 80));
        roundTrip(tapered);
    }

    @Test
    void fittedWaterfallKeepsItsSetbackAndFallMetadata() {
        Cell source = new Cell(new CellPos(0, 0), Set.of()).withCellY(140).withFeature(Feature.SPRING);
        Cell fall = new Cell(new CellPos(1, 0), Set.of()).withCellY(130).withFeature(Feature.WATERFALL);
        Cell outlet = new Cell(new CellPos(2, 0), Set.of()).withCellY(105).withFeature(Feature.RUN);
        var cells = Map.of(source.pos(), new CellData(source, 140), fall.pos(), new CellData(fall, 130),
            outlet.pos(), new CellData(outlet, 105));
        Watershed watershed = Watershed.fromLinks(outlet.pos(), Map.of(source.pos(), fall.pos(), fall.pos(), outlet.pos()))
            .withFlowAccumulation(1, 1).withWaterlines(cells, pos -> 132, 63, 42, () -> { });
        var paths = watershed.waterlineSplines(fall.pos());
        assertTrue(paths.stream().map(SplineEncoding::encode).anyMatch(tag -> tag.getString("kind").equals("fitted")));
        paths.forEach(SplineEncodingTest::roundTrip);
    }

    private static void roundTrip(RiverSpline original) {
        var tag = SplineEncoding.encode(original);
        RiverSpline restored = SplineEncoding.decode(tag);
        assertEquals(tag, SplineEncoding.encode(restored));
        assertEquals(original.previewPoints(), restored.previewPoints());
        for (int i = 0; i <= 100; i++) {
            double t = i / 100.0;
            Vec3 point = original.pointAt(t);
            int waterY = Mth.floor(point.y);
            assertEquals(point, restored.pointAt(t));
            assertEquals(original.tunnelClearanceAt(t), restored.tunnelClearanceAt(t));
            assertEquals(original.mouthProgressAt(t), restored.mouthProgressAt(t));
            assertEquals(original.surfaceLoweringAt(t, waterY), restored.surfaceLoweringAt(t, waterY));
        }
    }
}
