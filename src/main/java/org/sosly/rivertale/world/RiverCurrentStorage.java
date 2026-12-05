package org.sosly.rivertale.world;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ImposterProtoChunk;

public interface RiverCurrentStorage {
    RiverCurrents rivertaleGetCurrents();

    void rivertaleSetCurrents(RiverCurrents currents);

    static RiverCurrents get(@Nullable ChunkAccess chunk) {
        if (chunk instanceof ImposterProtoChunk proxy) {
            chunk = proxy.getWrapped();
        }
        return chunk instanceof RiverCurrentStorage storage ? storage.rivertaleGetCurrents() : RiverCurrents.EMPTY;
    }

    static void set(ChunkAccess chunk, RiverCurrents currents) {
        if (chunk instanceof ImposterProtoChunk proxy) {
            chunk = proxy.getWrapped();
        }
        if (chunk instanceof RiverCurrentStorage storage) {
            storage.rivertaleSetCurrents(currents);
        }
    }

    static RiverCurrents waterAt(BlockGetter blocks, BlockPos pos) {
        if (blocks instanceof Level level) {
            return get(level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ())));
        }
        if (blocks instanceof RiverCurrentView view) {
            return view.rivertaleWaterAt(pos);
        }
        if (blocks instanceof WorldGenRegion region) {
            return get(region.getChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()),
                ChunkStatus.NOISE, false));
        }
        return RiverCurrents.EMPTY;
    }
}
