package org.sosly.rivertale.cell.feature;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.CarveProposal;
import org.sosly.rivertale.terrain.ChannelSection.Profile;
import org.sosly.rivertale.terrain.CourseCarver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WaterfallCarverTest {
    private final Cell upstream = cell(-1, 100);
    private final Cell falls = cell(0, 100);
    private final Cell downstream = cell(1, 80);
    private final FeatureHandler handler = Feature.WATERFALL.handler;
    private final Watershed watershed = mock(Watershed.class);

    @Test
    void flatApproachAndFootMeetABoundedGrooveAtThePreviewedFace() {
        when(watershed.upstream(falls.pos())).thenReturn(Set.of(upstream.pos()));
        when(watershed.downstream(falls.pos())).thenReturn(downstream.pos());
        when(watershed.elevatedCell(upstream.pos())).thenReturn(upstream);
        when(watershed.elevatedCell(downstream.pos())).thenReturn(downstream);
        when(watershed.flow(upstream.pos())).thenReturn(OptionalDouble.of(18));
        when(watershed.flow(falls.pos())).thenReturn(OptionalDouble.of(18));

        List<RiverSpline> paths = handler.buildSplines(falls, List.of(upstream), Optional.of(downstream), 42);
        RiverSpline face = paths.get(2);
        assertEquals(96, bedAt(paths.get(0).pointAt(0)));
        assertEquals(95, bedAt(face.pointAt(0).add(-1, 0, 0)));
        BlockPos groove = BlockPos.containing(face.pointAt(0.5).add(-1, 0, 0));
        assertTrue(columnAt(groove).stream().anyMatch(cut -> cut.face() != null
            && cut.face().minY() <= groove.getY() && cut.face().maxY() >= groove.getY()));
        assertEquals(76, bedAt(face.pointAt(1).add(1, 0, 0)));
        assertEquals(76, bedAt(paths.get(3).pointAt(1)));
    }

    @Test
    void impactIsAtTheLandingEvenWhenLakeWaterPreventsAPlungePool() {
        List<RiverSpline> reaches = handler.buildWaterlineSplines(falls, List.of(upstream), Optional.of(downstream), 42, 63);
        Vec3 landing = reaches.get(3).pointAt(0);
        assertTrue(Waterfall.planPoolEnd(reaches, 18, 18, 64, 42, pos -> 100, pos -> true, false, () -> { }).isEmpty());
        assertEquals(Optional.of(BlockPos.containing(landing)), Waterfall.impact(reaches));
        assertTrue(Waterfall.impact(reaches.subList(0, 2)).isEmpty());
    }

    @Test
    void nearVerticalFaceCutsDepthUpstreamRatherThanBelowTheWaterline() {
        RiverSpline descent = t -> new Vec3(8.5 + t, 100 - 20 * t, 8.5);
        List<CarveProposal> cuts = CourseCarver.carve(List.of(descent), 24, 24, new ChunkPos(0, 0), 16);

        assertTrue(faceCuts(cuts, 7, 90, 8));
        assertTrue(faceCuts(cuts, 6, 90, 8));
        assertTrue(faceCuts(cuts, 5, 90, 8));
        assertFalse(faceCuts(cuts, 4, 90, 8));
        assertFalse(faceCuts(cuts, 10, 90, 8));
        assertFalse(faceCuts(cuts, 8, 101, 8));
        assertTrue(cuts.stream().allMatch(cut -> cut.face() != null));
    }

    @Test
    void theFallingSheetNarrowsWhileKeepingAtLeastThreeQuartersOfItsWetSlice() {
        RiverSpline descent = t -> new Vec3(8.5 + t, 100 - 20 * t, 8.5);
        when(watershed.waterlineSplines(falls.pos())).thenReturn(List.of(descent));
        when(watershed.flow(falls.pos())).thenReturn(OptionalDouble.of(24));
        ChunkPos chunk = new ChunkPos(0, 0);
        List<CarveProposal> original = wetAtY(handler.carve(falls, watershed, chunk, 42, 63), 90);
        when(watershed.channelGrade(falls.pos())).thenReturn(OptionalDouble.of(20));
        List<CarveProposal> varied = wetAtY(handler.carve(falls, watershed, chunk, 42, 63), 90);
        assertTrue(varied.stream().map(CarveProposal::z).distinct().count() < original.stream().map(CarveProposal::z).distinct().count());
        assertTrue(varied.stream().map(BlockColumn::at).distinct().count()
            >= Math.ceil(0.75 * original.stream().map(BlockColumn::at).distinct().count()));
    }

    private static List<CarveProposal> wetAtY(List<CarveProposal> cuts, int y) {
        return cuts.stream().filter(cut -> cut.water() != null && cut.face() != null && cut.face().minY() <= y && y <= cut.face().maxY()).toList();
    }

    private record BlockColumn(int x, int z) {
        private static BlockColumn at(CarveProposal cut) {
            return new BlockColumn(cut.x(), cut.z());
        }
    }

    @Test
    void extraDepthDoesNotWidenTheSteepGroove() {
        RiverSpline descent = t -> new Vec3(8.5 + t, 100 - 20 * t, 8.25);
        List<CarveProposal> cuts = CourseCarver.carve(List.of(descent), 1, 1, new ChunkPos(0, 0), 16, Profile.HEADWATER);

        assertTrue(faceCuts(cuts, 7, 90, 8));
        assertFalse(faceCuts(cuts, 8, 90, 9));
    }

    private boolean faceCuts(List<CarveProposal> cuts, int x, int y, int z) {
        return cuts.stream().anyMatch(cut -> cut.x() == x && cut.z() == z && cut.face() != null
            && cut.face().minY() <= y && cut.face().maxY() >= y);
    }

    private long bedAt(Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        List<CarveProposal> cuts = columnAt(pos).stream().filter(cut -> cut.face() == null && cut.bank() == null).toList();
        assertEquals(1, cuts.size());
        return Math.round(cuts.get(0).bedY());
    }

    private List<CarveProposal> columnAt(BlockPos pos) {
        return handler.carve(falls, watershed, new ChunkPos(pos), 42, 63).stream()
            .filter(cut -> cut.x() == pos.getX() && cut.z() == pos.getZ()).toList();
    }

    private static Cell cell(int x, int y) {
        return new Cell(new CellPos(x, 0), Set.of()).withCellY(y);
    }
}
