package org.sosly.rivertale.river;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.core.CellPos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubterraneanPlannerTest {
    private static final CellPos A = new CellPos(0, 0);
    private static final CellPos B = new CellPos(1, 0);
    private static final CellPos C = new CellPos(2, 0);
    private static final CellPos D = new CellPos(3, 0);
    private static final Watershed CHAIN = Watershed.fromLinks(D, Map.of(A, B, B, C, C, D));

    @Test
    void entersAt32KeepsTheOriginalExitAndSpreadsTheDropOverTheWholeTunnel() {
        Map<CellPos, List<RiverSpline>> waterlines = Map.of(
            A, List.of(line(0, 16, 100, 100)),
            B, List.of(line(16, 28, 100, 100), line(28, 32, 100, 88)),
            C, List.of(line(32, 48, 88, 88)),
            D, List.of(line(48, 64, 88, 88)));
        SubterraneanPlanner.Result plan = plan(CHAIN, waterlines, pos -> {
            int x = pos.getX();
            if (x < 4) {
                return 131;
            }
            if (x < 16) {
                return 132;
            }
            if (x < 24) {
                return 110;
            }
            if (x == 38) {
                return 98;
            }
            return x < 44 ? 140 : 97;
        });
        assertEquals(Map.of(A, Set.of(CellTag.SWALLET, CellTag.SUBTERRANEAN), B, Set.of(CellTag.SUBTERRANEAN),
            C, Set.of(CellTag.SUBTERRANEAN, CellTag.RESURGENCE)), plan.tags());

        RiverSpline swallet = reach(plan, A);
        RiverSpline tunnel = reach(plan, B);
        RiverSpline resurgence = reach(plan, C);
        assertEquals(0, swallet.tunnelClearanceAt(3.5 / 16));
        assertTrue(swallet.tunnelClearanceAt(4.0 / 16) >= 3);
        assertEquals(100, swallet.pointAt(4.0 / 16).y, 1e-9);
        assertEquals(94, tunnel.pointAt(8.0 / 12).y, 1e-9);
        assertEquals(swallet.pointAt(1), tunnel.pointAt(0));
        assertEquals(0, swallet.mouthProgressAt(4.0 / 16));
        assertEquals(swallet.mouthProgressAt(1), tunnel.mouthProgressAt(0));
        assertTrue(tunnel.mouthProgressAt(0) > 0 && tunnel.mouthProgressAt(0) < 1);
        assertEquals(1, tunnel.mouthProgressAt(0.5));
        assertTrue(resurgence.mouthProgressAt(11.5 / 16) < resurgence.mouthProgressAt(10.0 / 16));
        assertEquals(89, Mth.floor(resurgence.pointAt(6.0 / 16).y));
        assertTrue(resurgence.tunnelClearanceAt(6.0 / 16) >= 3);
        assertTrue(resurgence.tunnelClearanceAt(11.5 / 16) >= 3);
        assertEquals(0, resurgence.tunnelClearanceAt(12.0 / 16));
        assertEquals(88, resurgence.pointAt(12.0 / 16).y, 1e-9);
        assertSame(reach(waterlines, D), reach(plan, D));
        assertDownhill(plan.waterlines().get(A), plan.waterlines().get(B), plan.waterlines().get(C), plan.waterlines().get(D));
    }

    @Test
    void reopensEarlyWhenTheGradedCeilingReachesPreviouslySampledGround() {
        Map<CellPos, List<RiverSpline>> waterlines = Map.of(
            A, List.of(line(0, 8, 100, 100), line(8, 16, 100, 88)), B, List.of(line(16, 32, 88, 88)),
            C, List.of(line(32, 48, 88, 88)), D, List.of(line(48, 64, 88, 88)));
        Set<BlockPos> sampled = new HashSet<>();
        SubterraneanPlanner.Result plan = plan(CHAIN, waterlines, pos -> {
            assertTrue(sampled.add(pos), "resampled ground at " + pos);
            int x = pos.getX();
            if (x == 20) {
                return 98;
            }
            return x < 4 ? 120 : x < 56 ? 140 : 97;
        });
        assertEquals(Map.of(A, Set.of(CellTag.SWALLET, CellTag.SUBTERRANEAN), B, Set.of(CellTag.SUBTERRANEAN, CellTag.RESURGENCE)),
            plan.tags());
        assertTrue(reach(plan, B).tunnelClearanceAt(3.5 / 16) >= 3);
        assertEquals(0, reach(plan, B).tunnelClearanceAt(4.0 / 16));
        assertEquals(0, reach(plan, C).tunnelClearanceAt(0.5));
        assertDownhill(plan.waterlines().get(A), plan.waterlines().get(B), plan.waterlines().get(C), plan.waterlines().get(D));
    }

    @Test
    void openTributaryDoesNotEndTheTunnelAtAConfluence() {
        CellPos tributary = new CellPos(1, -1);
        Watershed watershed = Watershed.fromLinks(D, Map.of(A, B, tributary, B, B, C, C, D));
        Map<CellPos, List<RiverSpline>> waterlines = Map.of(
            A, List.of(line(0, 8, 100, 100)), tributary, List.of(t -> new Vec3(16, 100 - 3 * t, -16 + 8 * t)),
            B, List.of(line(8, 16, 100, 94), t -> new Vec3(16, 97 - 3 * t, -8 + 8 * t), line(16, 24, 94, 94)),
            C, List.of(line(24, 32, 94, 90)), D, List.of(line(32, 48, 90, 88)));
        SubterraneanPlanner.Result plan = plan(watershed, waterlines, pos -> {
            if (pos.getZ() < 0 || pos.getX() < 4) {
                return 110;
            }
            if (pos.getX() < 8) {
                return 135;
            }
            return pos.getX() < 36 ? 121 : 93;
        });
        List<RiverSpline> junction = plan.waterlines().get(B);
        assertEquals(0, junction.get(1).tunnelClearanceAt(0.5));
        assertTrue(junction.get(2).tunnelClearanceAt(0.5) >= 3);
        assertEquals(junction.get(0).pointAt(1), junction.get(1).pointAt(1));
        assertEquals(junction.get(1).pointAt(1), junction.get(2).pointAt(0));
        assertDownhill(List.of(reach(plan, A), junction.get(0), junction.get(2), reach(plan, C), reach(plan, D)));
        assertDownhill(List.of(reach(plan, tributary), junction.get(1), junction.get(2), reach(plan, C), reach(plan, D)));
    }

    @Test
    void headroomNoiseIsDeterministicAndSurvivesWaterSurfaceTapering() {
        Map<CellPos, List<RiverSpline>> waterlines = Map.of(A, List.of(line(0, 64, 100, 92)));
        Watershed watershed = Watershed.fromLinks(A, Map.of());
        SubterraneanPlanner.Result plan = plan(watershed, waterlines, pos -> pos.getX() < 62 ? 140 : 98);
        RiverSpline original = reach(plan, A);
        RiverSpline repeated = reach(plan(watershed, waterlines, pos -> pos.getX() < 62 ? 140 : 98), A);
        RiverSpline tapered = reach(SurfaceTaperPlanner.plan(watershed, plan.waterlines(), () -> { }), A);
        int min = 8;
        int max = 3;
        for (int i = 0; i < 60; i++) {
            double t = i / 64.0;
            int clearance = original.tunnelClearanceAt(t);
            assertTrue(clearance >= 3 && clearance <= 8);
            assertEquals(clearance, repeated.tunnelClearanceAt(t));
            assertEquals(clearance, tapered.tunnelClearanceAt(t));
            assertEquals(original.mouthProgressAt(t), tapered.mouthProgressAt(t));
            min = Math.min(min, clearance);
            max = Math.max(max, clearance);
        }
        assertTrue(max > min);
    }

    private static RiverSpline reach(SubterraneanPlanner.Result plan, CellPos pos) {
        return reach(plan.waterlines(), pos);
    }

    private static RiverSpline reach(Map<CellPos, List<RiverSpline>> paths, CellPos pos) {
        return paths.get(pos).get(0);
    }

    @SafeVarargs
    private static void assertDownhill(List<RiverSpline>... groups) {
        double y = Double.POSITIVE_INFINITY;
        for (List<RiverSpline> group : groups) {
            for (RiverSpline path : group) {
                for (int i = 0; i <= 64; i++) {
                    double next = path.pointAt(i / 64.0).y;
                    assertTrue(next <= y + 1e-9, "water rose from " + y + " to " + next);
                    y = next;
                }
            }
        }
    }

    private static SubterraneanPlanner.Result plan(Watershed watershed, Map<CellPos, List<RiverSpline>> paths,
                                                    ToIntFunction<BlockPos> ground) {
        return SubterraneanPlanner.plan(watershed, paths, ground, Set.of(), 42, ignored -> true, () -> { });
    }

    private static RiverSpline line(double start, double end, double y, double exitY) {
        return t -> new Vec3(Mth.lerp(t, start, end), Mth.lerp(t, y, exitY), 0);
    }
}
