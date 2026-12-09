package org.sosly.rivertale.lithosphere;

import java.util.Optional;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.sosly.rivertale.core.Boundary;

final class LithosphereShore {
    private final NoiseBasedChunkGenerator generator;
    private final LevelHeightAccessor height;
    private final RandomState random;

    LithosphereShore(NoiseBasedChunkGenerator generator, LevelHeightAccessor height, RandomState random) {
        this.generator = generator;
        this.height = height;
        this.random = random;
    }

    Optional<BlockPos> find(Boundary shore, IntBinaryOperator estimate) {
        int sea = generator.getSeaLevel();
        BlockPos from = shore.land().getMiddleBlockPosition(sea);
        // The middle chunk's sample is among those that actually qualified the water cell.
        BlockPos to = new ChunkPos(shore.water().getMiddleBlockPosition(sea)).getMiddleBlockPosition(sea);
        int steps = Math.max(1, Math.max(Math.abs(from.getX() - to.getX()), Math.abs(from.getZ() - to.getZ())) / 4);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            int x = Mth.floor(Mth.lerp(t, from.getX(), to.getX()));
            int z = Mth.floor(Mth.lerp(t, from.getZ(), to.getZ()));
            if (estimate.applyAsInt(x, z) >= sea - 1) {
                continue;
            }
            NoiseColumn column = generator.getBaseColumn(x, z, height, random);
            for (int y = height.getMaxBuildHeight() - 1; y >= height.getMinBuildHeight(); y--) {
                var block = column.getBlock(y);
                if (block.isAir()) {
                    continue;
                }
                if (block.getFluidState().is(FluidTags.WATER)) {
                    return Optional.of(new BlockPos(x, y, z));
                }
                break;
            }
        }
        return Optional.empty();
    }
}
