package org.sosly.rivertale.world;

import java.util.BitSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.Flowline.Lake;
import org.sosly.rivertale.river.PreparedRiverData.CellData;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LakeFloodplainTest {
    private static final CellPos MEMBER = new CellPos(-1, 0);
    private static final int Z = MEMBER.getMiddleBlockZ();
    private static final Lake LAKE = new Lake(Feature.KETTLE, Map.of(MEMBER, 5));
    private static final Map<CellPos, CellData> MEMBERS = Map.of(MEMBER,
        new CellData(new Cell(MEMBER, Set.of()).withFeature(Feature.KETTLE).withOverFill(5), 75));

    @Test
    void connectedLowGroundFloodsAcrossChunkAndRegionLinesButStopsAtTheRidge() {
        LakeFloodplain.Result lake = LakeFloodplain.plan(LAKE, MEMBERS, chunk -> LakeFloodplain.sample(chunk, point -> {
            if (point.getZ() == Z && point.getX() >= MEMBER.getMiddleBlockX() && point.getX() < 36 && point.getX() != 34) {
                return 73;
            }
            return 100;
        }), 42, 79, 62, ignored -> false, () -> { });

        assertEquals(79, lake.surfaceY());
        assertTrue(floods(lake, -1, Z));
        assertTrue(floods(lake, 0, Z));
        assertTrue(floods(lake, 33, Z));
        assertFalse(floods(lake, 34, Z));
        assertFalse(floods(lake, 35, Z));
    }

    @Test
    void aLowerEscapeToTheOceanSetsTheLevelForTheWholeLake() {
        LakeFloodplain.Result lake = LakeFloodplain.plan(LAKE, MEMBERS, chunk -> LakeFloodplain.sample(chunk, point -> {
            if (point.getZ() != Z || point.getX() < MEMBER.getMiddleBlockX() || point.getX() > 35) {
                return 100;
            }
            return point.getX() < 32 ? 72 : point.getX() == 32 ? 76 : 60;
        }), 42, 79, 62, point -> point.getX() == 35 && point.getZ() == Z, () -> { });

        assertEquals(76, lake.surfaceY());
        assertTrue(floods(lake, -1, Z));
        assertTrue(floods(lake, 31, Z));
        assertFalse(floods(lake, 32, Z));
        assertFalse(floods(lake, 35, Z));
    }

    @Test
    void lowGroundReachingTheSearchLimitDoesNotBecomeAVerticalWaterEdge() {
        LakeFloodplain.Result lake = LakeFloodplain.plan(LAKE, MEMBERS, chunk -> LakeFloodplain.sample(chunk, point ->
            point.getZ() == Z && point.getX() >= MEMBER.getMiddleBlockX() ? 74 : 100),
            42, 79, 62, ignored -> false, () -> { });

        assertEquals(74, lake.surfaceY());
        assertTrue(floods(lake, MEMBER.getMiddleBlockX(), Z));
        assertFalse(floods(lake, LakeFloodplain.SEARCH_REACH, Z));
    }

    private static boolean floods(LakeFloodplain.Result lake, int x, int z) {
        ChunkPos chunk = new ChunkPos(x >> 4, z >> 4);
        int index = (x & 15) * 16 + (z & 15);
        return lake.byRegion().values().stream().anyMatch(chunks -> chunks.getOrDefault(chunk, new BitSet()).get(index));
    }
}
