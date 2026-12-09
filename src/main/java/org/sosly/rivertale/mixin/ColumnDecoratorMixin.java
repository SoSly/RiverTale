package org.sosly.rivertale.mixin;

import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import raccoonman.reterraforged.world.worldgen.feature.ColumnDecorator;

@Mixin(ColumnDecorator.class)
public abstract class ColumnDecoratorMixin {
    @Redirect(method = "replaceSolid", remap = false, at = @At(value = "INVOKE", remap = true,
        target = "Lnet/minecraft/world/level/block/state/BlockState;isAir()Z"))
    private static boolean rivertalePreserveAirAndWater(BlockState state) {
        return state.isAir() || state.getFluidState().is(FluidTags.WATER);
    }
}
