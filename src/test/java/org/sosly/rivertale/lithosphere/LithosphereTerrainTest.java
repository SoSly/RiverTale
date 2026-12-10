package org.sosly.rivertale.lithosphere;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biomes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LithosphereTerrainTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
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
}
