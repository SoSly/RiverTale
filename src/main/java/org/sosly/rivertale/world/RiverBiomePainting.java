package org.sosly.rivertale.world;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainer;

final class RiverBiomePainting {
    private final ChunkAccess chunk;
    private final ChunkPos pos;
    private final RiverBiomes palette;
    private final Map<Integer, Holder<Biome>> biomesByQuart = new HashMap<>();

    RiverBiomePainting(ChunkAccess chunk, ChunkPos pos, RiverBiomes palette) {
        this.chunk = chunk;
        this.pos = pos;
        this.palette = palette;
    }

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
        Holder<Biome> biome = biomeAt(quartX, quartZ);
        for (int y = start; y <= end; y++) {
            int sectionIndex = chunk.getSectionIndex(QuartPos.toBlock(y));
            if (chunk.getSection(sectionIndex).getBiomes() instanceof PalettedContainer<Holder<Biome>> biomes
                && !biomes.get(quartX, y & 3, quartZ).equals(biome)) {
                biomes.set(quartX, y & 3, quartZ, biome);
            }
        }
    }

    private Holder<Biome> biomeAt(int quartX, int quartZ) {
        return biomesByQuart.computeIfAbsent(quartX * QuartPos.SIZE + quartZ, ignored -> {
            int x = pos.getBlockX(QuartPos.toBlock(quartX) + QuartPos.SIZE / 2);
            int z = pos.getBlockZ(QuartPos.toBlock(quartZ) + QuartPos.SIZE / 2);
            return palette.at(new BlockPos(x, 0, z));
        });
    }
}
