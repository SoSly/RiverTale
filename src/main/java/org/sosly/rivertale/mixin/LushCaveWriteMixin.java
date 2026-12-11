package org.sosly.rivertale.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.block.state.BlockState;
import org.sosly.rivertale.world.LushCaveDecoration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldGenRegion.class)
public abstract class LushCaveWriteMixin {
    @Inject(method = "setBlock", at = @At("HEAD"), cancellable = true)
    private void rivertaleConfineLushCaveWrites(BlockPos pos, BlockState state, int flags, int depth, CallbackInfoReturnable<Boolean> cir) {
        if (!LushCaveDecoration.permitsWrite(pos, state)) {
            cir.setReturnValue(false);
        }
    }
}
