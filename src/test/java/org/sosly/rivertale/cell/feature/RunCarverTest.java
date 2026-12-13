package org.sosly.rivertale.cell.feature;

import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.CarveProposal;
import org.sosly.rivertale.terrain.ChannelSection;
import org.sosly.rivertale.terrain.CourseCarver;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RunCarverTest {
    @Test
    void largerFlowsMakeADeeperAndWiderCutWithAParabolicBed() {
        ChunkPos chunk = new ChunkPos(0, 0);
        RiverSpline straight = t -> new Vec3(16 * t, 80, 8.5);
        List<CarveProposal> low = CourseCarver.carve(List.of(straight), 1.5, 1.5, chunk, 16);
        List<CarveProposal> high = CourseCarver.carve(List.of(straight), 60, 60, chunk, 16);

        assertEquals(5, low.stream().filter(p -> p.bank() == null && p.x() == 8).count());
        assertEquals(77, at(low, 8, 8).bedY(), 1e-9);
        assertTrue(high.stream().filter(p -> p.bank() == null).count() > low.stream().filter(p -> p.bank() == null).count());
        double deep = 4;
        double factor = 1 - Math.pow(4 / (1 + 15 * 60.0 / 84), 2);
        assertEquals(80 - deep, at(high, 8, 8).bedY(), 1e-9);
        assertEquals(80 - deep * factor, at(high, 8, 12).bedY(), 1e-9);
        assertEquals(at(high, 8, 4).bedY(), at(high, 8, 12).bedY(), 1e-9);
    }

    @Test
    void flowEighteenUsesTheExistingWidthWithTheMinimumDepth() {
        RiverSpline straight = t -> new Vec3(16 * t, 80, 7.5);
        List<CarveProposal> proposals = CourseCarver.carve(List.of(straight), 18, 18, new ChunkPos(0, 0), 16);
        int[] depths = new int[16];
        for (CarveProposal proposal : proposals) {
            if (proposal.bank() == null && proposal.x() == 8) {
                depths[proposal.z()] = 80 - (int) Math.round(proposal.bedY());
            }
        }
        assertArrayEquals(new int[]{0, 1, 2, 2, 3, 3, 3, 3, 3, 3, 3, 2, 2, 1, 0, 0}, depths);
    }

    @Test
    void banksExtendPastTheOldChannelSearchBounds() {
        RiverSpline straight = t -> new Vec3(16 * t, 80, 8.5);
        List<CarveProposal> side = CourseCarver.carve(List.of(straight), 24, 24, new ChunkPos(0, 1), 16);
        CarveProposal bank = at(side, 8, 25);
        assertEquals(17, bank.bank().reach());
        assertEquals(80, bank.bank().referenceY());
        assertTrue(bank.bank().targetY(100) < 100);
        assertTrue(CourseCarver.carve(List.of(straight), 24, 24, new ChunkPos(0, 3), 16).isEmpty());
    }

    @Test
    void aFullTrunkCanShapeBanksBeyondTheLegacySearchReach() {
        RiverSpline straight = t -> new Vec3(16 * t, 80, 8.5);
        ChunkPos outerBank = new ChunkPos(0, 3);
        List<CarveProposal> cuts = CourseCarver.carve(List.of(straight), 64, 64, outerBank, 16, ChannelSection.Profile.OPEN_COURSE);
        assertTrue(at(cuts, 8, 60).bank().targetY(100) < 100);
        assertTrue(cuts.stream().noneMatch(cut -> cut.z() > 60));
        assertTrue(CourseCarver.carve(List.of(straight), 64, 64, outerBank, 16).isEmpty());
    }

    @Test
    void connectedRunsUseTheSameFlowAndElevationAtTheirSharedCrossing() {
        Cell upstream = cell(-1, 0);
        Cell middle = cell(0, 0);
        Cell downstream = cell(1, 0);
        Cell outlet = cell(2, 0);
        Watershed watershed = mock(Watershed.class);
        link(watershed, upstream, middle, downstream, 1);
        link(watershed, middle, downstream, outlet, 24);
        when(watershed.flow(downstream.pos())).thenReturn(OptionalDouble.of(48));
        int size = CommonConfig.get().cellBlocks();
        ChunkPos chunkAtJoin = new ChunkPos(size / 16, size / 32);

        List<CarveProposal> ending = Feature.RUN.handler.carve(middle, watershed, chunkAtJoin, 42, 63);
        List<CarveProposal> starting = Feature.RUN.handler.carve(downstream, watershed, chunkAtJoin, 42, 63);
        CarveProposal outgoing = at(ending, size, size / 2);
        ChunkPos beforeJoin = new ChunkPos(chunkAtJoin.x - 1, chunkAtJoin.z);
        List<CarveProposal> entering = Feature.RUN.handler.carve(downstream, watershed, beforeJoin, 42, 63);
        CarveProposal incoming = at(entering, size - 1, size / 2);
        CarveProposal inside = at(starting, size, size / 2);
        assertTrue(outgoing.bedY() < 76);
        assertEquals(outgoing.bedY(), incoming.bedY(), 1e-9);
        assertEquals(outgoing.bedY(), inside.bedY(), 0.1);
        assertEquals(79, outgoing.water().topY());
        assertEquals(79, incoming.water().topY());
        assertEquals(79, inside.water().topY());
    }

    @Test
    void keepsTheWaterlineAtOceanHeightWithoutClampingTheBed() {
        Cell from = cell(0, 0).withCellY(63);
        Cell to = cell(1, 0).withCellY(62);
        Watershed watershed = mock(Watershed.class);
        when(watershed.downstream(from.pos())).thenReturn(to.pos());
        when(watershed.elevatedCell(to.pos())).thenReturn(to);
        when(watershed.flow(from.pos())).thenReturn(OptionalDouble.of(1));
        int x = from.pos().getMaxBlockX() - 1;
        int z = from.pos().getMiddleBlockZ();

        ChunkPos chunk = new ChunkPos(x >> 4, z >> 4);
        List<CarveProposal> cuts = Feature.RUN.handler.carve(from, watershed, chunk, 42, 63);
        List<CarveProposal> higherSea = Feature.RUN.handler.carve(from, watershed, chunk, 42, 71);

        assertEquals(59, Math.round(at(cuts, x, z).bedY()));
        assertEquals(67, Math.round(at(higherSea, x, z).bedY()));
    }

    @Test
    void bedsAndBanksBothFollowThePreparedWaterline() {
        Cell from = cell(0, 0);
        Watershed watershed = mock(Watershed.class);
        when(watershed.flow(from.pos())).thenReturn(OptionalDouble.of(1));
        when(watershed.waterlineSplines(from.pos())).thenReturn(List.of(t -> new Vec3(16 * t, 70, 8.5)));

        List<CarveProposal> cuts = Feature.RUN.handler.carve(from, watershed, new ChunkPos(0, 0), 42, 63);

        assertEquals(67, Math.round(at(cuts, 8, 8).bedY()));
        assertEquals(70, at(cuts, 8, 12).bank().referenceY());
    }

    private void link(Watershed watershed, Cell from, Cell to, Cell next, double flow) {
        when(watershed.upstream(to.pos())).thenReturn(Set.of(from.pos()));
        when(watershed.downstream(to.pos())).thenReturn(next.pos());
        when(watershed.elevatedCell(from.pos())).thenReturn(from);
        when(watershed.elevatedCell(next.pos())).thenReturn(next);
        when(watershed.flow(from.pos())).thenReturn(OptionalDouble.of(flow));
    }

    private CarveProposal at(List<CarveProposal> proposals, int x, int z) {
        return proposals.stream().filter(p -> p.x() == x && p.z() == z).findFirst().orElseThrow();
    }

    private Cell cell(int x, int z) {
        return new Cell(new CellPos(x, z), Set.of()).withCellY(80);
    }
}
