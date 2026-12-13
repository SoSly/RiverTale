package org.sosly.rivertale.cell;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.cell.feature.Spring;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.config.CacheConfig;
import org.sosly.rivertale.config.SourceConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.density.DensityField;
import org.sosly.rivertale.density.Sample;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.density.ChunkFixture;
import org.sosly.rivertale.region.RegionTypeCache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CellFlowTest {
    private final CellClassifier classifier = new CellClassifier(63, RandomSource.create(0).forkPositional());
    private static final CellPos CENTER = new CellPos(0, 0);
    private TestSampleProvider provider;
    private CommonConfig originalConfig;

    @BeforeEach
    void setUp() {
        originalConfig = CommonConfig.get();
        CommonConfig.set(new CommonConfig(8, 1, 1, false, false, 16, 5, 10, SourceConfig.DEFAULT, CacheConfig.DEFAULT));
        SampleCache.shutdown();
        CellCache.shutdown();
        RegionTypeCache.shutdown();
        provider = new TestSampleProvider();
        SampleCache.init(provider);
        CellCache.init();
    }

    @AfterEach
    void tearDown() {
        CellCache.shutdown();
        SampleCache.shutdown();
        CommonConfig.set(originalConfig);
    }

    @Test
    void inlandFlowUsesNativeHeightOrderingWithoutRegionDiscovery() {
        CellPos center = new CellPos(1000, -1000);
        provider.put(center, 100, false);
        provider.put(center.relative(FlowDirection.NORTH), 90, false);
        provider.put(center.relative(FlowDirection.EAST), 60, false);
        provider.put(center.relative(FlowDirection.SOUTH), 100, false);
        provider.put(center.relative(FlowDirection.WEST), 110, false);

        Cell cell = CellCache.get().getOrComputeWithFlow(center);

        assertEquals(List.of(FlowDirection.EAST, FlowDirection.NORTH), cell.flowDirections());
        assertEquals(100, cell.averageEstimatedTerrainHeight());
    }

    @Test
    void oceanCellDoesNotFlowOrBecomeASource() {
        CellPos center = new CellPos(0, 0);
        provider.put(center, 200, true);

        Cell cell = CellCache.get().getOrComputeWithFlow(center);

        assertTrue(cell.isOcean());
        assertTrue(cell.flowDirections().isEmpty());
        assertEquals(Feature.NONE, Feature.classifyTerrain(cell, classifier).feature());
    }

    @Test
    void inflowIsDetectedBeforeNeighborFlowHasBeenRequested() {
        CellPos center = new CellPos(0, 0);
        provider.put(center, 180, false);
        provider.put(center.relative(FlowDirection.NORTH), 190, false);
        Cell cell = CellCache.get().getOrCompute(center);

        assertTrue(cell.hasInflowingNeighbor());
        assertEquals(Feature.NONE, Feature.classifyTerrain(cell, classifier).feature());
        assertTrue(provider.requested.stream().allMatch(pos -> Math.abs(pos.x) <= 2 && Math.abs(pos.z) <= 2));
    }

    @Test
    void snowmeltAcceptsTwoDirectPrimaryTerrainArrowsWithoutAWatershed() {
        CellPos southwest = CENTER.relative(FlowDirection.SOUTHWEST);
        CellPos northeast = CENTER.relative(FlowDirection.NORTHEAST);
        provider.put(CENTER, 80, false, Math.nextDown(-0.5));
        provider.put(southwest, 81, false, -0.6);
        provider.put(northeast, 82, false, -0.6);

        Cell cell = CellCache.get().getOrCompute(CENTER);
        assertEquals(Feature.SNOWMELT, Feature.classifyTerrain(cell, classifier).feature());
        assertEquals(FlowDirection.NORTHEAST, primaryArrow(southwest));
        assertEquals(FlowDirection.SOUTHWEST, primaryArrow(northeast));
    }

    @Test
    void snowmeltCountsBothColdCellsInATwoHopChain() {
        CellPos connector = new CellPos(0, 1);
        CellPos uphill = new CellPos(0, 2);
        provider.put(CENTER, 80, false, -0.6);
        provider.put(connector, 90, false, -0.6);
        provider.put(uphill, 100, false, -0.6);

        assertEquals(FlowDirection.NORTH, primaryArrow(uphill));
        assertEquals(FlowDirection.NORTH, primaryArrow(connector));
        assertTrue(isSnowmeltCandidate());
    }

    @Test
    void snowmeltCanReceiveRunoffThroughAWarmLandConnector() {
        provider.put(CENTER, 80, false, -0.6);
        provider.put(new CellPos(0, 1), 90, false, -0.5);
        provider.put(new CellPos(0, 2), 100, false, -0.6);
        provider.put(CENTER.relative(FlowDirection.NORTH), 81, false, -0.6);

        assertTrue(isSnowmeltCandidate());
    }

    @Test
    void snowmeltRejectsOneColdContributorEvenThroughAWarmConnector() {
        provider.put(CENTER, 80, false, -0.6);
        provider.put(new CellPos(0, 1), 90, false, -0.5);
        provider.put(new CellPos(0, 2), 100, false, -0.6);

        assertFalse(isSnowmeltCandidate());
    }

    @Test
    void snowmeltUsesTheExistingTieBreakInsteadOfCountingASecondaryArrow() {
        CellPos tied = CENTER.relative(FlowDirection.NORTHEAST);
        provider.put(CENTER, 80, false, -0.6);
        provider.put(CENTER.relative(FlowDirection.WEST), 81, false, -0.6);
        provider.put(tied, 90, false, -0.6);
        provider.put(tied.relative(FlowDirection.NORTH), 80, false);

        assertEquals(List.of(FlowDirection.NORTH, FlowDirection.SOUTHWEST),
            CellCache.get().getOrComputeWithFlow(tied).flowDirections());
        assertFalse(isSnowmeltCandidate());
    }

    @Test
    void snowmeltDoesNotCountRunoffThreePrimaryStepsAway() {
        provider.put(CENTER, 80, false, -0.6);
        provider.put(new CellPos(1, 0), 90, false, -0.6);
        provider.put(new CellPos(2, 0), 100, false);
        provider.put(new CellPos(3, 0), 110, false, -0.6);

        for (int x = 1; x <= 3; x++) {
            assertEquals(FlowDirection.WEST, primaryArrow(new CellPos(x, 0)));
        }
        assertFalse(isSnowmeltCandidate());
    }

    @Test
    void snowmeltDoesNotCountLevelWarmOrOceanNeighbors() {
        provider.put(CENTER, 80, false, -0.6);
        provider.put(CENTER.relative(FlowDirection.NORTH), 80, false, -0.6);
        provider.put(CENTER.relative(FlowDirection.SOUTHEAST), 85, false, -0.5);
        provider.put(CENTER.relative(FlowDirection.WEST), 90, true, -0.6);
        provider.put(CENTER.relative(FlowDirection.SOUTH), 81, false, -0.6);

        assertEquals(FlowDirection.NORTH, primaryArrow(CENTER.relative(FlowDirection.SOUTH)));
        assertFalse(isSnowmeltCandidate());
    }

    private boolean isSnowmeltCandidate() {
        return Feature.SNOWMELT.handler.classifyTerrain(CellCache.get().getOrCompute(CENTER), classifier);
    }

    private FlowDirection primaryArrow(CellPos pos) {
        return CellCache.get().getOrComputeWithFlow(pos).flowDirections().get(0);
    }

    @Test
    void springUsesDownhillGradeInsteadOfAbsoluteHeight() {
        CellPos hillside = new CellPos(0, 0);
        provider.defaultHeight = 105;
        provider.put(hillside.relative(FlowDirection.EAST), 103, false);

        assertEquals(Feature.SPRING, Feature.classifyTerrain(CellCache.get().getOrComputeWithFlow(hillside), classifier).feature());

        CellPos plateau = new CellPos(10, 0);
        provider.put(plateau, 130, false);
        for (FlowDirection direction : FlowDirection.D8) {
            provider.put(plateau.relative(direction), 129, false);
        }
        assertFalse(new Spring().classifyTerrain(CellCache.get().getOrComputeWithFlow(plateau), classifier));
    }

    @Test
    void diagonalSpringOutletNeedsMoreDropThanACardinalOutlet() {
        CellPos center = new CellPos(0, 0);
        CellPos outlet = center.relative(FlowDirection.NORTHEAST);
        provider.put(outlet, 118, false);
        Spring spring = new Spring();
        assertFalse(spring.classifyTerrain(CellCache.get().getOrComputeWithFlow(center), classifier));

        provider.put(outlet, 117, false);
        CellCache.get().clear();
        SampleCache.get().clear();
        assertTrue(spring.classifyTerrain(CellCache.get().getOrComputeWithFlow(center), classifier));
    }

    @Test
    void springSkipsWaterOutletsAndChecksOtherOutgoingDirections() {
        CellPos center = new CellPos(0, 0);
        provider.put(center.relative(FlowDirection.NORTH), 60, true);
        provider.put(center.relative(FlowDirection.SOUTH), 60, false);
        Spring spring = new Spring();
        assertFalse(spring.classifyTerrain(CellCache.get().getOrComputeWithFlow(center), classifier));

        provider.put(center.relative(FlowDirection.EAST), 118, false);
        CellCache.get().clear();
        SampleCache.get().clear();
        assertTrue(spring.classifyTerrain(CellCache.get().getOrComputeWithFlow(center), classifier));
    }

    @Test
    void springRejectsAnOtherwiseEligibleCellWithIncomingTerrainFlow() {
        CellPos center = new CellPos(0, 0);
        provider.put(center.relative(FlowDirection.EAST), 118, false);
        provider.put(center.relative(FlowDirection.WEST), 121, false);
        assertFalse(new Spring().classifyTerrain(CellCache.get().getOrComputeWithFlow(center), classifier));
    }

    private static class TestSampleProvider implements ChunkFixture {
        private final Map<Long, Sample> samples = new HashMap<>();
        private final Set<ChunkPos> requested = new HashSet<>();
        private int defaultHeight = 120;

        void put(CellPos pos, int height, boolean ocean) {
            put(pos, height, ocean, 0.1);
        }

        void put(CellPos pos, int height, boolean ocean, double temperature) {
            ChunkPos chunk = new ChunkPos(pos.x(), pos.z());
            samples.put(chunk.toLong(), new Sample(chunk, 0.5, height, ocean, 0.5, 0.1, temperature, 0.1));
        }

        @Override
        public Sample sampleCore(ChunkPos pos) {
            requested.add(pos);
            return samples.getOrDefault(pos.toLong(), new Sample(pos, 0.5, defaultHeight, false, 0.5, 0.1, 0.1, 0.1));
        }

        @Override
        public double sample(DensityField field, ChunkPos pos) {
            throw new AssertionError("Fixture already supplies all terrain fields: " + field);
        }
    }
}
