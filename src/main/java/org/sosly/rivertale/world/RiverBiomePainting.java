package org.sosly.rivertale.world;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainer;

record RiverBiomePainting(ChunkAccess chunk, Holder<Biome> river) {
    void paint(int x, int z, int minY, int maxY) {
        int bottom = Math.max(minY, chunk.getMinBuildHeight());
        int top = Math.min(maxY, chunk.getMaxBuildHeight() - 1);
        if (bottom > top) {
            return;
        }
        int start = QuartPos.fromBlock(bottom);
        int end = QuartPos.fromBlock(top);
        int quartX = QuartPos.fromBlock(x);
        int quartZ = QuartPos.fromBlock(z);
        for (int y = start; y <= end; y++) {
            int sectionIndex = chunk.getSectionIndex(QuartPos.toBlock(y));
            if (chunk.getSection(sectionIndex).getBiomes() instanceof PalettedContainer<Holder<Biome>> biomes
                && !biomes.get(quartX, y & 3, quartZ).equals(river)) {
                biomes.set(quartX, y & 3, quartZ, river);
            }
        }
    }
}
