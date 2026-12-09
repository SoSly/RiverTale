package org.sosly.rivertale.world;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

public record RiverBiomes(Holder<Biome> river, Holder<Biome> frozenRiver, Predicate<BlockPos> frozen) {

    Holder<Biome> at(BlockPos pos) {
        return frozen.test(pos) ? frozenRiver : river;
    }
}
