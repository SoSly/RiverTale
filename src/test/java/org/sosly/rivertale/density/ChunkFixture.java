package org.sosly.rivertale.density;

import net.minecraft.world.level.ChunkPos;

/** Test terrain authored as one flat height per chunk. */
public interface ChunkFixture extends SampleProvider {
    @Override
    default int estimatedHeight(int x, int z) {
        return sampleCore(new ChunkPos(x >> 4, z >> 4)).terrainHeight();
    }
}
