package org.sosly.rivertale.terrain;

import java.util.BitSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.config.CommonConfig;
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
    void seedingDoesNotLoadTerrainForAnEmptyUnreachedChunk() {
        int reach = LakeCarver.searchReach(CommonConfig.get().cellBlocks());
        ChunkPos outerCorner = new ChunkPos((MEMBER.getMinBlockX() - reach) >> 4, (MEMBER.getMinBlockZ() - reach) >> 4);
        Set<ChunkPos> sampled = new HashSet<>();
        LakeFloodplain.Result lake = LakeFloodplain.plan(LAKE, MEMBERS, chunk -> {
            assertTrue(sampled.add(chunk), "Loaded terrain twice for " + chunk);
            return LakeFloodplain.sample(chunk, point -> 100);
        }, 42, 79, 62, ignored -> false, () -> { });

        assertTrue(floods(lake, MEMBER.getMiddleBlockX(), Z));
        assertFalse(sampled.contains(outerCorner));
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
    void aDisconnectedBowlsOceanEscapeCapsBothComponents() {
        CellPos pocket = new CellPos(0, 1);
        Lake lake = new Lake(Feature.KETTLE, Map.of(MEMBER, 5, pocket, 1));
        Map<CellPos, CellData> members = Map.of(MEMBER, MEMBERS.get(MEMBER), pocket,
            new CellData(new Cell(pocket, Set.of()).withFeature(Feature.KETTLE).withOverFill(1), 79));
        int shoreZ = pocket.getMiddleBlockZ();
        int sillX = pocket.getMaxBlockX() + 4;
        BlockPos escape = new BlockPos(sillX + 1, 0, shoreZ);
        LakeFloodplain.Result flood = LakeFloodplain.plan(lake, members, chunk -> LakeFloodplain.sample(chunk, point -> {
            if (point.equals(escape)) {
                return 60;
            }
            if (point.getZ() == shoreZ && point.getX() >= pocket.getMiddleBlockX() && point.getX() <= sillX) {
                return point.getX() == sillX ? 76 : 75;
            }
            return 100;
        }), 42, 79, 62, escape::equals, () -> { });

        assertEquals(76, flood.surfaceY());
        assertTrue(floods(flood, MEMBER.getMiddleBlockX(), Z));
        assertTrue(floods(flood, pocket.getMiddleBlockX(), shoreZ));
        assertTrue(floods(flood, sillX - 1, shoreZ));
        assertFalse(floods(flood, sillX, shoreZ));
        assertFalse(floods(flood, escape.getX(), shoreZ));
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
