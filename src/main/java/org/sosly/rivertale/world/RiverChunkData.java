package org.sosly.rivertale.world;

import net.minecraft.nbt.CompoundTag;

public record RiverChunkData(RiverCurrents currents, SurfaceTapers tapers, RiverAudioData audio) {
    public static final RiverChunkData EMPTY = new RiverChunkData(RiverCurrents.EMPTY, SurfaceTapers.EMPTY, RiverAudioData.EMPTY);

    public void write(CompoundTag tag) {
        currents.write(tag);
        tapers.write(tag);
        audio.write(tag);
    }

    public static RiverChunkData read(CompoundTag tag) {
        RiverCurrents currents = RiverCurrents.read(tag);
        SurfaceTapers tapers = SurfaceTapers.read(tag);
        RiverAudioData audio = RiverAudioData.read(tag);
        return currents == RiverCurrents.EMPTY && tapers == SurfaceTapers.EMPTY && audio == RiverAudioData.EMPTY
            ? EMPTY : new RiverChunkData(currents, tapers, audio);
    }
}
