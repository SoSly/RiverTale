package org.sosly.rivertale.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions.HolderHolder;
import org.sosly.rivertale.lithosphere.SurfaceChannels.ChannelFill;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HolderHolder.class)
public abstract class DensityHolderMixin {
    @Shadow @Final private Holder<DensityFunction> function;

    @Inject(method = "mapAll", at = @At("HEAD"), cancellable = true)
    private void rivertaleFillLithosphereChannels(DensityFunction.Visitor visitor, CallbackInfoReturnable<DensityFunction> callback) {
        if (visitor instanceof ChannelFill fill && fill.replaces(function)) {
            callback.setReturnValue(new HolderHolder(Holder.direct(fill.filled())).mapAll(visitor));
        }
    }
}
