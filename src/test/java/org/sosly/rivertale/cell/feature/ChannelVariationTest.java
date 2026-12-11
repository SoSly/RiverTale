package org.sosly.rivertale.cell.feature;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.CarveProposal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChannelVariationTest {
    private static final long SEED = 42;
    private static final double CAP = 0.25;

    @Test
    void aTwelveBlockSliceCannotLoseMoreThanThreeEvenWhenBothDimensionsShrink() {
        ChannelSection usual = new ChannelSection(3.5, 2.25);
        CrossSection cut = CrossSection.BED;
        ChannelSection varied = cut.limit(usual, usual.wetRadius() * 0.78, 1.6, 16, CAP);
        assertEquals(12, cut.waterBlocks(usual, 0));
        assertTrue(cut.waterBlocks(varied, 0) >= 9);
        assertTrue(varied.wetRadius() < usual.wetRadius());
        assertAreaAtEveryOffset(cut, usual, varied, CAP);
    }

    @Test
    void zeroLossStillLetsTheChannelNarrowWhenItDeepens() {
        ChannelSection usual = new ChannelSection(7, 5);
        CrossSection cut = CrossSection.BED;
        ChannelSection varied = cut.limit(usual, usual.wetRadius() * 0.8, 4, 16, 0);
        assertTrue(varied.wetRadius() < usual.wetRadius());
        assertTrue(varied.depth() > usual.depth());
        assertAreaAtEveryOffset(cut, usual, varied, 0);
    }

    @Test
    void steeperReachesPinchWithoutChangingTheNoiseOrTheWaterline() {
        var pos = new CellPos(0, 0);
        var watershed = mock(Watershed.class);
        when(watershed.channelGrade(pos)).thenReturn(OptionalDouble.of(0));
        ChannelVariation gentle = ChannelVariation.plan(watershed, pos, SEED, CAP);
        when(watershed.channelGrade(pos)).thenReturn(OptionalDouble.of(0.15));
        ChannelVariation steep = ChannelVariation.plan(watershed, pos, SEED, CAP);
        ChannelSection usual = new ChannelSection(11, 7);
        Vec3 station = new Vec3(40.5, 80, 8.5);

        ChannelSection lessSteep = gentle.at(usual, station, 1, 16, CrossSection.BED, 0);
        ChannelSection moreSteep = steep.at(usual, station, 1, 16, CrossSection.BED, 0);
        assertTrue(moreSteep.wetRadius() < lessSteep.wetRadius());
        assertTrue(moreSteep.depth() < lessSteep.depth());
        assertAreaAtEveryOffset(CrossSection.BED, usual, moreSteep, CAP);
        assertAreaAtEveryOffset(CrossSection.FACE, usual, steep.at(usual, station, 1, 16, CrossSection.FACE, 0), CAP);
    }

    @Test
    void neighboringCoursesAgreeAtTheirCrossingEvenWhenTheirGradesDiffer() {
        var west = new CellPos(0, 0);
        var east = new CellPos(1, 0);
        var watershed = mock(Watershed.class);
        when(watershed.downstream(west)).thenReturn(east);
        when(watershed.upstream(east)).thenReturn(Set.of(west));
        when(watershed.channelGrade(west)).thenReturn(OptionalDouble.of(0));
        when(watershed.channelGrade(east)).thenReturn(OptionalDouble.of(0.15));
        ChannelSection usual = new ChannelSection(11, 7);
        Vec3 crossing = Vec3.atLowerCornerOf(west.getCrossingBlockPosition(east, 80));
        ChannelVariation approach = ChannelVariation.plan(watershed, west, SEED, CAP);
        ChannelVariation departure = ChannelVariation.plan(watershed, east, SEED, CAP);
        assertEquals(approach.at(usual, crossing, 1, 16, CrossSection.BED, 0), departure.at(usual, crossing, 1, 16, CrossSection.BED, 0));
    }

    @Test
    void levelReachVariesAcrossChunksAndEveryCarvedSliceKeepsItsWaterlineAndArea() {
        var cell = new Cell(new CellPos(0, 0), Set.of()).withCellY(81);
        var watershed = mock(Watershed.class);
        when(watershed.flow(cell.pos())).thenReturn(OptionalDouble.of(32));
        RiverSpline path = t -> new Vec3(128 * t, 80, 32.5);
        when(watershed.waterlineSplines(cell.pos())).thenReturn(List.of(path));
        Map<Integer, Slice> usual = slices(cell, watershed, 8, 4, false);
        when(watershed.channelGrade(cell.pos())).thenReturn(OptionalDouble.of(0));
        Map<Integer, Slice> varied = slices(cell, watershed, 8, 4, false);
        Set<Slice> distinct = new HashSet<>();
        for (int x = 0; x < 128; x++) {
            Slice slice = varied.get(x);
            assertTrue(slice.area() >= Math.ceil(usual.get(x).area() * (1 - CAP)), "slice " + x);
            if (x > 0) {
                assertTrue(Math.abs(slice.width() - varied.get(x - 1).width()) <= 2, "width at slice " + x);
            }
            distinct.add(slice);
        }
        assertTrue(distinct.size() > 4);
        assertTrue(distinct.stream().map(Slice::width).distinct().count() > 1);
    }

    @Test
    void diagonalSlicesCountBlockColumnsOnBothAlignments() {
        var cell = new Cell(new CellPos(0, 0), Set.of()).withCellY(81);
        var watershed = mock(Watershed.class);
        when(watershed.flow(cell.pos())).thenReturn(OptionalDouble.of(32));
        when(watershed.waterlineSplines(cell.pos())).thenReturn(List.of(t -> new Vec3(16.5 + 64 * t, 80, 16.5 + 64 * t)));
        Map<Integer, Slice> usual = slices(cell, watershed, 7, 7, true);
        when(watershed.channelGrade(cell.pos())).thenReturn(OptionalDouble.of(0.15));
        Map<Integer, Slice> varied = slices(cell, watershed, 7, 7, true);
        for (int slice = 64; slice < 128; slice++) {
            assertTrue(varied.get(slice).area() >= Math.ceil(usual.get(slice).area() * (1 - CAP)), "diagonal slice " + slice);
        }
    }

    private static void assertAreaAtEveryOffset(CrossSection cut, ChannelSection usual, ChannelSection varied, double loss) {
        for (int i = 0; i <= 512; i++) {
            double phase = i / 1024.0;
            assertTrue(cut.waterBlocks(varied, phase) >= Math.ceil(cut.waterBlocks(usual, phase) * (1 - loss)), "phase " + phase);
        }
    }

    private static Map<Integer, Slice> slices(Cell cell, Watershed watershed, int chunksX, int chunksZ, boolean diagonal) {
        Map<Integer, Slice> result = new HashMap<>();
        for (int cx = 0; cx < chunksX; cx++) {
            for (int cz = 0; cz < chunksZ; cz++) {
                for (CarveProposal cut : Feature.RUN.handler.carve(cell, watershed, new ChunkPos(cx, cz), SEED)) {
                    if (cut.water() != null) {
                        assertEquals(80, cut.water().topY());
                        int slice = diagonal ? cut.x() + cut.z() : cut.x();
                        result.merge(slice, new Slice(1, 80 - (int) Math.round(cut.bedY())), Slice::plus);
                    }
                }
            }
        }
        return result;
    }

    private record Slice(int width, int area) {
        Slice plus(Slice other) {
            return new Slice(width + other.width, area + other.area);
        }
    }
}
