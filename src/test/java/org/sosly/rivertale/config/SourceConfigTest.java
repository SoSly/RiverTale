package org.sosly.rivertale.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import java.util.List;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellCache;
import org.sosly.rivertale.cell.CellClassifier;
import org.sosly.rivertale.cell.feature.Crater;
import org.sosly.rivertale.cell.feature.Seep;
import org.sosly.rivertale.cell.feature.Snowmelt;
import org.sosly.rivertale.cell.feature.Spring;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.density.SampleProvider;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class SourceConfigTest {
    private final CellClassifier classifier = new CellClassifier(63, RandomSource.create(0).forkPositional());
    private CommonConfig original;
    private CommentedConfig data;
    private Cell cell;

    @BeforeEach
    void setUp() {
        original = CommonConfig.get();
        data = new TomlParser().parse("""
            [sources]
            snowmeltMinHeight = 210
            snowmeltMaxTemperature = -0.1
            springMinGrade = 0.25
            springMaxRidges = 0.7
            seepMinVegetation = 0.6
            seepMaxErosion = 0.15
            craterMinHeight = 140
            craterMinTemperature = 0.35
            craterChance = 0.25
            """);
        load();
        SampleCache.shutdown();
        SampleCache.init(mock(SampleProvider.class, CALLS_REAL_METHODS));
        cell = mock(Cell.class);
    }

    @AfterEach
    void tearDown() {
        SampleCache.shutdown();
        CommonConfig.Spec.SPEC.setConfig((CommentedConfig) null);
        CommonConfig.set(original);
    }

    @Test
    void snowmeltUsesConfiguredHeightAndTemperatureBoundaries() {
        Snowmelt handler = new Snowmelt();
        CellCache cellCache = mock(CellCache.class);
        CellPos center = new CellPos(0, 0);
        when(cell.pos()).thenReturn(center);
        Cell lowerLand = mock(Cell.class);
        when(cellCache.getOrCompute(any(CellPos.class))).thenReturn(lowerLand);
        for (FlowDirection direction : List.of(FlowDirection.NORTH, FlowDirection.SOUTH)) {
            Cell neighbor = mock(Cell.class);
            CellPos pos = center.relative(direction);
            when(neighbor.pos()).thenReturn(pos);
            when(neighbor.averageEstimatedTerrainHeight()).thenReturn(211);
            when(neighbor.averageTemperature()).thenReturn(-0.11);
            when(neighbor.flowDirections()).thenReturn(List.of(direction.opposite()));
            when(cellCache.getOrCompute(pos)).thenReturn(neighbor);
            when(cellCache.getOrComputeWithFlow(pos)).thenReturn(neighbor);
        }
        when(cell.averageEstimatedTerrainHeight()).thenReturn(210);
        when(cell.averageTemperature()).thenReturn(-0.11);
        try (MockedStatic<CellCache> cache = mockStatic(CellCache.class)) {
            cache.when(CellCache::get).thenReturn(cellCache);
            assertTrue(handler.classifyTerrain(cell, classifier));
            when(cell.averageEstimatedTerrainHeight()).thenReturn(209);
            assertFalse(handler.classifyTerrain(cell, classifier));
            when(cell.averageEstimatedTerrainHeight()).thenReturn(210);
            when(cell.averageTemperature()).thenReturn(-0.1);
            assertFalse(handler.classifyTerrain(cell, classifier));
        }
    }

    @Test
    void springsUseConfiguredGradeAndRidgesBoundaries() {
        Spring handler = new Spring();
        CellCache cellCache = mock(CellCache.class);
        Cell neighbor = mock(Cell.class);
        CellPos center = new CellPos(0, 0);
        when(cell.pos()).thenReturn(center);
        when(cell.flowDirections()).thenReturn(List.of(FlowDirection.EAST));
        when(cell.averageEstimatedTerrainHeight()).thenReturn(100);
        when(cell.averageRidges()).thenReturn(0.6);
        when(cellCache.getOrCompute(center.relative(FlowDirection.EAST))).thenReturn(neighbor);
        try (MockedStatic<CellCache> cache = mockStatic(CellCache.class)) {
            cache.when(CellCache::get).thenReturn(cellCache);
            int minimumDrop = CommonConfig.get().cellBlocks() / 4;
            when(neighbor.averageEstimatedTerrainHeight()).thenReturn(100 - minimumDrop + 1);
            assertFalse(handler.classifyTerrain(cell, classifier));
            when(neighbor.averageEstimatedTerrainHeight()).thenReturn(100 - minimumDrop);
            assertTrue(handler.classifyTerrain(cell, classifier));
            when(cell.averageRidges()).thenReturn(0.7);
            assertFalse(handler.classifyTerrain(cell, classifier));
        }
    }

    @Test
    void seepsUseConfiguredMoistureAndErosionBoundaries() {
        Seep handler = new Seep();
        when(cell.averageVegetation()).thenReturn(0.61);
        when(cell.averageErosion()).thenReturn(0.14);
        assertTrue(handler.classifyTerrain(cell, classifier));
        when(cell.averageVegetation()).thenReturn(0.6);
        assertFalse(handler.classifyTerrain(cell, classifier));
        when(cell.averageVegetation()).thenReturn(0.61);
        when(cell.averageErosion()).thenReturn(0.15);
        assertFalse(handler.classifyTerrain(cell, classifier));
    }

    @Test
    void cratersUseConfiguredEligibilityAndProbabilityAgainstTheSameRandomDraw() {
        Crater handler = new Crater();
        PositionalRandomFactory factory = mock(PositionalRandomFactory.class);
        RandomSource random = mock(RandomSource.class);
        when(factory.at(anyInt(), anyInt(), anyInt())).thenReturn(random);
        when(random.nextFloat()).thenReturn(0.24f);
        when(cell.pos()).thenReturn(new CellPos(3, 3));
        when(cell.averageEstimatedTerrainHeight()).thenReturn(140);
        when(cell.averageTemperature()).thenReturn(0.35);
        CellClassifier craterClassifier = new CellClassifier(63, factory);
        assertTrue(handler.classifyTerrain(cell, craterClassifier));
        when(cell.averageEstimatedTerrainHeight()).thenReturn(139);
        assertFalse(handler.classifyTerrain(cell, craterClassifier));
        when(cell.averageEstimatedTerrainHeight()).thenReturn(140);
        when(cell.averageTemperature()).thenReturn(0.34);
        assertFalse(handler.classifyTerrain(cell, craterClassifier));
        when(cell.averageTemperature()).thenReturn(0.35);
        when(random.nextFloat()).thenReturn(0.25f);
        assertFalse(handler.classifyTerrain(cell, craterClassifier));
        data.set("sources.craterChance", 0.26);
        load();
        assertTrue(handler.classifyTerrain(cell, craterClassifier));
        data.set("sources.craterChance", 0.0);
        load();
        assertFalse(handler.classifyTerrain(cell, craterClassifier));
        data.set("sources.craterChance", 1.0);
        load();
        assertTrue(handler.classifyTerrain(cell, craterClassifier));
    }

    private void load() {
        CommonConfig.Spec.SPEC.setConfig(data);
        CommonConfig.Spec.load();
    }
}
