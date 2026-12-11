package org.sosly.rivertale.cell.feature;

import java.util.List;
import java.util.stream.LongStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.terrain.CarveProposal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaterfallHideoutTest {
    private static final CellPos CELL = new CellPos(0, 0);
    private static final long SELECTED = LongStream.iterate(0, n -> n + 1).filter(seed -> WaterfallHideout.selected(CELL, seed))
        .findFirst().orElseThrow();

    @Test
    void usesTheSeededRollOnlyForTallVerticalFallsWithAnEnclosingCliff() {
        List<RiverSpline> vertical = reaches(t -> new Vec3(23.5 + 2 * t, 100 - 12 * t, 8.5));
        assertTrue(WaterfallHideout.plan(CELL, vertical, 18, SELECTED, pos -> 110).isPresent());
        assertFalse(WaterfallHideout.plan(CELL, vertical, 18, SELECTED, pos -> pos.getX() >= 16 ? 110 : 88).isPresent());
        assertFalse(WaterfallHideout.plan(CELL, reaches(t -> new Vec3(23.5 + 2 * t, 100 - 11 * t, 8.5)),
            18, SELECTED, pos -> 110).isPresent());
        assertFalse(WaterfallHideout.plan(CELL, reaches(t -> new Vec3(23.5 + 2.01 * t, 100 - 12 * t, 8.5)),
            18, SELECTED, pos -> 110).isPresent());
        assertFalse(WaterfallHideout.plan(CELL, reaches(t -> new Vec3(23.5 + 3 * Math.sin(Math.PI * t), 100 - 12 * t, 8.5)),
            18, SELECTED, pos -> 110).isPresent());
        long otherSeed = LongStream.iterate(0, n -> n + 1).filter(seed -> !WaterfallHideout.selected(CELL, seed)).findFirst().orElseThrow();
        assertFalse(WaterfallHideout.plan(CELL, vertical, 18, otherSeed, pos -> 110).isPresent());
    }

    @Test
    void theSamePocketCrossesTheChunkSeamWithOneLowEntranceBelowItsDryRoom() {
        List<RiverSpline> paths = reaches(t -> new Vec3(23.5 + 1.5 * t, 103 - 20 * t, 8.5));
        WaterfallHideout cave = WaterfallHideout.plan(CELL, paths, 18, SELECTED, pos -> 110).orElseThrow();
        List<CarveProposal> east = cave.carve(new ChunkPos(1, 0));
        List<CarveProposal> west = cave.carve(new ChunkPos(0, 0));
        assertEquals(east, WaterfallHideout.plan(CELL, paths, 18, SELECTED, pos -> 110).orElseThrow().carve(new ChunkPos(1, 0)));
        CarveProposal entrance = at(east, 24, 8);
        CarveProposal room = at(west, 15, 8);
        assertTrue(room.face().minY() > entrance.face().maxY());
        assertTrue(room.face().maxY() - room.face().minY() >= 3);
        assertTrue(east.stream().allMatch(cut -> cut.lushCave() && cut.water() == null));
        assertTrue(cave.carve(new ChunkPos(new BlockPos(24, 0, 32))).isEmpty());
    }

    private static CarveProposal at(List<CarveProposal> cuts, int x, int z) {
        return cuts.stream().filter(cut -> cut.x() == x && cut.z() == z).findFirst().orElseThrow();
    }

    private static List<RiverSpline> reaches(RiverSpline fall) {
        return List.of(t -> fall.pointAt(0).add(-6 + t, 0, 0), t -> fall.pointAt(0).add(-5 + 5 * t, 0, 0),
            fall, t -> fall.pointAt(1).add(t * 6, 0, 0));
    }
}
