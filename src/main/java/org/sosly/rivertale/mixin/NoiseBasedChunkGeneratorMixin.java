package org.sosly.rivertale.mixin;

import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraftforge.fml.loading.FMLLoader;
import org.sosly.rivertale.world.RiverCarverProtection;
import org.sosly.rivertale.world.RiverChunkStorage;
import org.sosly.rivertale.world.RiverCurrents;
import org.sosly.rivertale.world.RiverShaping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseBasedChunkGeneratorMixin {
    @Shadow
    public abstract Holder<NoiseGeneratorSettings> generatorSettings();

    @Inject(method = "buildSurface(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;"
        + "Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V", at = @At("HEAD"))
    private void rivertaleSealBanks(WorldGenRegion level, StructureManager structures, RandomState random, ChunkAccess chunk, CallbackInfo ci) {
        if (RiverShaping.isActive(random)) {
            RiverCarverProtection.prepareBanks(chunk, pos -> level.getChunk(pos.x, pos.z, ChunkStatus.NOISE, true),
                generatorSettings().value().defaultBlock());
        }
    }

    @Inject(method = "applyCarvers", at = @At("HEAD"))
    private void rivertaleProtectRiver(WorldGenRegion level, long seed, RandomState random, BiomeManager biomes,
                                       StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step, CallbackInfo ci) {
        if (!RiverShaping.isActive(random) || !(chunk instanceof ProtoChunk proto)) {
            return;
        }
        CarvingMask mask = proto.getOrCreateCarvingMask(step);
        CarvingMask.Mask additional = ((CarvingMaskAccessor) mask).rivertaleGetAdditionalMask();
        mask.setAdditionalMask(RiverCarverProtection.get(chunk).combine(chunk, pos -> rivertaleNeighborWater(level, pos), additional));
    }

    @Inject(method = "applyCarvers", at = @At("RETURN"))
    private void rivertaleRestoreCarvingMask(WorldGenRegion level, long seed, RandomState random, BiomeManager biomes,
                                            StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step, CallbackInfo ci) {
        if (!(chunk instanceof ProtoChunk proto)) {
            return;
        }
        CarvingMask mask = proto.getCarvingMask(step);
        if (mask != null && ((CarvingMaskAccessor) mask).rivertaleGetAdditionalMask() instanceof RiverCarverProtection.Mask protection) {
            mask.setAdditionalMask(protection.previous());
        }
    }

    @Unique
    private static RiverCurrents rivertaleNeighborWater(WorldGenRegion level, ChunkPos pos) {
        return RiverChunkStorage.currents(level.getChunk(pos.x, pos.z, ChunkStatus.NOISE, true));
    }

    @Inject(
        method = "spawnOriginalMobs",
        at = @At("HEAD"),
        cancellable = true
    )
    private void skipInitialMobSpawnsInDevMode(WorldGenRegion level, CallbackInfo ci) {
        if (!FMLLoader.isProduction()) {
            ci.cancel();
        }
    }
}
