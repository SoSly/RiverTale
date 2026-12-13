package org.sosly.rivertale.cell.feature;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellCache;
import org.sosly.rivertale.cell.CellClassifier;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.config.CacheConfig;
import org.sosly.rivertale.config.SourceConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.density.DensityField;
import org.sosly.rivertale.density.Sample;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.density.ChunkFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class FeatureTest {
    private final CellClassifier classifier = new CellClassifier(63, RandomSource.create(0).forkPositional());

    private TestSampleProvider provider;

    @BeforeEach
    void setUp() {
        CommonConfig.set(new CommonConfig(8, 2, 1, false, false, 16, 5, 10, SourceConfig.DEFAULT, CacheConfig.DEFAULT));
        SampleCache.shutdown();
        CellCache.shutdown();
        provider = new TestSampleProvider();
        SampleCache.init(provider);
        CellCache.init();
    }

    @AfterEach
    void tearDown() {
        SampleCache.shutdown();
        CellCache.shutdown();
    }

    @Test
    void classifyReturnsNoneWhenNoSourceHandlerMatches() {
        CellPos pos = new CellPos(10, 20);
        Cell original = cellWith(pos, 73, 0.1);

        Cell classified = Feature.classifyTerrain(original, classifier);

        assertEquals(Feature.NONE, classified.feature());
        assertEquals(pos, classified.pos());
        assertEquals(original.samplePositions(), classified.samplePositions());
    }

    @Test
    void classifiesAColdCellWithTwoPrimaryRunoffContributors() {
        CellPos pos = new CellPos(10, 20);
        provider.defaultHeight = 190;
        Cell cell = cellWith(pos, 180, 0.1);
        cellWith(pos.relative(FlowDirection.NORTH), 181, 0.1);
        cellWith(pos.relative(FlowDirection.SOUTH), 182, 0.1);

        assertEquals(Feature.SNOWMELT, Feature.classifyTerrain(cell, classifier).feature());
    }

    @Test
    void classifyReplacesTheExistingFeature() {
        Cell original = cellWith(new CellPos(5, 5), 73, 0.1).withFeature(Feature.RUN);

        Cell classified = Feature.classifyTerrain(original, classifier);

        assertEquals(Feature.NONE, classified.feature());
    }

    @Test
    void classifyPicksTheFirstMatchingHandlerInDeclarationOrder() {
        Cell cell = cellWith(new CellPos(10, 20), 180, 0.5);

        assertTrue(Feature.SEEP.handler.classifyTerrain(cell, classifier));
        assertTrue(Feature.SPRING.handler.classifyTerrain(cell, classifier));
        assertEquals(Feature.SEEP, Feature.classifyTerrain(cell, classifier).feature());
    }

    @Test
    void classifyShortCircuitsOceanCellsBeforeAnyHandlerRuns() {
        Cell ocean = mock(Cell.class);
        Cell unclassified = new Cell(new CellPos(10, 20), Set.of());
        when(ocean.isOcean()).thenReturn(true);
        when(ocean.withFeature(Feature.NONE)).thenReturn(unclassified);

        assertEquals(unclassified, Feature.classifyTerrain(ocean, classifier));
        verify(ocean).isOcean();
        verify(ocean).withFeature(Feature.NONE);
        verifyNoMoreInteractions(ocean);
    }

    /**
     * Builds the cell through CellCache so its sample chunks are the ones production would assign
     * for this CellPos under the configured cellSize, then supplies samples for those chunks.
     */
    private Cell cellWith(CellPos pos, int height, double vegetation) {
        Cell cell = CellCache.get().getOrCompute(pos);
        for (ChunkPos chunk : cell.samplePositions()) {
            provider.putSample(chunk, new Sample(chunk, 0.5, height, false, 0.1, 0.1, -0.6, vegetation));
        }
        return CellCache.get().getOrComputeWithFlow(pos);
    }

    private static class TestSampleProvider implements ChunkFixture {
        private final Map<Long, Sample> samples = new HashMap<>();
        private int defaultHeight = 70;

        void putSample(ChunkPos pos, Sample sample) {
            samples.put(pos.toLong(), sample);
            SampleCache.get().put(pos, sample);
        }

        @Override
        public Sample sampleCore(ChunkPos pos) {
            Sample cached = samples.get(pos.toLong());
            if (cached != null) {
                return cached;
            }
            return new Sample(pos, 0.0, defaultHeight, false);
        }

        @Override
        public double sample(DensityField field, ChunkPos pos) {
            return 0.0;
        }
    }
}
