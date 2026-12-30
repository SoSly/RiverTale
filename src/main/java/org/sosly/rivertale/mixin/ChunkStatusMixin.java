package org.sosly.rivertale.mixin;

import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkStep.Builder.class)
public abstract class ChunkStatusMixin {
    @Shadow @Final private ChunkStatus status;

    @Inject(method = "setTask", at = @At("HEAD"))
    private void rivertaleRequireAdjacentRiverShape(CallbackInfoReturnable<ChunkStep.Builder> callback) {
        // WorldGenRegion checks direct dependencies separately at each stage that reads neighboring water.
        if (status == ChunkStatus.SURFACE || status == ChunkStatus.CARVERS) {
            ((ChunkStep.Builder) (Object) this).addRequirement(ChunkStatus.NOISE, 1);
        }
    }
}
