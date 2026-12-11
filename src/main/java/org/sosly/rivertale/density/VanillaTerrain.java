package org.sosly.rivertale.density;

import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouterData;

public final class VanillaTerrain {
    private VanillaTerrain() {}

    public static NoiseGeneratorSettings fillNativeChannels(ServerLevel level, ChunkGenerator generator, NoiseGeneratorSettings settings) {
        if (!matches(level, generator)) {
            return settings;
        }
        var functions = level.registryAccess().registryOrThrow(Registries.DENSITY_FUNCTION);
        var foldedRidges = functions.getOrThrow(NoiseRouterData.RIDGES_FOLDED);
        var riverFill = new VanillaRiverFill(foldedRidges, settings.noiseRouter().ridges());
        var router = settings.noiseRouter().mapAll(riverFill);
        return new NoiseGeneratorSettings(settings.noiseSettings(), settings.defaultBlock(), settings.defaultFluid(), router,
            settings.surfaceRule(), settings.spawnTarget(), settings.seaLevel(), settings.disableMobGeneration(),
            settings.aquifersEnabled(), settings.oreVeinsEnabled(), settings.useLegacyRandomSource());
    }

    @Nullable
    static TerrainAccess open(ServerLevel level, NoiseBasedChunkGenerator generator) {
        if (!matches(level, generator) || !(generator.getBiomeSource() instanceof NativeRiverBiomes biomes)) {
            return null;
        }
        var router = level.getChunkSource().randomState().router();
        int sea = generator.getSeaLevel();
        var height = new VanillaSurfaceHeight(router.finalDensity(), generator.generatorSettings().value().noiseSettings());
        var samples = new NoiseTerrainSamples(router, router.ridges(), sea, level.getMinBuildHeight(), level.getMaxBuildHeight(), height::estimate);
        biomes.rivertaleRemoveNativeRivers();
        return new TerrainAccess("Vanilla", sea, samples, (biome, surface) -> biome.getPrecipitationAt(surface) == Biome.Precipitation.SNOW);
    }

    private static boolean matches(ServerLevel level, ChunkGenerator generator) {
        return level.dimension().equals(Level.OVERWORLD) && generator instanceof NoiseBasedChunkGenerator noise
            && noise.generatorSettings().is(NoiseGeneratorSettings.OVERWORLD)
            && noise.generatorSettings().value().noiseRouter().depth() instanceof DensityFunctions.HolderHolder depth
            && depth.function().is(NoiseRouterData.DEPTH)
            && noise.getBiomeSource() instanceof MultiNoiseBiomeSource source
            && source.stable(MultiNoiseBiomeSourceParameterLists.OVERWORLD);
    }

    private static final class VanillaRiverFill implements DensityFunction.Visitor {
        private final DensityFunction foldedRidges;
        private final DensityFunction filledRidges;

        private VanillaRiverFill(DensityFunction foldedRidges, DensityFunction rawRidges) {
            // Spline shoulder at -0.4, with the original curve and slope restored at the end of vanilla's low slice.
            double bank = -0.4;
            double edge = -0.2;
            double lowSlice = 0.26666668;
            this.foldedRidges = foldedRidges.mapAll(function -> function);
            var distance = DensityFunctions.mul(DensityFunctions.add(this.foldedRidges, DensityFunctions.constant(1)),
                DensityFunctions.constant(1 / (edge + 1))).clamp(0, 1);
            var shoulder = DensityFunctions.add(DensityFunctions.constant(bank),
                DensityFunctions.mul(DensityFunctions.constant(edge - bank), distance.square().square()));
            this.filledRidges = DensityFunctions.rangeChoice(rawRidges, -lowSlice, lowSlice,
                DensityFunctions.max(this.foldedRidges, shoulder), this.foldedRidges);
        }

        @Override
        public DensityFunction apply(DensityFunction function) {
            return function.equals(foldedRidges) ? filledRidges : function;
        }
    }
}
