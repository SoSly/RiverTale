package org.sosly.rivertale.event;

import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.sosly.rivertale.world.RiverCurrentStorage;
import org.sosly.rivertale.world.RiverCurrents;

public final class RiverCurrentEvents {
    @SubscribeEvent
    public void loadChunk(ChunkDataEvent.Load event) {
        RiverCurrentStorage.set(event.getChunk(), RiverCurrents.read(event.getData()));
    }

    @SubscribeEvent
    public void saveChunk(ChunkDataEvent.Save event) {
        RiverCurrentStorage.get(event.getChunk()).write(event.getData());
    }
}
