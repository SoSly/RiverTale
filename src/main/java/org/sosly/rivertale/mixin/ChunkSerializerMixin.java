package org.sosly.rivertale.mixin;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.sosly.rivertale.event.RiverChunkDataEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkSerializer.class)
public abstract class ChunkSerializerMixin {
    @Inject(method = "read", at = @At("RETURN"))
    private static void rivertaleLoad(ServerLevel level, PoiManager poi, RegionStorageInfo storage, ChunkPos pos,
                                      CompoundTag data, CallbackInfoReturnable<ProtoChunk> result) {
        ProtoChunk chunk = result.getReturnValue();
        RiverChunkDataEvents.loadChunk(chunk instanceof ImposterProtoChunk proxy ? proxy.getWrapped() : chunk, data);
    }

    @Inject(method = "write", at = @At("RETURN"))
    private static void rivertaleSave(ServerLevel level, ChunkAccess chunk, CallbackInfoReturnable<CompoundTag> result) {
        RiverChunkDataEvents.saveChunk(chunk, result.getReturnValue());
    }
}
