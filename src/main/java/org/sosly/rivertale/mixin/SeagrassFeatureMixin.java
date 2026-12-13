package org.sosly.rivertale.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.SeagrassFeature;
import org.sosly.rivertale.world.RiverChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SeagrassFeature.class)
public abstract class SeagrassFeatureMixin {
    @Redirect(method = "place", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/WorldGenLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState rivertaleKeepTaperedWater(WorldGenLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.WATER) && RiverChunkStorage.waterAt(level, pos).tapers().matches(pos, state.getFluidState())) {
            return Blocks.AIR.defaultBlockState();
        }
        return state;
    }
}
