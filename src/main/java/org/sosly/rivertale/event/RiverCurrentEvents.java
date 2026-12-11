package org.sosly.rivertale.event;

import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.sosly.rivertale.world.CaveBankTerrain;
import org.sosly.rivertale.world.LushCaveFootprint;
import org.sosly.rivertale.world.RiverCarverProtection;
import org.sosly.rivertale.world.RiverCurrentStorage;
import org.sosly.rivertale.world.RiverCurrents;

public final class RiverCurrentEvents {
    @SubscribeEvent
    public void loadChunk(ChunkDataEvent.Load event) {
        RiverCurrentStorage.set(event.getChunk(), RiverCurrents.read(event.getData()));
        RiverCarverProtection.load(event.getChunk(), event.getData());
        CaveBankTerrain.load(event.getChunk(), event.getData());
        LushCaveFootprint.load(event.getChunk(), event.getData());
    }

    @SubscribeEvent
    public void saveChunk(ChunkDataEvent.Save event) {
        RiverCurrentStorage.get(event.getChunk()).write(event.getData());
        CaveBankTerrain terrain = CaveBankTerrain.get(event.getChunk());
        if (terrain != null) {
            terrain.write(event.getData());
        }
        LushCaveFootprint cave = LushCaveFootprint.get(event.getChunk());
        if (cave != null && !event.getChunk().getStatus().isOrAfter(ChunkStatus.FEATURES)) {
            cave.write(event.getData());
        }
        if (!event.getChunk().getStatus().isOrAfter(ChunkStatus.CARVERS)) {
            RiverCarverProtection.get(event.getChunk()).write(event.getData());
        }
    }
}
