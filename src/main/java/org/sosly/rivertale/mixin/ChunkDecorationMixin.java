package org.sosly.rivertale.mixin;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.sosly.rivertale.world.LushCaveDecoration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkGenerator.class)
public abstract class ChunkDecorationMixin {
    @Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
    private void rivertaleDecorateLushCaves(WorldGenLevel level, ChunkAccess chunk, StructureManager structures, CallbackInfo ci) {
        if (level instanceof WorldGenRegion region) {
            LushCaveDecoration.apply(region, chunk, (ChunkGenerator) (Object) this);
        }
    }
}
