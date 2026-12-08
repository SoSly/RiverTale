package org.sosly.rivertale.mixin;

import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import org.sosly.rivertale.world.CaveBankTerrain;
import org.sosly.rivertale.world.RiverCurrentStorage;
import org.sosly.rivertale.world.RiverCurrents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunk.class)
public abstract class LevelChunkCurrentMixin {
    @Inject(method = "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ProtoChunk;Lnet/minecraft/world/level/chunk/LevelChunk$PostLoadProcessor;)V",
        at = @At("RETURN"))
    private void rivertalePromoteCurrent(ServerLevel level, ProtoChunk proto, LevelChunk.PostLoadProcessor postLoad, CallbackInfo ci) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        RiverCurrentStorage.set(chunk, RiverCurrentStorage.get(proto));
        CaveBankTerrain.set(chunk, CaveBankTerrain.get(proto));
    }

    @Inject(method = "replaceWithPacketData", at = @At("RETURN"))
    private void rivertaleReceiveCurrent(FriendlyByteBuf buffer, CompoundTag tag,
                                         Consumer<ClientboundLevelChunkPacketData.BlockEntityTagOutput> blockEntities, CallbackInfo ci) {
        RiverCurrentStorage.set((LevelChunk) (Object) this, RiverCurrents.read(tag));
    }
}
