package org.sosly.rivertale.lithosphere;

import javax.annotation.Nullable;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.density.TerrainAccess;

public final class LithosphereTerrain {
    private static final ResourceKey<DensityFunction> FINAL = key("density/final_density");

    private LithosphereTerrain() {}

    private static ResourceKey<DensityFunction> key(String path) {
        return ResourceKey.create(Registries.DENSITY_FUNCTION, new ResourceLocation("lithosphere", path));
    }

    public static boolean matches(NoiseRouter router) {
        return router.finalDensity() instanceof DensityFunctions.HolderHolder reference && reference.function().is(FINAL);
    }

    @Nullable
    public static TerrainAccess open(ServerLevel level, NoiseBasedChunkGenerator generator) {
        Registry<DensityFunction> functions = level.registryAccess().registryOrThrow(Registries.DENSITY_FUNCTION);
        var mask = functions.getOptional(key("river_mask"));
        var slope = functions.getOptional(key("sloped_cheese"));
        var orogeny = functions.getOptional(key("orogeny"));
        if (mask.isEmpty() || mask.get().minValue() != 1 || mask.get().maxValue() != 1 || slope.isEmpty() || orogeny.isEmpty()) {
            RiverTale.LOGGER.warn("Lithosphere terrain does not match the supported 1.8.2 surface graph");
            return null;
        }
        RandomState random = level.getChunkSource().randomState();
        DensityFunction.Visitor seed = seed(random);
        int sea = generator.getSeaLevel();
        LithosphereSamples samples = new LithosphereSamples(random.router(), slope.get().mapAll(seed),
            orogeny.get().mapAll(seed), sea, level.getMinBuildHeight(), level.getMaxBuildHeight(),
            new LithosphereShore(generator, level, random));
        if (generator.getBiomeSource() instanceof NativeRiverBiomes biomes) {
            biomes.rivertaleRemoveNativeRivers();
        }
        return new TerrainAccess("Lithosphere", sea, samples, samples::isFrozen);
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
