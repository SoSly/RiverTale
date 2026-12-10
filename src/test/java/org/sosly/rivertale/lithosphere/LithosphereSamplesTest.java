package org.sosly.rivertale.lithosphere;

import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.config.SourceConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.density.Sample;
import org.sosly.rivertale.density.SampleCache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LithosphereSamplesTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void clear() {
        SampleCache.shutdown();
    }

    @Test
    void usesTheSuppressedSurfaceAtBlockResolutionAndNativeClimateInsteadOfBiomeRiverRidges() {
        NoiseRouter router = mock(NoiseRouter.class);
        when(router.erosion()).thenReturn(DensityFunctions.constant(0.1));
        when(router.continents()).thenReturn(DensityFunctions.constant(0.2));
        when(router.temperature()).thenReturn(DensityFunctions.constant(-0.6));
        when(router.vegetation()).thenReturn(DensityFunctions.constant(0.8));
        DensityFunction slope = mock(DensityFunction.class);
        when(slope.mapAll(any())).thenAnswer(call -> call.<DensityFunction.Visitor>getArgument(0).apply(slope));
        when(slope.compute(any())).thenAnswer(call -> {
            DensityFunction.FunctionContext point = call.getArgument(0);
            return (point.blockX() + point.blockZ() + 100.5 - point.blockY()) / 144.0;
        });
        LithosphereSamples terrain = new LithosphereSamples(router, slope, DensityFunctions.constant(0.25), 63, -64, 512, null);
        assertEquals(96, terrain.estimatedHeight(-1, -3));
        assertEquals(97, terrain.estimatedHeight(-1, -2));
        Sample sample = terrain.sampleCore(new ChunkPos(-1, -1));
        assertEquals(84, sample.terrainHeight());
        assertFalse(sample.isOcean());
        assertEquals(0.25, sample.ridges());
        assertEquals(0.1, sample.erosion());
        assertEquals(0.8, sample.vegetation());
    }

    @Test
    void separatesDrySeaLevelGroundFromInlandStandingWaterAndOcean() {
        NoiseRouter router = mock(NoiseRouter.class);
        var zero = DensityFunctions.zero();
        when(router.continents()).thenReturn(DensityFunctions.constant(-0.2));
        when(router.temperature()).thenReturn(zero);
        when(router.erosion()).thenReturn(zero);
        when(router.vegetation()).thenReturn(zero);
        LithosphereSamples coast = new LithosphereSamples(router, zero, zero, 63, -64, 512, null);
        Sample dry = coast.sampleCore(new ChunkPos(0, 0));
        assertEquals(62, dry.terrainHeight());
        assertFalse(dry.isOcean());
        assertFalse(coast.isInlandWater(dry, 63));
        LithosphereSamples wet = new LithosphereSamples(router, DensityFunctions.constant(-0.1), zero, 63, -64, 512, null);
        Sample sea = wet.sampleCore(new ChunkPos(0, 0));
        assertTrue(sea.isOcean());
        assertFalse(wet.isInlandWater(sea, 63));
        when(router.continents()).thenReturn(DensityFunctions.constant(0.3));
        LithosphereSamples inland = new LithosphereSamples(router, DensityFunctions.constant(-0.1), zero, 63, -64, 512, null);
        Sample lake = inland.sampleCore(new ChunkPos(0, 0));
        assertFalse(lake.isOcean());
        assertTrue(inland.isInlandWater(lake, 63));
    }

    @Test
    void snowmeltUsesFixedStrictCutoffAfterCoolingAboveSurfaceAirY80() {
        var terrain = initCachedTerrain();
        var config = new SourceConfig(80, 0.0, 0.125, 0.5, 0.4, 0.3, 100, 0.2, 0.05);

        assertTrue(terrain.isSnowBearing(cell(sample(0, 70, Math.nextDown(-0.5))), config));
        assertFalse(terrain.isSnowBearing(cell(sample(1, 79, -0.5)), config));
        assertTrue(terrain.isSnowBearing(cell(sample(2, 80, -0.5)), config));
        assertFalse(terrain.isSnowBearing(cell(sample(3, 119, -0.45)), config));
        assertTrue(terrain.isSnowBearing(cell(sample(4, 120, -0.45)), config));
    }

    @Test
    void snowmeltRequiresStrictSampleMajority() {
        var terrain = initCachedTerrain();
        ChunkPos cold = sample(0, 100, -1.0);
        ChunkPos cooledA = sample(1, 100, -0.49);
        ChunkPos cooledB = sample(2, 100, -0.48);
        ChunkPos warmA = sample(3, 100, 0.0);
        ChunkPos warmB = sample(4, 100, 0.0);

        assertTrue(terrain.isSnowBearing(cell(cold, cooledA, cooledB, warmA, warmB), SourceConfig.DEFAULT));
        assertFalse(terrain.isSnowBearing(cell(cold, cooledA, warmA, warmB), SourceConfig.DEFAULT));
    }

    @Test
    void seepUsesTheSameStrictTemperatureBoundaryAfterCooling() {
        var terrain = initCachedTerrain();
        var config = SourceConfig.DEFAULT;

        assertTrue(terrain.isSeepTerrain(cell(sample(0, 79, Math.nextUp(-0.5))), config));
        assertFalse(terrain.isSeepTerrain(cell(sample(1, 79, -0.5)), config));
        assertFalse(terrain.isSeepTerrain(cell(sample(2, 70, Math.nextDown(-0.5))), config));
        assertTrue(terrain.isSeepTerrain(cell(sample(3, 118, -0.45)), config));
        assertFalse(terrain.isSeepTerrain(cell(sample(4, 119, -0.45)), config));
        assertFalse(terrain.isSeepTerrain(cell(sample(5, 120, -0.45)), config));
    }

    @Test
    void seepIncludesExactlyPointThreeVegetation() {
        var terrain = initCachedTerrain();
        var config = SourceConfig.DEFAULT;

        assertTrue(terrain.isSeepTerrain(cell(sample(0, 100, 0.0, 0.3, false)), config));
        assertFalse(terrain.isSeepTerrain(cell(sample(1, 100, 0.0, Math.nextDown(0.3), false)), config));
    }

    @Test
    void seepRequiresStrictMajorityOfSamplesMeetingBothThresholds() {
        var terrain = initCachedTerrain();
        var config = SourceConfig.DEFAULT;
        ChunkPos warmA = sample(0, 100, 0.0);
        ChunkPos warmB = sample(1, 100, 0.0);
        ChunkPos warmC = sample(2, 100, 0.0);
        ChunkPos cold = sample(3, 100, -0.49);
        ChunkPos dry = sample(4, 100, 0.0, 0.2, false);
        ChunkPos cutoff = sample(5, 119, -0.45);

        assertTrue(terrain.isSeepTerrain(cell(warmA, warmB, warmC, cold, dry), config));
        assertFalse(terrain.isSeepTerrain(cell(warmA, warmB, cutoff, cold, dry), config));
        assertFalse(terrain.isSeepTerrain(cell(warmA, warmB, cold, dry), config));
    }

    @Test
    void seepExcludesOceanAndBasinEvenWithQualifyingSamples() {
        var terrain = initCachedTerrain();
        var config = SourceConfig.DEFAULT;

        assertFalse(terrain.isSeepTerrain(cell(sample(0, 50, 0.0, 0.3, true)), config));
        assertFalse(terrain.isSeepTerrain(cell(sample(1, 50, 0.0)), config));
    }

    private static LithosphereSamples initCachedTerrain() {
        DensityFunction zero = DensityFunctions.zero();
        NoiseRouter router = new NoiseRouter(zero, zero, zero, zero, zero, zero, zero, zero, zero, zero, zero, zero, zero, zero, zero);
        var terrain = new LithosphereSamples(router, zero, zero, 63, -64, 512, null);
        SampleCache.init(terrain);
        return terrain;
    }

    private static ChunkPos sample(int chunk, int height, double temperature) {
        return sample(chunk, height, temperature, 0.3, false);
    }

    private static ChunkPos sample(int chunk, int height, double temperature, double vegetation, boolean ocean) {
        ChunkPos pos = new ChunkPos(chunk, 0);
        SampleCache.get().put(pos, new Sample(pos, 0.3, height, ocean, 0.7, 1.9, temperature, vegetation));
        return pos;
    }

    private static Cell cell(ChunkPos... positions) {
        return new Cell(new CellPos(0, 0), Set.of(positions));
    }
}
