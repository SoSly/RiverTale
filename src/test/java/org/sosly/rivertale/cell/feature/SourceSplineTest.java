package org.sosly.rivertale.cell.feature;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.river.CellCrossings;
import org.sosly.rivertale.river.RiverSpline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SourceSplineTest {
    private final Cell source = new Cell(new CellPos(-2, 1), Set.of()).withCellY(128);
    private final Cell east = exit(FlowDirection.EAST);

    @Test
    void snowmeltFeedsOneStemFromTwoUphillRills() {
        List<RiverSpline> paths = build(Feature.SNOWMELT, east, 42);
        assertEquals(3, paths.size());
        Vec3 first = paths.get(0).pointAt(0);
        Vec3 second = paths.get(1).pointAt(0);
        assertEquals(128, Math.max(first.y, second.y));
        assertTrue(first.x < source.pos().getMiddleBlockX() && second.x < source.pos().getMiddleBlockX());
        assertTrue(first.z < source.pos().getMiddleBlockZ() && second.z > source.pos().getMiddleBlockZ());
        assertNotEquals(first.x, second.x);
        Vec3 merge = paths.get(2).pointAt(0);
        assertTrue(merge.y < Math.min(first.y, second.y) && merge.y > 96);
    }

    @Test
    void snowmeltVariesStartSeparationStaggerAndMergeBetweenCellsAtTheSameSeed() {
        Cell other = new Cell(new CellPos(3, -4), Set.of()).withCellY(128);
        Cell otherExit = new Cell(other.pos().relative(FlowDirection.EAST), Set.of()).withCellY(96);
        List<RiverSpline> first = build(Feature.SNOWMELT, east, 42);
        List<RiverSpline> second = Feature.SNOWMELT.handler.buildSplines(other, List.of(), Optional.of(otherExit), 42);
        Vec3 firstStartDelta = first.get(1).pointAt(0).subtract(first.get(0).pointAt(0));
        Vec3 secondStartDelta = second.get(1).pointAt(0).subtract(second.get(0).pointAt(0));

        assertNotEquals(firstStartDelta.z, secondStartDelta.z, 0.25);
        assertNotEquals(firstStartDelta.x, secondStartDelta.x, 0.25);
        assertNotEquals(first.get(2).pointAt(0).x - source.pos().getMiddleBlockX(),
            second.get(2).pointAt(0).x - other.pos().getMiddleBlockX(), 0.25);
    }

    @Test
    void snowmeltRillsJoinTheStemExactlyWithTheSameDownstreamTangent() {
        double step = 1e-4;
        for (FlowDirection direction : FlowDirection.D8) {
            for (long seed : List.of(42L, 43L, 44L)) {
                List<RiverSpline> paths = build(Feature.SNOWMELT, exit(direction), seed);
                RiverSpline stem = paths.get(2);
                Vec3 merge = stem.pointAt(0);
                Vec3 downstream = stem.pointAt(step).subtract(merge).normalize();
                for (RiverSpline rill : paths.subList(0, 2)) {
                    assertEquals(merge, rill.pointAt(1));
                    Vec3 approach = merge.subtract(rill.pointAt(1 - step)).normalize();
                    assertEquals(1.0, approach.dot(downstream), 1e-7);
                }
            }
        }
    }

    @Test
    void springEmergesAtOneOffsetPointWhileSeepStartsCloserToTheExit() {
        List<RiverSpline> spring = build(Feature.SPRING, east, 42);
        List<RiverSpline> seep = build(Feature.SEEP, east, 42);
        assertEquals(1, spring.size());
        assertEquals(1, seep.size());
        Vec3 emergence = spring.get(0).pointAt(0);
        assertNotEquals(source.pos().getMiddleBlockZ(), emergence.z);
        assertTrue(spring.get(0).pointAt(0.05).y < emergence.y);
        assertTrue(emergence.x < source.pos().getMiddleBlockX());
        assertTrue(seep.get(0).pointAt(0).x > source.pos().getMiddleBlockX());
    }

    @Test
    void craterStartsAtALevelSpillwayThenDescends() {
        List<RiverSpline> paths = build(Feature.CRATER, east, 42);
        assertEquals(2, paths.size());
        RiverSpline lip = paths.get(0);
        assertTrue(lip.pointAt(0).x > source.pos().getMiddleBlockX());
        assertTrue(lip.pointAt(1).x > lip.pointAt(0).x);
        assertEquals(128, lip.pointAt(0.5).y);
        assertEquals(lip.pointAt(1), paths.get(1).pointAt(0));
        assertTrue(paths.get(1).pointAt(0.2).y < 128);
    }

    @Test
    void everySourceMeandersInsideTheCellAndMeetsEveryExitLevel() {
        for (Feature feature : List.of(Feature.SPRING, Feature.SNOWMELT, Feature.SEEP, Feature.CRATER)) {
            for (FlowDirection direction : FlowDirection.D8) {
                verifyChannel(feature, exit(direction));
            }
            assertTrue(feature.handler.buildSplines(source, List.of(), Optional.empty(), 42).isEmpty());
        }
    }

    private void verifyChannel(Feature feature, Cell exit) {
        List<RiverSpline> paths = build(feature, exit, 42);
        List<RiverSpline> rebuilt = build(feature, exit, 42);
        List<RiverSpline> other = build(feature, exit, 43);
        Vec3 crossing = CellCrossings.between(source, exit);
        Vec3 center = CellCrossings.center(source);
        Vec3 toCrossing = new Vec3(crossing.x - center.x, 0, crossing.z - center.z);
        boolean varied = false;
        for (int i = 0; i < paths.size(); i++) {
            double y = 128;
            for (int j = 0; j <= 100; j++) {
                double t = j / 100.0;
                Vec3 point = paths.get(i).pointAt(t);
                Vec3 alternate = other.get(i).pointAt(t);
                assertEquals(point, rebuilt.get(i).pointAt(t));
                if (feature == Feature.SNOWMELT) {
                    assertSnowmeltGrade(point, crossing, toCrossing);
                    assertSnowmeltGrade(alternate, crossing, toCrossing);
                } else {
                    assertEquals(point.y, alternate.y);
                }
                varied |= !point.equals(alternate);
                assertTrue(point.x >= source.pos().getMinBlockX() && point.x <= source.pos().getMaxBlockX());
                assertTrue(point.z >= source.pos().getMinBlockZ() && point.z <= source.pos().getMaxBlockZ());
                assertTrue(point.y <= y && point.y >= 96);
                y = point.y;
            }
        }
        assertTrue(varied);
        RiverSpline stem = paths.get(paths.size() - 1);
        assertEquals(crossing, stem.pointAt(1));
        Vec3 near = stem.pointAt(0.999);
        assertEquals(96, near.y);
        Vec3 direction = new Vec3(exit.pos().x() - source.pos().x(), 0, exit.pos().z() - source.pos().z()).normalize();
        assertEquals(1.0, crossing.subtract(near).normalize().dot(direction), 1e-9);
    }

    private void assertSnowmeltGrade(Vec3 point, Vec3 crossing, Vec3 toCrossing) {
        double distanceToCrossing = crossing.subtract(point).dot(toCrossing.normalize());
        double descendingRun = 1.6 * toCrossing.length() - 1;
        double sourceY = source.cellY().orElseThrow();
        double expectedY = crossing.y + Math.max(0, distanceToCrossing - 1) / descendingRun * (sourceY - crossing.y);
        assertEquals(expectedY, point.y, 1e-9);
    }

    private Cell exit(FlowDirection direction) {
        return new Cell(source.pos().relative(direction), Set.of()).withCellY(96);
    }

    private List<RiverSpline> build(Feature feature, Cell exit, long seed) {
        return feature.handler.buildSplines(source, List.of(), Optional.of(exit), seed);
    }
}
