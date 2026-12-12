package org.sosly.rivertale.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.levelgen.structure.structures.RuinedPortalPiece;
import org.sosly.rivertale.world.RiverStructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RuinedPortalPiece.class)
public abstract class RuinedPortalPieceMixin {
    @Inject(method = "canBlockBeReplacedByNetherrackOrMagma", at = @At("HEAD"), cancellable = true)
    private void rivertaleKeepPortalSpreadOutOfTheChannel(LevelAccessor level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (RiverStructurePlacement.isSurfaceWaterOrBed(level, pos)) {
            cir.setReturnValue(false);
        }
    }
}
