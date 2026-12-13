package org.sosly.rivertale.cell.feature;

import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.BankProfile;
import org.sosly.rivertale.terrain.CarveProposal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PlungePoolTest {
    private static final int WATER_Y = 80;
    private static final double FLOW = 1;
    private static final long SEED = 42;
    private static final Cell FALLS = new Cell(new CellPos(0, 0), Set.of()).withCellY(100).withFeature(Feature.WATERFALL);
    private static final ChunkPos NEAR_BANK = new ChunkPos(1, 0);
    private static final ChunkPos FAR_BANK = new ChunkPos(1, 1);
    private static final List<RiverSpline> REACHES = List.of(
        t -> new Vec3(0.5 + t, 100, 15.5),
        t -> new Vec3(1.5 + 9 * t, 100, 15.5),
        t -> new Vec3(10.5 + 2 * t, 100 - 20 * t, 15.5),
        t -> new Vec3(12.5 + 17 * t, WATER_Y, 15.5));

    @Test
    void roundsTheShouldersAndMeandersTheBanksWithoutChangingThePeakSize() {
        OptionalDouble pool = plan(ignored -> WATER_Y + 1, ignored -> false);
        assertTrue(pool.isPresent());
        List<Integer> peak = wetRow(pool, 21);
        List<Integer> shoulder = wetRow(pool, 16);
        assertTrue(peak.size() >= 15 && peak.size() <= 17);
        assertTrue(shoulder.size() >= 13 && shoulder.size() < peak.size());
        assertNotEquals(15 - peak.get(0), peak.get(peak.size() - 1) - 15);
        assertNotEquals(peak.get(0) + peak.get(peak.size() - 1), shoulder.get(0) + shoulder.get(shoulder.size() - 1));
        assertEquals(wetRow(OptionalDouble.empty(), 12), wetRow(pool, 12));
        int neckWidth = wetRow(pool, 25).size();
        assertTrue(neckWidth < peak.size() && neckWidth > wetRow(pool, 27).size());
        assertTrue(wetRow(pool, 27).size() > wetRow(pool, 29).size());
        assertEquals(wetRow(OptionalDouble.empty(), 29), wetRow(pool, 29));
    }

    @Test
    void deepensAndWidensAcrossCellEdgesWithoutChangingTheWaterlineOrOutlet() {
        OptionalDouble pool = plan(ignored -> WATER_Y + 1, ignored -> false);
        assertTrue(pool.isPresent());
        OptionalDouble noPool = OptionalDouble.empty();
        CarveProposal normal = bedAt(carve(NEAR_BANK, noPool), 20, 15);
        CarveProposal deepened = bedAt(carve(NEAR_BANK, pool), 20, 15);
        assertEquals(3, normal.bedY() - deepened.bedY(), 0.02);
        assertEquals(normal.water().topY(), deepened.water().topY());
        assertEquals(normal.water().current(), deepened.water().current());
        assertTrue(surfaceSpeed(deepened) < surfaceSpeed(normal));

        assertNull(bedAt(carve(NEAR_BANK, noPool), 21, 9));
        assertNull(bedAt(carve(FAR_BANK, noPool), 21, 21));
        assertEquals(WATER_Y, bedAt(carve(NEAR_BANK, pool), 21, 9).water().topY());
        assertEquals(WATER_Y, bedAt(carve(FAR_BANK, pool), 21, 21).water().topY());
        assertNull(bedAt(carve(FAR_BANK, pool), 21, 25));
        assertEquals(bedAt(carve(NEAR_BANK, noPool), 30, 15), bedAt(carve(NEAR_BANK, pool), 30, 15));

        ChunkPos face = new ChunkPos(0, 0);
        assertEquals(carve(face, noPool).stream().filter(cut -> cut.face() != null).toList(),
            carve(face, pool).stream().filter(cut -> cut.face() != null).toList());
    }

    @Test
    void blendsDepthAlongTheRiverAndCutsTheHillsideWithAFadingBank() {
        OptionalDouble pool = plan(point -> WATER_Y + 1 + 5 * Math.abs(point.getZ() - 15), ignored -> false);
        assertTrue(pool.isPresent());
        List<CarveProposal> poolCuts = carve(NEAR_BANK, pool);
        List<CarveProposal> normalCuts = carve(NEAR_BANK, OptionalDouble.empty());
        assertTrue(bedAt(poolCuts, 21, 15).bedY() < bedAt(poolCuts, 26, 15).bedY());
        assertTrue(bedAt(poolCuts, 26, 15).bedY() < bedAt(normalCuts, 26, 15).bedY());
        assertEquals(bedAt(normalCuts, 30, 15), bedAt(poolCuts, 30, 15));

        List<CarveProposal> hillside = carve(FAR_BANK, pool);
        BankProfile inner = bankAt(hillside, 21, 25);
        BankProfile outer = bankAt(hillside, 21, 31);
        int ground = WATER_Y + 24;
        assertTrue(inner.targetY(ground) >= WATER_Y);
        assertTrue(inner.targetY(ground) < ground - 4);
        assertTrue(inner.targetY(ground) < outer.targetY(ground));
        assertTrue(outer.targetY(ground) < ground);
        assertTrue(carve(new ChunkPos(1, 2), pool).stream()
            .noneMatch(cut -> cut.x() == 21 && cut.z() == 47 && cut.bank() != null));
    }

    @Test
    void variationChangesTheFallWithoutReshapingItsPlungePool() {
        OptionalDouble pool = plan(ignored -> WATER_Y + 1, ignored -> false);
        assertTrue(pool.isPresent());
        for (ChunkPos chunk : List.of(NEAR_BANK, FAR_BANK)) {
            List<CarveProposal> original = carve(REACHES, chunk, pool, OptionalDouble.empty());
            List<CarveProposal> varied = carve(REACHES, chunk, pool, OptionalDouble.of(0.7));
            assertEquals(original.stream().filter(cut -> cut.x() <= 27).toList(),
                varied.stream().filter(cut -> cut.x() <= 27).toList());
        }
        ChunkPos face = new ChunkPos(0, 0);
        assertNotEquals(carve(REACHES, face, pool, OptionalDouble.empty()).stream().filter(cut -> cut.face() != null).toList(),
            carve(REACHES, face, pool, OptionalDouble.of(0.7)).stream().filter(cut -> cut.face() != null).toList());
    }

    @Test
    void rejectsALowSaddleOutsideTheChannel() {
        OptionalDouble pool = plan(ignored -> WATER_Y + 1, ignored -> false);
        assertTrue(pool.isPresent());
        int rim = carve(FAR_BANK, pool).stream().filter(cut -> cut.x() == 21 && cut.water() != null)
            .mapToInt(CarveProposal::z).max().orElseThrow() + 1;
        assertTrue(plan(point -> point.getZ() == rim && point.getX() == 21 ? WATER_Y - 1 : WATER_Y + 1, ignored -> false).isEmpty());
        assertTrue(plan(point -> point.getZ() == 15 && point.getX() >= 17 ? WATER_Y - 1 : WATER_Y + 1, ignored -> false).isPresent());
    }

    @Test
    void usesTheLakeWhenItsWaterCoversTheActualFoot() {
        assertTrue(plan(ignored -> WATER_Y + 1, point -> point.equals(new BlockPos(12, WATER_Y, 15))).isEmpty());
        assertTrue(plan(ignored -> WATER_Y + 1, point -> point.equals(new BlockPos(12, WATER_Y, 1))).isPresent());
    }

    @Test
    void neckFollowsAGentleDropAtTheExistingWaterlineButStopsAtASteepDrop() {
        List<RiverSpline> gentle = withLandingDrop(0.25);
        List<RiverSpline> steep = withLandingDrop(2);
        OptionalDouble gentleEnd = plan(gentle, ignored -> WATER_Y + 1, ignored -> false);
        OptionalDouble steepEnd = plan(steep, ignored -> WATER_Y + 1, ignored -> false);
        assertEquals(16.5, 17 * gentleEnd.orElseThrow(), 0.5);
        assertEquals(11, 17 * steepEnd.orElseThrow(), 0.5);

        CarveProposal normal = bedAt(carve(gentle, NEAR_BANK, OptionalDouble.empty()), 25, 15);
        CarveProposal blended = bedAt(carve(gentle, NEAR_BANK, gentleEnd), 25, 15);
        assertEquals(WATER_Y - 1, blended.water().topY());
        assertEquals(normal.water().current(), blended.water().current());
        assertEquals(normal.water().topY(), blended.water().topY());
        assertTrue(blended.bedY() < normal.bedY());
    }

    @Test
    void swalletLandingGetsACoveredPoolThatBlendsOutBeforeTheResurgence() {
        List<RiverSpline> covered = List.of(REACHES.get(0), REACHES.get(1), REACHES.get(2), new RiverSpline() {
            @Override
            public Vec3 pointAt(double t) {
                return REACHES.get(3).pointAt(t);
            }

            @Override
            public int tunnelClearanceAt(double t) {
                return t < 0.75 ? 6 : 0;
            }
        });
        ToIntFunction<BlockPos> cliff = ignored -> WATER_Y + 20;
        assertTrue(plan(covered, cliff, ignored -> false).isEmpty());
        OptionalDouble pool = Waterfall.planPoolEnd(covered, FLOW, FLOW, CommonConfig.get().cellBlocks(), SEED,
            cliff, ignored -> false, true, () -> { });
        assertTrue(pool.orElseThrow() < 0.75);
        List<CarveProposal> cuts = carve(covered, NEAR_BANK, pool);
        List<CarveProposal> original = carve(covered, NEAR_BANK, OptionalDouble.empty());
        CarveProposal deep = bedAt(cuts, 18, 15);
        assertTrue(deep.bedY() < bedAt(original, 18, 15).bedY());
        assertEquals(WATER_Y, deep.water().topY());
        assertTrue(deep.roofY() < Integer.MAX_VALUE);
        assertEquals(bedAt(original, 27, 15), bedAt(cuts, 27, 15));
        assertTrue(Waterfall.planPoolEnd(covered, FLOW, FLOW, CommonConfig.get().cellBlocks(), SEED,
            point -> point.getZ() < 11 ? WATER_Y : WATER_Y + 20, ignored -> false, true, () -> { }).isEmpty());
    }

    private static double surfaceSpeed(CarveProposal proposal) {
        int top = proposal.water().topY();
        int first = (int) Math.round(proposal.bedY()) + 1;
        return proposal.water().speed().at(top, first, top);
    }

    private static List<RiverSpline> withLandingDrop(double grade) {
        return List.of(REACHES.get(0), REACHES.get(1), REACHES.get(2),
            t -> new Vec3(12.5 + 17 * t, WATER_Y - grade * Math.max(0, 17 * t - 11), 15.5));
    }

    private static OptionalDouble plan(ToIntFunction<BlockPos> ground, Predicate<BlockPos> lake) {
        return plan(REACHES, ground, lake);
    }

    private static OptionalDouble plan(List<RiverSpline> reaches, ToIntFunction<BlockPos> ground, Predicate<BlockPos> lake) {
        return Waterfall.planPoolEnd(reaches, FLOW, FLOW, CommonConfig.get().cellBlocks(), SEED, ground, lake, false, () -> { });
    }

    private static List<CarveProposal> carve(ChunkPos chunk, OptionalDouble pool) {
        return carve(REACHES, chunk, pool);
    }

    private static List<CarveProposal> carve(List<RiverSpline> reaches, ChunkPos chunk, OptionalDouble pool) {
        return carve(reaches, chunk, pool, OptionalDouble.empty());
    }

    private static List<CarveProposal> carve(List<RiverSpline> reaches, ChunkPos chunk, OptionalDouble pool, OptionalDouble grade) {
        Watershed watershed = mock(Watershed.class);
        when(watershed.flow(FALLS.pos())).thenReturn(OptionalDouble.of(FLOW));
        when(watershed.waterlineSplines(FALLS.pos())).thenReturn(reaches);
        when(watershed.plungePoolEnd(FALLS.pos())).thenReturn(pool);
        when(watershed.channelGrade(FALLS.pos())).thenReturn(grade);
        return Feature.WATERFALL.handler.carve(FALLS, watershed, chunk, SEED, 63);
    }

    private static List<Integer> wetRow(OptionalDouble pool, int x) {
        ChunkPos north = new ChunkPos(x >> 4, 0);
        ChunkPos south = new ChunkPos(x >> 4, 1);
        return Stream.concat(carve(north, pool).stream(), carve(south, pool).stream())
            .filter(cut -> cut.x() == x && cut.face() == null && cut.water() != null)
            .map(CarveProposal::z).sorted().toList();
    }

    private static CarveProposal bedAt(List<CarveProposal> cuts, int x, int z) {
        return cuts.stream().filter(cut -> cut.x() == x && cut.z() == z && cut.face() == null && cut.water() != null)
            .findFirst().orElse(null);
    }

    private static BankProfile bankAt(List<CarveProposal> cuts, int x, int z) {
        return cuts.stream().filter(cut -> cut.x() == x && cut.z() == z && cut.bank() != null)
            .map(CarveProposal::bank).findFirst().orElseThrow();
    }
}
