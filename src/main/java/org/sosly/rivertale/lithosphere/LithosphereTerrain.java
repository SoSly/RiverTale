package org.sosly.rivertale.lithosphere;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.density.NativeRiverBiomes;
import org.sosly.rivertale.density.NoiseTerrainSamples;
import org.sosly.rivertale.density.TerrainAccess;

public final class LithosphereTerrain {
    public static final ResourceKey<DensityFunction> RIVER_VALLEYS = key("river_valleys");
    private static final ResourceKey<DensityFunction> FINAL = key("density/final_density");
    private static final double BLOCKS_PER_DENSITY = 144; // sloped_cheese: 4 density units over 576 blocks

    private LithosphereTerrain() {}

    private static ResourceKey<DensityFunction> key(String path) {
        return ResourceKey.create(Registries.DENSITY_FUNCTION, ResourceLocation.fromNamespaceAndPath("lithosphere", path));
    }

    public static boolean matches(NoiseRouter router) {
        return router.finalDensity() instanceof DensityFunctions.HolderHolder reference && reference.function().is(FINAL);
    }

    @Nullable
    public static TerrainAccess open(ServerLevel level, NoiseBasedChunkGenerator generator) {
        Registry<DensityFunction> functions = level.registryAccess().registryOrThrow(Registries.DENSITY_FUNCTION);
        var valleys = functions.getOptional(RIVER_VALLEYS);
        var slope = functions.getOptional(key("sloped_cheese"));
        var orogeny = functions.getOptional(key("orogeny"));
        if (valleys.isEmpty() || slope.isEmpty() || orogeny.isEmpty()) {
            RiverTale.LOGGER.warn("Lithosphere terrain does not match the supported 1.8.2 surface graph");
            return null;
        }
        RandomState random = level.getChunkSource().randomState();
        DensityFunction.Visitor seed = seed(random);
        int sea = generator.getSeaLevel();
        var filledSlope = SurfaceChannels.fillNativeChannels(level, slope.get());
        var samples = NoiseTerrainSamples.fromSlope(random.router(), filledSlope.mapAll(seed),
            orogeny.get().mapAll(seed), sea, level.getMinBuildHeight(), level.getMaxBuildHeight(), BLOCKS_PER_DENSITY);
        if (generator.getBiomeSource() instanceof NativeRiverBiomes biomes) {
            biomes.rivertaleRemoveNativeRivers();
        }
        return new TerrainAccess("Lithosphere", sea, samples, LithosphereTerrain::snowsAt);
    }

    static boolean snowsAt(Biome biome, BlockPos waterSurface) {
        return biome.getPrecipitationAt(waterSurface) == Biome.Precipitation.SNOW;
    }

    static DensityFunction.Visitor seed(RandomState random) {
        return new DensityFunction.Visitor() {
            @Override
            public DensityFunction apply(DensityFunction function) {
                return function;
            }

            @Override
            public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder holder) {
                return new DensityFunction.NoiseHolder(holder.noiseData(), random.getOrCreateNoise(holder.noiseData().unwrapKey().orElseThrow()));
            }
        };
    }
}
