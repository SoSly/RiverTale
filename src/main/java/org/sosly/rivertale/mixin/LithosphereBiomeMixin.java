package org.sosly.rivertale.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import org.sosly.rivertale.lithosphere.NativeRiverBiomes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiNoiseBiomeSource.class)
public abstract class LithosphereBiomeMixin implements NativeRiverBiomes {
    @Unique
    private volatile Climate.ParameterList<Holder<Biome>> rivertaleLandBiomes;

    @Shadow
    protected abstract Climate.ParameterList<Holder<Biome>> parameters();

    @Override
    public void rivertaleRemoveNativeRivers() {
        rivertaleLandBiomes = new Climate.ParameterList<>(parameters().values().stream()
            .filter(entry -> !entry.getSecond().is(Biomes.RIVER) && !entry.getSecond().is(Biomes.FROZEN_RIVER)).toList());
    }

    @Inject(method = "getNoiseBiome(Lnet/minecraft/world/level/biome/Climate$TargetPoint;)Lnet/minecraft/core/Holder;",
        at = @At("RETURN"), cancellable = true)
    private void rivertaleLithosphereBiome(Climate.TargetPoint point, CallbackInfoReturnable<Holder<Biome>> callback) {
        if (rivertaleLandBiomes != null && (callback.getReturnValue().is(Biomes.RIVER) || callback.getReturnValue().is(Biomes.FROZEN_RIVER))) {
            callback.setReturnValue(rivertaleLandBiomes.findValue(point));
        }
    }
}
