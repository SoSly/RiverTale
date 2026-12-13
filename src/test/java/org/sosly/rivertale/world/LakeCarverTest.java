package org.sosly.rivertale.world;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.region.Region;
import org.sosly.rivertale.region.RegionType;
import org.sosly.rivertale.river.Flowline.Lake;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.river.RiverRegion;
import org.sosly.rivertale.terrain.CarveProposal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LakeCarverTest {
    private static final CellPos WEST = new CellPos(-1, 0);
    private static final CellPos NORTH = new CellPos(0, -1);
    private static final CellPos NORTHWEST = new CellPos(-1, -1);
    private static final CellPos SOUTHEAST = new CellPos(0, 0);
    private static final long SEED = 42;

    @Test
    void bothLakeTypesCutBelowAverageEvenAtZeroFill() {
        int extra = CommonConfig.get().maxLakeCells();
        for (Feature type : List.of(Feature.KETTLE, Feature.ENDORHEIC)) {
            for (int fill : List.of(0, 5)) {
                CellData member = member(WEST, type, fill);
                int x = WEST.getMiddleBlockX();
                int z = WEST.getMiddleBlockZ();
                Map<CellPos, CellData> cells = Map.of(WEST, member);
                double center = bedAt(cells, List.of(), x, z);
                assertEquals(74 - fill - extra, Math.round(center));
                int quarter = WEST.getMinBlockX() + CommonConfig.get().cellBlocks() / 4;
                assertTrue(bedAt(cells, List.of(), quarter, z) > center);
            }
        }
    }

    @Test
    void offPathPocketSharesTheBedAcrossAChunkAndRegionBoundary() {
        CellPos east = new CellPos(0, 0);
        Lake lake = new Lake(Feature.KETTLE, Map.of(WEST, 5, east, 1));
        Map<CellPos, CellData> cells = members(lake);
        int z = WEST.getMiddleBlockZ();
        double left = bedAt(cells, List.of(lake), -1, z);
        double right = bedAt(cells, List.of(lake), 0, z);
        assertTrue(Math.abs(left - right) < 1);
        assertTrue(right < 69);
    }

    @Test
    void lShapedLakeRoundsAcrossTheRegionBoundaryIntoTheDryCornerOnly() {
        Lake lake = new Lake(Feature.KETTLE, Map.of(WEST, 5, NORTH, 3, NORTHWEST, 1));
        Map<CellPos, CellData> cells = members(lake);
        cells.put(SOUTHEAST, member(SOUTHEAST, Feature.RUN, 0));
        int radius = CommonConfig.get().cellBlocks() / 8;
        double dryBed = bedAt(cells, List.of(lake), 0, 0);
        assertTrue(dryBed < 74);
        assertEquals(dryBed, bedAt(cells, List.of(lake), -1, 0), 0.25);
        assertEquals(dryBed, bedAt(cells, List.of(lake), 0, -1), 0.25);
        List<CarveProposal> dry = beds(cells, List.of(lake), new ChunkPos(0, 0), SEED);
        assertFalse(dry.isEmpty());
        assertTrue(dry.stream().allMatch(cut -> cut.x() < radius && cut.z() < radius));
        assertTrue(dry.stream().noneMatch(cut -> cut.x() == radius - 1 && cut.z() == radius - 1));
        assertTrue(beds(cells, List.of(lake), new ChunkPos(0, WEST.getMiddleBlockZ() >> 4), SEED).isEmpty());
    }

    @Test
    void diagonalMembersOfTheSameLakeRoundIntoBothDryCorners() {
        Lake lake = new Lake(Feature.ENDORHEIC, Map.of(WEST, 5, NORTH, 3));
        Map<CellPos, CellData> cells = members(lake);
        double southeast = bedAt(cells, List.of(lake), 0, 0);
        double northwest = bedAt(cells, List.of(lake), -1, -1);
        assertEquals(southeast, northwest);
        assertEquals(southeast, bedAt(cells, List.of(lake), -1, 0), 0.25);
        assertEquals(southeast, bedAt(cells, List.of(lake), 0, -1), 0.25);
    }

    @Test
    void differentLakesAtTheSameLevelDoNotCarveTheDryCorners() {
        List<Lake> lakes = List.of(new Lake(Feature.KETTLE, Map.of(WEST, 5)), new Lake(Feature.KETTLE, Map.of(NORTH, 3)));
        Map<CellPos, CellData> cells = members(lakes.get(0));
        cells.putAll(members(lakes.get(1)));
        assertTrue(beds(cells, lakes, new ChunkPos(0, 0), SEED).isEmpty());
        assertTrue(beds(cells, lakes, new ChunkPos(-1, -1), SEED).isEmpty());
    }

    @Test
    void meanderChangesWithTheSeedButLeavesTheNeighboringStraightShoreDry() {
        Lake lake = new Lake(Feature.KETTLE, Map.of(WEST, 5, NORTHWEST, 3));
        Map<CellPos, CellData> cells = members(lake);
        int z = WEST.getMiddleBlockZ() >> 4;
        ChunkPos shore = new ChunkPos(-1, z);
        List<CarveProposal> first = beds(cells, List.of(lake), shore, SEED);
        assertFalse(first.isEmpty());
        assertEquals(first, beds(cells, List.of(lake), shore, SEED));
        assertNotEquals(first, beds(cells, List.of(lake), shore, SEED + 1));
        assertTrue(beds(cells, List.of(lake), new ChunkPos(0, z), SEED).isEmpty());
    }

    @Test
    void bothLakeShoresShapeDryGroundOutsideTheLakeCell() {
        int z = WEST.getMiddleBlockZ();
        for (Feature type : List.of(Feature.KETTLE, Feature.ENDORHEIC)) {
            Map<CellPos, CellData> cells = Map.of(WEST, member(WEST, type, 5));
            List<CarveProposal> dry = cuts(cells, List.of(), new ChunkPos(0, z >> 4), SEED);
            CarveProposal shore = dry.stream().filter(cut -> cut.x() == 0 && cut.z() == z).findFirst().orElseThrow();
            assertEquals(74, shore.bank().referenceY());
            assertEquals(16, shore.bank().reach());
            assertTrue(shore.bank().targetY(90) < 90);
            assertTrue(dry.stream().allMatch(cut -> cut.bank() != null));
            assertTrue(cuts(cells, List.of(), new ChunkPos(1, z >> 4), SEED).isEmpty());
        }
    }

    private static List<CarveProposal> beds(Map<CellPos, CellData> cells, List<Lake> lakes, ChunkPos chunk, long seed) {
        return cuts(cells, lakes, chunk, seed).stream().filter(cut -> cut.bank() == null).toList();
    }

    private static List<CarveProposal> cuts(Map<CellPos, CellData> cells, List<Lake> lakes, ChunkPos chunk, long seed) {
        List<CarveProposal> cuts = RiverShaping.carveNearby(chunk, CommonConfig.get().carvingSearchRadius(), seed, 63,
            pos -> new RiverRegion(new Region(pos, RegionType.INLAND), cells, List.of(), List.of(), lakes), f -> f.handler);
        assertTrue(cuts.stream().allMatch(cut -> cut.x() >> 4 == chunk.x && cut.z() >> 4 == chunk.z));
        return cuts;
    }

    private static double bedAt(Map<CellPos, CellData> cells, List<Lake> lakes, int x, int z) {
        List<CarveProposal> proposals = beds(cells, lakes, new ChunkPos(x >> 4, z >> 4), SEED).stream()
            .filter(cut -> cut.x() == x && cut.z() == z).toList();
        assertEquals(1, proposals.size());
        return proposals.get(0).bedY();
    }

    private static Map<CellPos, CellData> members(Lake lake) {
        Map<CellPos, CellData> cells = new HashMap<>();
        lake.depths().forEach((pos, fill) -> cells.put(pos, member(pos, lake.feature(), fill)));
        return cells;
    }

    private static CellData member(CellPos pos, Feature type, int fill) {
        return new CellData(new Cell(pos, Set.of()).withFeature(type).withOverFill(fill), 74 - fill);
    }
}
