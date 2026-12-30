package org.sosly.rivertale.world;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.ImposterProtoChunk;

public interface RiverChunkStorage {
    RiverChunkData rivertaleGetRiverData();

    void rivertaleSetRiverData(RiverChunkData data);

    static RiverChunkData get(@Nullable ChunkAccess chunk) {
        if (chunk instanceof ImposterProtoChunk proxy) {
            chunk = proxy.getWrapped();
        }
        return chunk instanceof RiverChunkStorage storage ? storage.rivertaleGetRiverData() : RiverChunkData.EMPTY;
    }

    static RiverCurrents currents(@Nullable ChunkAccess chunk) {
        return get(chunk).currents();
    }

    static void set(ChunkAccess chunk, RiverChunkData data) {
        if (chunk instanceof ImposterProtoChunk proxy) {
            chunk = proxy.getWrapped();
        }
        if (chunk instanceof RiverChunkStorage storage) {
            storage.rivertaleSetRiverData(data);
        }
    }

    static RiverChunkData waterAt(BlockGetter blocks, BlockPos pos) {
        if (blocks instanceof Level level) {
            return get(level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ())));
        }
        if (blocks instanceof RiverChunkView view) {
            return view.rivertaleWaterAt(pos);
        }
        if (blocks instanceof WorldGenRegion region) {
            return get(region.getChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()),
                ChunkStatus.NOISE, false));
        }
        return RiverChunkData.EMPTY;
    }
}
