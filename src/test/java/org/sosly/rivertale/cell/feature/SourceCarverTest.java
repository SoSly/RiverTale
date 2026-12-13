package org.sosly.rivertale.cell.feature;

import java.util.List;
import java.util.Optional;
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
import org.sosly.rivertale.terrain.CourseCarver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SourceCarverTest {
    @Test
    void evenZeroFlowSourcesCarveBothRillsAndConnectAtThePreviewedCrossing() {
        Cell cell = new Cell(new CellPos(0, 0), Set.of()).withCellY(80);
        Cell exit = new Cell(new CellPos(1, 0), Set.of()).withCellY(76);
        Watershed watershed = mock(Watershed.class);
        when(watershed.downstream(cell.pos())).thenReturn(exit.pos());
        when(watershed.elevatedCell(exit.pos())).thenReturn(exit);
        when(watershed.flow(cell.pos())).thenReturn(OptionalDouble.of(0));
        for (Feature feature : List.of(Feature.SPRING, Feature.SEEP, Feature.SNOWMELT, Feature.CRATER)) {
            FeatureHandler handler = feature.handler;
            List<RiverSpline> paths = handler.buildSplines(cell, List.of(), Optional.of(exit), 42);
            for (RiverSpline path : paths) {
                Vec3 point = path.pointAt(0.25);
                int x = (int) Math.floor(point.x);
                int z = (int) Math.floor(point.z);
                int cuts = 0;
                for (int offset = -1; offset <= 1; offset++) {
                    int row = z + offset;
                    List<CarveProposal> proposals = handler.carve(cell, watershed, new ChunkPos(x >> 4, row >> 4), 42, 63);
                    if (proposals.stream().anyMatch(p -> p.bank() == null && p.face() == null && p.x() == x && p.z() == row
                        && Math.round(p.bedY()) < 80)) {
                        cuts++;
                    }
                }
                assertTrue(cuts >= 2, feature.name());
            }
            Vec3 end = paths.get(paths.size() - 1).pointAt(1);
            int x = (int) end.x - 1;
            for (int z = (int) end.z - 1; z <= (int) end.z; z++) {
                int row = z;
                List<CarveProposal> proposals = handler.carve(cell, watershed, new ChunkPos(x >> 4, row >> 4), 42, 63);
                assertTrue(proposals.stream().anyMatch(p -> p.bank() == null && p.face() == null && p.x() == x && p.z() == row
                    && Math.round(p.bedY()) == 72), feature.name());
            }
        }
    }

    @Test
    void snowmeltPreservesNarrowRillsAndFlaresTheStemToMatchTheNextReach() {
        List<RiverSpline> paths = List.of(t -> new Vec3(8 * t, 80, 4.5 + 4 * t),
            t -> new Vec3(8 * t, 80, 12.5 - 4 * t), t -> new Vec3(8 + 8 * t, 80, 8.5));
        Snowmelt snowmelt = new Snowmelt();
        List<CarveProposal> headwater = snowmelt.carveHeadwater(paths, 1, new ChunkPos(0, 0), 16);
        assertEquals(79, bedAt(headwater, 2, 5));
        assertEquals(79, bedAt(headwater, 9, 8));
        assertEquals(3, headwater.stream().filter(p -> p.bank() == null && p.x() == 9).count(),
            "the source stem stays narrow before the flare");
        assertEquals(77, bedAt(headwater, 15, 8));

        ChunkPos crossingChunk = new ChunkPos(1, 0);
        List<CarveProposal> sourceExit = snowmelt.carveHeadwater(paths, 1, crossingChunk, 16);
        List<CarveProposal> courseEntry = CourseCarver.carve(List.of(t -> new Vec3(16 + 16 * t, 80, 8.5)), 1, 1.5,
            crossingChunk, 16);
        assertEquals(5, sourceExit.stream().filter(p -> p.bank() == null && p.x() == 16).count());
        assertEquals(5, courseEntry.stream().filter(p -> p.bank() == null && p.x() == 16).count());
        assertEquals(bedAt(sourceExit, 16, 8), bedAt(courseEntry, 16, 8));
    }

    private long bedAt(List<CarveProposal> proposals, int x, int z) {
        return proposals.stream().filter(p -> p.bank() == null && p.face() == null && p.x() == x && p.z() == z)
            .mapToLong(p -> Math.round(p.bedY())).min().orElseThrow();
    }

    @Test
    void craterBowlScalesWithTheCellAndMeetsTheOverflowAtItsDownstreamEdge() {
        for (int size : List.of(32, 96)) {
            double length = 7.0 * size / 12;
            double width = 5.0 * size / 6;
            double lipX = 0.6875 * size;
            double midX = lipX - length / 2;
            double midZ = size / 2.0;
            List<RiverSpline> paths = List.of(t -> new Vec3(lipX - (1 - t) * size / 16, 80, midZ),
                t -> new Vec3(lipX + (size - lipX) * t, 80, midZ));
            int x = (int) Math.floor(midX);
            int z = (int) midZ;
            assertEquals(80 - size / 6, bedAt(paths, x, z, size));
            assertEquals(79, bedAt(paths, x, (int) Math.ceil(midZ + width / 2 - 0.5) - 1, size));
            assertEquals(80, bedAt(paths, x, (int) Math.ceil(midZ + width / 2 - 0.5), size));
            assertEquals(80, bedAt(paths, (int) Math.ceil(lipX - length - 0.5) - 1, z, size));
            for (; x < size; x++) {
                assertTrue(bedAt(paths, x, z, size) < 80, "Uncut sill at " + x);
            }
        }
    }

    @Test
    void craterBanksReachDryTerrainOutsideTheRimAndTheSourceCell() {
        int size = 32;
        List<RiverSpline> paths = List.of(t -> new Vec3(20 + 2 * t, 80, 16), t -> new Vec3(22 + 10 * t, 80, 16));
        List<CarveProposal> outside = new Crater().carveHeadwater(paths, 0, new ChunkPos(0, 2), size);
        CarveProposal bank = outside.stream().filter(p -> p.x() == 12 && p.z() == 32).findFirst().orElseThrow();
        assertEquals(16, bank.bank().reach());
        assertTrue(bank.bank().targetY(100) < 100);
        assertTrue(new Crater().carveHeadwater(paths, 0, new ChunkPos(0, 3), size).isEmpty());
    }

    private long bedAt(List<RiverSpline> paths, int x, int z, int size) {
        return new Crater().carveHeadwater(paths, 0, new ChunkPos(x >> 4, z >> 4), size).stream()
            .filter(p -> p.bank() == null && p.x() == x && p.z() == z).mapToLong(p -> Math.round(p.bedY())).min().orElse(80);
    }
}
