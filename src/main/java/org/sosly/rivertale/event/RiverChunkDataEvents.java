package org.sosly.rivertale.event;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.sosly.rivertale.world.CaveBankTerrain;
import org.sosly.rivertale.world.LushCaveFootprint;
import org.sosly.rivertale.world.RiverCarverProtection;
import org.sosly.rivertale.world.RiverChunkData;
import org.sosly.rivertale.world.RiverChunkStorage;

public final class RiverChunkDataEvents {
    public static void loadChunk(ChunkAccess chunk, CompoundTag data) {
        RiverChunkStorage.set(chunk, RiverChunkData.read(data));
        RiverCarverProtection.load(chunk, data);
        CaveBankTerrain.load(chunk, data);
        LushCaveFootprint.load(chunk, data);
    }

    public static void saveChunk(ChunkAccess chunk, CompoundTag data) {
        RiverChunkStorage.get(chunk).write(data);
        CaveBankTerrain terrain = CaveBankTerrain.get(chunk);
        if (terrain != null) {
            terrain.write(data);
        }
        LushCaveFootprint cave = LushCaveFootprint.get(chunk);
        if (cave != null && !chunk.getPersistedStatus().isOrAfter(ChunkStatus.FEATURES)) {
            cave.write(data);
        }
        if (!chunk.getPersistedStatus().isOrAfter(ChunkStatus.CARVERS)) {
            RiverCarverProtection.get(chunk).write(data);
        }
    }
}
