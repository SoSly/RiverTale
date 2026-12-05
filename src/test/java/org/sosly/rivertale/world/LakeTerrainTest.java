package org.sosly.rivertale.world;

import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LakeTerrainTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void samplesTheSameSolidSurfaceAsTheGeneratorAcrossAChunk() {
        var registries = VanillaRegistries.createLookup();
        var settings = registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var biome = registries.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var generator = new NoiseBasedChunkGenerator(new FixedBiomeSource(biome), settings);
        var random = RandomState.create(settings.value(), registries.lookupOrThrow(Registries.NOISE), 42L);
        var height = LevelHeightAccessor.create(-64, 384);
        ChunkPos chunk = new ChunkPos(-114, -166);
        int[] surface = new LakeTerrain(random, settings.value(), height).apply(chunk);

        for (int x : new int[]{0, 3, 4, 8, 15}) {
            for (int z : new int[]{0, 3, 4, 8, 15}) {
                int expected = generator.getBaseHeight(chunk.getMinBlockX() + x, chunk.getMinBlockZ() + z,
                    Heightmap.Types.OCEAN_FLOOR_WG, height, random) - 1;
                assertEquals(expected, surface[x * 16 + z], "column " + x + "," + z);
            }
        }
    }
}
