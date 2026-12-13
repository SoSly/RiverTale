package org.sosly.rivertale.river;

import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.terrain.CarveProposal.WaterFill;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SurfaceTaperPlannerTest {
    private static final CellPos UPSTREAM = new CellPos(-10, -7);
    private static final CellPos DOWNSTREAM = new CellPos(-11, -7);
    private static final int RIVER_Z = -416;

    @Test
    void aLipOneBlockPastTheCellBoundaryTapersTheUpstreamChunkJustLikeAnInteriorLip() {
        RiverSpline approach = reach(-576, 63, -640, 63);
        RiverSpline seam = reach(-640, 63, -641, 63);
        RiverSpline drop = reach(-641, 63, -642, 62);
        RiverSpline foot = reach(-642, 62, -704, 62);
        List<RiverSpline> upstreamPaths = List.of(approach);
        List<RiverSpline> downstreamPaths = List.of(seam, drop, foot);
        Watershed watershed = mock(Watershed.class);
        when(watershed.downstream(UPSTREAM)).thenReturn(DOWNSTREAM);
        when(watershed.upstream(DOWNSTREAM)).thenReturn(Set.of(UPSTREAM));
        Map<CellPos, List<RiverSpline>> paths = SurfaceTaperPlanner.plan(watershed,
            Map.of(UPSTREAM, upstreamPaths, DOWNSTREAM, downstreamPaths), () -> { });
        Map<CellPos, List<RiverSpline>> withoutCellEdge = SurfaceTaperPlanner.plan(Watershed.fromLinks(UPSTREAM, Map.of()),
            Map.of(UPSTREAM, List.of(reach(-576, 63, -641, 63), drop, foot)), () -> { });

        RiverSpline tapered = paths.get(UPSTREAM).get(0);
        RiverSpline interior = withoutCellEdge.get(UPSTREAM).get(0);
        for (int x = -640; x <= -630; x++) {
            assertEquals(lowering(interior, x + 0.5), lowering(tapered, x + 0.5), "x=" + x);
        }
        Cell up = new Cell(UPSTREAM, Set.of()).withCellY(64);
        Cell down = new Cell(DOWNSTREAM, Set.of()).withCellY(64);
        when(watershed.elevatedCell(UPSTREAM)).thenReturn(up);
        when(watershed.elevatedCell(DOWNSTREAM)).thenReturn(down);
        when(watershed.flow(UPSTREAM)).thenReturn(OptionalDouble.of(1));
        when(watershed.flow(DOWNSTREAM)).thenReturn(OptionalDouble.of(1));
        when(watershed.waterlineSplines(UPSTREAM)).thenReturn(paths.get(UPSTREAM));
        when(watershed.waterlineSplines(DOWNSTREAM)).thenReturn(paths.get(DOWNSTREAM));

        assertEquals(0, water(up, watershed, -633).surfaceLowering());
        assertEquals(4, water(up, watershed, -637).surfaceLowering());
        assertEquals(7, water(up, watershed, -640).surfaceLowering());
        assertEquals(8, water(down, watershed, -641).surfaceLowering());
        assertEquals(0, water(down, watershed, -644).surfaceLowering());
    }

    @Test
    void aShortLowerShelfDoesNotDisqualifyTheUpperLipButDoesNotGrowANewApproach() {
        List<RiverSpline> paths = plan(List.of(reach(0, 80, 12, 80), reach(12, 80, 13, 79), reach(13, 79, 13.5, 79),
            reach(13.5, 79, 14.5, 78), reach(14.5, 78, 20, 78)));
        RiverSpline approach = paths.get(0);
        assertEquals(0, lowering(approach, 4));
        assertEquals(4, lowering(approach, 8));
        assertEquals(8, lowering(approach, 12));
        assertEquals(0, lowering(paths.get(2), 13.4));
    }

    @Test
    void successiveHalfStepsStopAtThePreviousPitchAndLeaveContinuousSteepCutsAlone() {
        List<RiverSpline> stairs = plan(List.of(reach(0, 80, 12, 80), reach(12, 80, 13, 79), reach(13, 79, 18, 79),
            reach(18, 79, 19, 78), reach(19, 78, 24, 78)));
        assertEquals(0, lowering(stairs.get(2), 13));
        assertEquals(4, lowering(stairs.get(2), 15.5));
        assertEquals(8, lowering(stairs.get(2), 18));
        assertEquals(0, lowering(stairs.get(4), 21));

        List<RiverSpline> waterfall = plan(List.of(reach(0, 90, 8, 90), reach(8, 90, 9, 89), reach(9, 89, 10, 88),
            reach(10, 88, 15, 88)));
        assertEquals(0, lowering(waterfall.get(0), 7));
        assertEquals(0, lowering(waterfall.get(1), 8.8));
        assertEquals(0, lowering(waterfall.get(2), 9.8));
    }

    @Test
    void bothTributariesMeetTheSameTaperAtTheirJoin() {
        RiverSpline west = reach(-10, 80, 0, 80);
        RiverSpline north = t -> new Vec3(0, 80, RIVER_Z + 0.5 - 4 * (1 - t));
        List<RiverSpline> paths = plan(List.of(west, north, reach(0, 80, 2, 80), reach(2, 80, 3, 79), reach(3, 79, 8, 79)));
        assertEquals(6, paths.get(0).surfaceLoweringAt(1, 80));
        assertEquals(6, paths.get(1).surfaceLoweringAt(1, 80));
        assertEquals(6, paths.get(2).surfaceLoweringAt(0, 80));
    }

    @Test
    void twoUnconnectedCellsDoNotShareATaperJustBecauseTheirGeometryTouches() {
        Watershed watershed = Watershed.fromLinks(UPSTREAM, Map.of());
        Map<CellPos, List<RiverSpline>> paths = SurfaceTaperPlanner.plan(watershed, Map.of(
            UPSTREAM, List.of(reach(-576, 63, -640, 63)),
            DOWNSTREAM, List.of(reach(-640, 63, -641, 62), reach(-641, 62, -704, 62))), () -> { });
        assertEquals(0, lowering(paths.get(UPSTREAM).get(0), -639.5));
    }

    private static List<RiverSpline> plan(List<RiverSpline> paths) {
        return SurfaceTaperPlanner.plan(Watershed.fromLinks(UPSTREAM, Map.of()), Map.of(UPSTREAM, paths), () -> { }).get(UPSTREAM);
    }

    private static int lowering(RiverSpline path, double x) {
        double start = path.pointAt(0).x;
        double t = (x - start) / (path.pointAt(1).x - start);
        return path.surfaceLoweringAt(t, (int) Math.floor(path.pointAt(t).y));
    }

    private static WaterFill water(Cell cell, Watershed watershed, int x) {
        return Feature.RUN.handler.carve(cell, watershed, new ChunkPos(x >> 4, RIVER_Z >> 4), 42, 63).stream()
            .filter(cut -> cut.x() == x && cut.z() == RIVER_Z && cut.face() == null && cut.water() != null)
            .map(cut -> cut.water()).findFirst().orElseThrow();
    }

    private static RiverSpline reach(double fromX, double fromY, double toX, double toY) {
        Vec3 start = new Vec3(fromX, fromY, RIVER_Z + 0.5);
        Vec3 end = new Vec3(toX, toY, RIVER_Z + 0.5);
        return t -> start.lerp(end, t);
    }
}
