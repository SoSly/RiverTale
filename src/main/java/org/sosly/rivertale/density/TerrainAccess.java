package org.sosly.rivertale.density;

import java.util.function.BiPredicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraftforge.fml.ModList;
import org.sosly.rivertale.lithosphere.LithosphereTerrain;

/** World-scoped inputs for the shared river planner. Heights are block Y, never density or first-air Y. */
public record TerrainAccess(String name, int seaLevel, SampleProvider samples, BiPredicate<Biome, BlockPos> frozenRiver) {
    @Nullable
    public static TerrainAccess select(ServerLevel level) {
        var generator = level.getChunkSource().getGenerator();
        if (generator instanceof NoiseBasedChunkGenerator noise && LithosphereTerrain.matches(noise.generatorSettings().value().noiseRouter())) {
            return LithosphereTerrain.open(level, noise);
        }
        if (ModList.get().isLoaded("reterraforged")) {
            var terrain = RtfSampleProvider.open(level);
            if (terrain != null) {
                return terrain;
            }
        }
        return generator instanceof NoiseBasedChunkGenerator noise ? VanillaTerrain.open(level, noise) : null;
    }
}
