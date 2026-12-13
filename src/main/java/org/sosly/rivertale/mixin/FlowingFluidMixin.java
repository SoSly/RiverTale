package org.sosly.rivertale.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.world.RiverChunkData;
import org.sosly.rivertale.world.RiverChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FlowingFluid.class)
public abstract class FlowingFluidMixin {
    @Shadow
    protected abstract void spread(Level level, BlockPos pos, FluidState state);

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void rivertalePreserveTaperLevel(Level level, BlockPos pos, FluidState state, CallbackInfo ci) {
        if (state.getType() == Fluids.FLOWING_WATER && RiverChunkStorage.waterAt(level, pos).tapers().matches(pos, state)) {
            spread(level, pos, state);
            ci.cancel();
        }
    }

    @Inject(method = "getFlow", at = @At("HEAD"), cancellable = true)
    private void rivertaleGeneratedCurrent(BlockGetter blocks, BlockPos pos, FluidState state, CallbackInfoReturnable<Vec3> cir) {
        if (state.getType() != Fluids.WATER && state.getType() != Fluids.FLOWING_WATER) {
            return;
        }
        RiverChunkData water = RiverChunkStorage.waterAt(blocks, pos);
        if (!state.isSource() && !water.tapers().matches(pos, state)) {
            return;
        }
        Vec3 current = water.currents().at(pos);
        if (current != null) {
            cir.setReturnValue(current);
        }
    }
}
