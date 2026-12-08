package org.sosly.rivertale.world;

import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

public record RiverBiomes(Holder<Biome> river, Holder<Biome> frozenRiver, ToDoubleFunction<BlockPos> temperature) {
    private static final double FROZEN_RIVER_MAX_TEMPERATURE = -0.5;

    Holder<Biome> at(BlockPos pos) {
        return temperature.applyAsDouble(pos) <= FROZEN_RIVER_MAX_TEMPERATURE ? frozenRiver : river;
    }
}
