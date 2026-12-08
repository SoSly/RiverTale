package org.sosly.rivertale.cell.feature;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.feature.ChannelSection.Profile;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.terrain.BankProfile;
import org.sosly.rivertale.terrain.CarveProposal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlungePoolTest {
    private static final int WATER_Y = 80;
    private static final double FLOW = 1;
    private static final int CELL_BLOCKS = 16;
    private static final ChunkPos NEAR_BANK = new ChunkPos(1, 0);
    private static final ChunkPos FAR_BANK = new ChunkPos(1, 1);
    private static final List<RiverSpline> REACHES = List.of(
        t -> new Vec3(0.5 + t, 100, 15.5),
        t -> new Vec3(1.5 + 9 * t, 100, 15.5),
        t -> new Vec3(10.5 + 2 * t, 100 - 20 * t, 15.5),
        t -> new Vec3(12.5 + 17 * t, WATER_Y, 15.5));

    @Test
    void deepensAndWidensAcrossCellEdgesWithoutChangingTheWaterlineOrOutlet() {
        PlungePool pool = plan(ignored -> WATER_Y + 1, ignored -> false);
        assertNotNull(pool);
        CarveProposal normal = bedAt(carve(NEAR_BANK, null), 16, 15);
        CarveProposal deepened = bedAt(carve(NEAR_BANK, pool), 16, 15);
        assertEquals(2, normal.bedY() - deepened.bedY(), 0.02);
        assertEquals(normal.water(), deepened.water());

        assertNull(bedAt(carve(NEAR_BANK, null), 16, 12));
        assertNull(bedAt(carve(FAR_BANK, null), 16, 18));
        assertEquals(WATER_Y, bedAt(carve(NEAR_BANK, pool), 16, 12).water().topY());
        assertEquals(WATER_Y, bedAt(carve(FAR_BANK, pool), 16, 18).water().topY());
        assertEquals(bedAt(carve(NEAR_BANK, null), 24, 15), bedAt(carve(NEAR_BANK, pool), 24, 15));

        ChunkPos face = new ChunkPos(0, 0);
        assertEquals(carve(face, null).stream().filter(cut -> cut.face() != null).toList(),
            carve(face, pool).stream().filter(cut -> cut.face() != null).toList());
    }

    @Test
    void blendsDepthAlongTheRiverAndCutsTheHillsideWithAFadingBank() {
        PlungePool pool = plan(point -> WATER_Y + Math.min(4, 1 + Math.abs(point.getZ() - 15)), ignored -> false);
        assertNotNull(pool);
        List<CarveProposal> poolCuts = carve(NEAR_BANK, pool);
        List<CarveProposal> normalCuts = carve(NEAR_BANK, null);
        assertTrue(bedAt(poolCuts, 16, 15).bedY() < bedAt(poolCuts, 19, 15).bedY());
        assertTrue(bedAt(poolCuts, 19, 15).bedY() < bedAt(normalCuts, 19, 15).bedY());
        assertEquals(bedAt(normalCuts, 22, 15), bedAt(poolCuts, 22, 15));

        List<CarveProposal> hillside = carve(FAR_BANK, pool);
        BankProfile inner = limitedBankAt(hillside, 16, 19);
        BankProfile outer = limitedBankAt(hillside, 16, 22);
        int ground = WATER_Y + 10;
        assertTrue(inner.targetY(ground) >= ground - 4);
        assertTrue(inner.targetY(ground) < outer.targetY(ground));
        assertTrue(outer.targetY(ground) < ground);
        assertTrue(hillside.stream().noneMatch(cut -> cut.x() == 16 && cut.z() == 29 && cut.bank() != null
            && Double.isFinite(cut.bank().maxCut())));
    }

    @Test
    void rejectsATallLandingSideAndALowSaddleOutsideTheChannel() {
        assertNull(plan(point -> point.getZ() == 18 ? WATER_Y + 5 : WATER_Y + 1, ignored -> false));
        assertNull(plan(point -> point.getZ() == 19 && point.getX() == 16 ? WATER_Y - 1 : WATER_Y + 1, ignored -> false));
        assertNotNull(plan(point -> point.getZ() == 15 && point.getX() >= 17 ? WATER_Y - 1 : WATER_Y + 1, ignored -> false));
    }

    @Test
    void usesTheLakeWhenItsWaterCoversTheActualFoot() {
        assertNull(plan(ignored -> WATER_Y + 1, point -> point.equals(new BlockPos(12, WATER_Y, 15))));
        assertNotNull(plan(ignored -> WATER_Y + 1, point -> point.equals(new BlockPos(12, WATER_Y, 1))));
    }

    private static PlungePool plan(ToIntFunction<BlockPos> ground, Predicate<BlockPos> lake) {
        return PlungePool.plan(REACHES, FLOW, FLOW, CELL_BLOCKS, ground, lake, () -> { });
    }

    private static List<CarveProposal> carve(ChunkPos chunk, PlungePool pool) {
        return CourseCarver.carve(REACHES, FLOW, FLOW, chunk, CELL_BLOCKS, Profile.COURSE, pool);
    }

    private static CarveProposal bedAt(List<CarveProposal> cuts, int x, int z) {
        return cuts.stream().filter(cut -> cut.x() == x && cut.z() == z && cut.face() == null && cut.water() != null)
            .findFirst().orElse(null);
    }

    private static BankProfile limitedBankAt(List<CarveProposal> cuts, int x, int z) {
        return cuts.stream().filter(cut -> cut.x() == x && cut.z() == z && cut.bank() != null)
            .map(CarveProposal::bank).filter(bank -> Double.isFinite(bank.maxCut())).findFirst().orElseThrow();
    }
}
