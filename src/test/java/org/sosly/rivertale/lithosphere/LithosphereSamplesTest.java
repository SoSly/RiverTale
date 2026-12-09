package org.sosly.rivertale.lithosphere;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.density.Sample;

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

    @Test
    void usesTheSuppressedSurfaceAtBlockResolutionAndNativeClimateInsteadOfBiomeRiverRidges() {
        NoiseRouter router = mock(NoiseRouter.class);
        when(router.erosion()).thenReturn(DensityFunctions.constant(0.1));
        when(router.continents()).thenReturn(DensityFunctions.constant(0.2));
        when(router.temperature()).thenReturn(DensityFunctions.constant(-0.6));
        when(router.vegetation()).thenReturn(DensityFunctions.constant(0.8));
        DensityFunction slope = mock(DensityFunction.class);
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
        assertTrue(terrain.isFrozen(BlockPos.ZERO));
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
        Sample lake = wet.sampleCore(new ChunkPos(0, 0));
        assertFalse(lake.isOcean());
        assertTrue(wet.isInlandWater(lake, 63));
    }
}
