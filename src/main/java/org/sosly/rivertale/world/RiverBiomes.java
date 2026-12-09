package org.sosly.rivertale.world;

import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

public record RiverBiomes(Holder<Biome> river, Holder<Biome> frozenRiver, BiPredicate<Biome, BlockPos> frozen) {

    Holder<Biome> at(Biome original, BlockPos surface) {
        return frozen.test(original, surface) ? frozenRiver : river;
    }
}
