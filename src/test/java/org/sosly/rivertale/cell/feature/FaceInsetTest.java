package org.sosly.rivertale.cell.feature;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.feature.ChannelSection.Profile;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.terrain.CarveProposal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class FaceInsetTest {
    private final RiverSpline descent = t -> new Vec3(16.5 + 4 * t, 114 - 20 * t, 8.5);
    private final ToIntFunction<BlockPos> hillside = pos -> pos.getX() < 16 || pos.getZ() >= 8 ? 120 : 90;

    @Test
    void oneExposedEdgeMovesTheWholeFaceBackAcrossTheChunkSeamNotTowardTheSupportedSide() {
        RiverSpline fitted = fit(descent, hillside);
        FaceInset.Fitted face = assertInstanceOf(FaceInset.Fitted.class, fitted);
        List<Vec3> preview = face.previewPoints();
        Vec3 middle = preview.get(preview.size() / 2);
        assertTrue(middle.x < descent.pointAt(0.5).x - 3);
        assertEquals(descent.pointAt(0.5).y, middle.y);
        assertEquals(8.5, middle.z);
        assertEquals(fitted.pointAt(0), preview.get(0));
        assertEquals(fitted.pointAt(1), preview.get(preview.size() - 1));

        List<CarveProposal> original = cuts(descent, 1);
        List<CarveProposal> east = cuts(fitted, 1);
        List<CarveProposal> west = cuts(fitted, 0);
        assertTrue(west.stream().anyMatch(cut -> cut.water() != null && cut.face().openSurface()));
        assertFalse(original.stream().anyMatch(cut -> cut.face().openSurface()));
        for (int z = 6; z <= 10; z++) {
            assertTrue(wet(original, 18, 104, z));
            assertFalse(wet(east, 18, 104, z));
            int across = z;
            assertTrue(west.stream().anyMatch(cut -> cut.water() != null && at(cut, cut.x(), 104, across)),
                "missing fitted water at Z=" + z);
        }
        assertTrue(east.stream().anyMatch(cut -> cut.water() == null && at(cut, 18, 104, 8)));
        for (CarveProposal cut : east) {
            if (cut.water() != null && cut.face().minY() <= 104 && cut.face().maxY() >= 104) {
                assertTrue(hillside.applyAsInt(new BlockPos(cut.x(), 0, cut.z())) >= 104);
            }
        }
    }

    @Test
    void requiredSetbackDependsOnTerrainNotWhichBankIsExposed() {
        FaceInset.Fitted near = assertInstanceOf(FaceInset.Fitted.class, fit(descent,
            pos -> pos.getX() < 18 || pos.getZ() >= 8 ? 120 : 90));
        FaceInset.Fitted far = assertInstanceOf(FaceInset.Fitted.class, fit(descent, hillside));
        FaceInset.Fitted mirrored = assertInstanceOf(FaceInset.Fitted.class, fit(descent,
            pos -> pos.getX() < 16 || pos.getZ() <= 8 ? 120 : 90));
        assertTrue(near.pointAt(0.5).x > far.pointAt(0.5).x);
        assertEquals(far.pointAt(0.5), mirrored.pointAt(0.5));
    }

    @Test
    void rockBackedAndFreelyDroppingFacesKeepTheirOriginalGeometry() {
        assertSame(descent, fit(descent, ignored -> 120));
        assertSame(descent, fit(descent, ignored -> 70));
        assertSame(descent, fit(descent, pos -> pos.getX() <= 16 ? 114 : 90));
    }

    @Test
    void gentleAndRoofedPathsNeverSampleTheFaceTerrain() {
        RiverSpline gentle = t -> new Vec3(2 + 16 * t, 101 - 2 * t, 7);
        RiverSpline tunnel = new RiverSpline() {
            @Override
            public Vec3 pointAt(double t) {
                return descent.pointAt(t);
            }

            @Override
            public int tunnelClearanceAt(double t) {
                return 3;
            }
        };
        assertSame(gentle, fit(gentle, ignored -> fail("sampled gentle terrain")));
        assertSame(tunnel, fit(tunnel, ignored -> fail("sampled tunnel terrain")));
    }

    @Test
    void carriedSetbackMovesBothJoinsAndTheAdjacentBedsWithoutReversingFlow() {
        List<RiverSpline> paths = chain(descent, hillside);
        RiverSpline approach = paths.get(0);
        RiverSpline face = paths.get(1);
        RiverSpline landing = paths.get(2);
        assertEquals(approach.pointAt(1), face.pointAt(0));
        assertEquals(face.pointAt(1), landing.pointAt(0));
        assertTrue(face.pointAt(0).x < descent.pointAt(0).x - 1);
        assertTrue(face.pointAt(1).x < descent.pointAt(1).x - 1);
        assertEquals(descent.pointAt(0).add(-18, 0, 0), approach.pointAt(0));
        assertEquals(descent.pointAt(1).add(18, 0, 0), landing.pointAt(1));
        for (RiverSpline path : paths) {
            for (int i = 1; i <= 64; i++) {
                assertTrue(path.pointAt(i / 64.0).x > path.pointAt((i - 1) / 64.0).x);
            }
        }
        List<CarveProposal> bankSide = CourseCarver.carve(paths, 1, 1, new ChunkPos(1, 0), 16);
        assertFalse(bankSide.stream().anyMatch(cut -> cut.water() != null && cut.water().topY() == 114 && cut.z() < 8));
    }

    @Test
    void diagonalFallAtACellCornerKeepsTheLipOnTheHillside() {
        Vec3 lip = new Vec3(-64, 190, -256);
        Vec3 foot = new Vec3(-73, 165, -247);
        List<RiverSpline> original = List.of(t -> lip.add(14, 9, -14).lerp(lip, t), t -> lip.lerp(foot, t),
            t -> foot.lerp(foot.add(-14, -7, 14), t));
        ToIntFunction<BlockPos> slope = pos -> Math.max(165, (int) Math.floor(190 + 2.6 * (pos.getX() + 64)));
        List<RiverSpline> fitted = connect(original, slope);
        Vec3 join = fitted.get(1).pointAt(0);
        assertEquals(fitted.get(0).pointAt(1), join);
        assertEquals(fitted.get(2).pointAt(0), fitted.get(1).pointAt(1));
        assertEquals(190, join.y);
        assertTrue(join.x > lip.x + 1);
        assertEquals(join.x - lip.x, lip.z - join.z, 1e-9);
        assertTrue(exposedLipBlocks(original, slope) > 0);
        assertEquals(0, exposedLipBlocks(fitted, slope));
    }

    @Test
    void independentlyCarvedApproachStopsAtTheDiagonalLipRatherThanCappingTheFall() {
        Vec3 lip = new Vec3(-64, 190, -256);
        Vec3 foot = lip.add(-9, -25, 9);
        RiverSpline approach = t -> lip.add(14, 0, -14).lerp(lip, t);
        List<RiverSpline> paths = connect(List.of(approach, t -> lip.lerp(foot, t), t -> foot.lerp(foot.add(-14, -7, 14), t)),
            pos -> Math.max(165, (int) Math.floor(190 + 2.6 * (pos.getX() + 64))));
        RiverSpline upper = paths.get(0);
        Vec3 join = upper.pointAt(1);
        Vec3 along = join.subtract(upper.pointAt(0.99));
        int before = 0;
        int falling = 0;
        int uncapped = 0;
        for (int cx = -5; cx <= -4; cx++) {
            for (int cz = -17; cz <= -16; cz++) {
                ChunkPos chunk = new ChunkPos(cx, cz);
                for (CarveProposal cut : CourseCarver.carve(List.of(upper), 1, 1, chunk, 64)) {
                    if (cut.water() != null) {
                        assertFalse(past(cut, join, along));
                        before++;
                    }
                }
                falling += CourseCarver.carve(List.of(paths.get(1)), 1, 1, chunk, 64).stream()
                    .filter(cut -> cut.water() != null && past(cut, join, along)).count();
                RiverSpline independentEnd = upper::pointAt;
                uncapped += CourseCarver.carve(List.of(independentEnd), 1, 1, chunk, 64).stream()
                    .filter(cut -> cut.water() != null && past(cut, join, along)).count();
            }
        }
        assertTrue(before > 0);
        assertTrue(falling > 0);
        assertTrue(uncapped > 0);
    }

    private boolean past(CarveProposal cut, Vec3 join, Vec3 along) {
        return (cut.x() + 0.5 - join.x) * along.x + (cut.z() + 0.5 - join.z) * along.z > 1e-9;
    }

    private int exposedLipBlocks(List<RiverSpline> paths, ToIntFunction<BlockPos> slope) {
        int exposed = 0;
        for (int cx = -5; cx <= -4; cx++) {
            for (int cz = -17; cz <= -16; cz++) {
                for (CarveProposal cut : CourseCarver.carve(paths, 1, 1, new ChunkPos(cx, cz), 64)) {
                    if (cut.water() != null && cut.water().topY() == 190 && slope.applyAsInt(new BlockPos(cut.x(), 0, cut.z())) < 189) {
                        exposed++;
                    }
                }
            }
        }
        return exposed;
    }

    private RiverSpline fit(RiverSpline path, ToIntFunction<BlockPos> ground) {
        return chain(path, ground).get(1);
    }

    private List<RiverSpline> chain(RiverSpline path, ToIntFunction<BlockPos> ground) {
        RiverSpline upper = t -> path.pointAt(0).add(18 * (t - 1), 0, 0);
        RiverSpline lower = t -> path.pointAt(1).add(18 * t, 0, 0);
        return connect(List.of(upper, path, lower), ground);
    }

    private List<RiverSpline> connect(List<RiverSpline> paths, ToIntFunction<BlockPos> ground) {
        Map<CellPos, List<RiverSpline>> cells = new HashMap<>();
        for (int i = 0; i < paths.size(); i++) {
            cells.put(new CellPos(i, 0), List.of(new FaceInset(paths.get(i), 48, 1, 1, Profile.COURSE)));
        }
        SteepFacePlanning.connect(cells, ground, () -> { });
        return List.of(cells.get(new CellPos(0, 0)).get(0), cells.get(new CellPos(1, 0)).get(0), cells.get(new CellPos(2, 0)).get(0));
    }

    private List<CarveProposal> cuts(RiverSpline path, int chunkX) {
        return CourseCarver.carve(List.of(path), 1, 1, new ChunkPos(chunkX, 0), 16);
    }

    private boolean wet(List<CarveProposal> cuts, int x, int y, int z) {
        return cuts.stream().anyMatch(cut -> cut.water() != null && at(cut, x, y, z));
    }

    private boolean at(CarveProposal cut, int x, int y, int z) {
        return cut.x() == x && cut.z() == z && cut.face() != null && cut.face().minY() <= y && cut.face().maxY() >= y;
    }
}
