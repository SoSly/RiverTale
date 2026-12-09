package org.sosly.rivertale.lithosphere;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.config.SourceConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.density.Sample;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.metric.Store;
import org.sosly.rivertale.metric.Timer;

import static net.minecraft.world.level.biome.Biome.Precipitation.NONE;
import static net.minecraft.world.level.biome.Biome.Precipitation.RAIN;
import static net.minecraft.world.level.biome.Biome.Precipitation.SNOW;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class LithosphereWeatherTest {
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
    void riverLabelsFollowSurfacePrecipitationIncludingAltitude() {
        var biomes = VanillaRegistries.createLookup().lookupOrThrow(Registries.BIOME);
        var taiga = biomes.getOrThrow(Biomes.TAIGA).value();
        BlockPos high = new BlockPos(-3080, 251, -952);
        assertTrue(LithosphereTerrain.snowsAt(biomes.getOrThrow(Biomes.FROZEN_PEAKS).value(), high));
        assertTrue(LithosphereTerrain.snowsAt(taiga, high));
        assertFalse(LithosphereTerrain.snowsAt(taiga, new BlockPos(-3080, 65, -952)));
        assertFalse(LithosphereTerrain.snowsAt(biomes.getOrThrow(Biomes.DESERT).value(), high));
    }

    @Test
    void timesOnlyTheFirstLookupAndUsesSurfaceQuartAndPrecipitationAtSurfaceAir() {
        var resolver = mock(BiomeResolver.class);
        var sampler = mock(Climate.Sampler.class);
        var biome = mock(Biome.class);
        Sample sample = new Sample(new ChunkPos(-1, -2), 0.2, 251, false, -0.58, 1.9, -0.29, 0.3);
        when(resolver.getNoiseBiome(-2, 63, -6, sampler)).thenReturn(Holder.direct(biome));
        when(biome.getPrecipitationAt(new BlockPos(-8, 252, -24))).thenReturn(SNOW);
        var weather = new LithosphereWeather(resolver, sampler);
        var timer = new Timer();
        try (var metrics = mockStatic(Store.class)) {
            metrics.when(() -> Store.getTimer(LithosphereSamples.class, "surfaceBiome")).thenReturn(timer);
            assertTrue(weather.snowy(sample));
            assertFalse(weather.humidRain(sample));
            assertTrue(weather.snowy(sample));
            assertEquals(1, timer.count());
        }
        verify(resolver).getNoiseBiome(-2, 63, -6, sampler);
        verifyNoMoreInteractions(resolver);
    }

    @Test
    void requiresStrictSnowOrHumidRainMajorityAndRejectsOceanAndBasinSeeps() {
        var biome = mock(Biome.class);
        var precipitation = Map.of(0, SNOW, 1, SNOW, 2, SNOW, 3, RAIN, 4, RAIN, 5, RAIN, 6, RAIN, 7, NONE);
        when(biome.getPrecipitationAt(any())).thenAnswer(call -> precipitation.get(call.<BlockPos>getArgument(0).getX() >> 4));
        var weather = new LithosphereWeather((x, y, z, sampler) -> Holder.direct(biome), null);
        var terrain = new LithosphereSamples(null, null, null, 63, -64, 512, null, weather);
        SampleCache.init(terrain);
        for (int i = 0; i < 8; i++) {
            ChunkPos pos = new ChunkPos(i, 0);
            SampleCache.get().put(pos, new Sample(pos, 0.3, 251, false, 0.7, 1.9, 0.2, i == 6 ? Math.nextDown(0.3) : 0.3));
        }
        assertTrue(terrain.isSnowBearing(cell(0, 1, 2, 3, 7), SourceConfig.DEFAULT));
        assertFalse(terrain.isSnowBearing(cell(0, 1, 3, 4), SourceConfig.DEFAULT));
        assertTrue(terrain.isSeepTerrain(cell(1, 3, 4, 5, 7), SourceConfig.DEFAULT));
        assertFalse(terrain.isSeepTerrain(cell(0, 3, 4, 6, 7), SourceConfig.DEFAULT));
        for (boolean ocean : new boolean[]{true, false}) {
            ChunkPos pos = new ChunkPos(3, 0);
            SampleCache.get().put(pos, new Sample(pos, 0.3, 50, ocean, 0.7, 1.9, 0.2, 0.3));
            assertFalse(terrain.isSeepTerrain(cell(3), SourceConfig.DEFAULT));
        }
    }

    private static Cell cell(int... chunks) {
        Set<ChunkPos> positions = new LinkedHashSet<>();
        for (int chunk : chunks) {
            positions.add(new ChunkPos(chunk, 0));
        }
        return new Cell(new CellPos(0, 0), positions);
    }
}
