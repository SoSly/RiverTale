package org.sosly.rivertale.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.density.VanillaTerrain;
import org.sosly.rivertale.lithosphere.LithosphereTerrain;
import org.sosly.rivertale.lithosphere.SurfaceChannels;
import org.sosly.rivertale.world.RiverWorldGrid;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private ChunkGenerator generator;

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/world/level/levelgen/RandomState;"
        + "create(Lnet/minecraft/world/level/levelgen/NoiseGeneratorSettings;Lnet/minecraft/core/HolderGetter;J)"
        + "Lnet/minecraft/world/level/levelgen/RandomState;"), index = 0)
    private NoiseGeneratorSettings rivertaleFillNativeChannels(NoiseGeneratorSettings settings) {
        if (!level.dimension().equals(Level.OVERWORLD) || RiverWorldGrid.get(level.getServer().getWorldData()) == null) {
            return settings;
        }
        if (LithosphereTerrain.matches(settings.noiseRouter())) {
            return SurfaceChannels.fillNativeChannels(level, settings);
        }
        return VanillaTerrain.fillNativeChannels(level, generator, settings);
    }

    @Inject(
        method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkMap;write(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/CompoundTag;)V"
        ),
        cancellable = true
    )
    private void skipDiskWrite(ChunkAccess chunk, CallbackInfoReturnable<Boolean> cir) {
        if (CommonConfig.get().disableChunkSaving()) {
            cir.setReturnValue(true);
        }
    }
}
