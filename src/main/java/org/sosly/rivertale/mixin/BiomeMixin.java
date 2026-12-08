package org.sosly.rivertale.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.sosly.rivertale.world.RiverSurfaceFreeze;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Biome.class)
public abstract class BiomeMixin {
    @Inject(method = "shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z",
        at = @At("RETURN"), cancellable = true)
    private void rivertaleKeepGeneratedRiverWater(LevelReader level, BlockPos water, boolean mustBeAtEdge,
                                                 CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && RiverSurfaceFreeze.shouldSuppress(level, water)) {
            cir.setReturnValue(false);
        }
    }
}
