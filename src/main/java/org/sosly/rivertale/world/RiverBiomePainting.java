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
    private final Map<BlockPos, Surface> marks = new HashMap<>();

    RiverBiomePainting(ChunkAccess chunk, ChunkPos pos, RiverBiomes palette) {
        this.chunk = chunk;
        this.pos = pos;
        this.palette = palette;
    }

    void paint(int x, int z, int minY, int maxY) {
        mark(x, z, minY, maxY, maxY, false);
    }

    void paintWater(int x, int z, int floor, int top) {
        mark(x, z, floor, top + 1, top, true);
    }

    void paintFall(int x, int z, int minY, int top) {
        int last = Math.min(top, chunk.getMaxBuildHeight() - 1);
        for (int y = Math.max(minY, chunk.getMinBuildHeight()); y <= last;) {
            int end = Math.min(last, QuartPos.toBlock(QuartPos.fromBlock(y) + 1) - 1);
            mark(x, z, y, end, end, true);
            y = end + 1;
        }
    }

    private void mark(int x, int z, int minY, int maxY, int surfaceY, boolean wet) {
        int bottom = Math.max(minY, chunk.getMinBuildHeight());
        int top = Math.min(maxY, chunk.getMaxBuildHeight() - 1);
        if (bottom > top) {
            return;
        }
        int quartX = QuartPos.fromBlock(x);
        int quartZ = QuartPos.fromBlock(z);
        int worldX = pos.getBlockX(QuartPos.toBlock(quartX) + QuartPos.SIZE / 2);
        int worldZ = pos.getBlockZ(QuartPos.toBlock(quartZ) + QuartPos.SIZE / 2);
        Surface surface = new Surface(new BlockPos(worldX, Math.max(bottom, Math.min(top, surfaceY)), worldZ), wet);
        for (int y = QuartPos.fromBlock(bottom); y <= QuartPos.fromBlock(top); y++) {
            BlockPos quart = new BlockPos(quartX, y, quartZ);
            Surface old = marks.get(quart);
            if (old == null || surface.preferredTo(old, QuartPos.toBlock(y) + QuartPos.SIZE / 2)) {
                marks.put(quart, surface);
            }
        }
    }

    void apply() {
        // Resolve every label before writing any quart: another reach may share its surface biome sample.
        Map<BlockPos, Holder<Biome>> labels = new HashMap<>();
        for (Surface mark : marks.values()) {
            labels.computeIfAbsent(mark.pos(), this::originalSurfaceLabel);
        }
        marks.forEach((quart, surface) -> {
            int section = chunk.getSectionIndex(QuartPos.toBlock(quart.getY()));
            if (chunk.getSection(section).getBiomes() instanceof PalettedContainer<Holder<Biome>> biomes) {
                biomes.set(quart.getX(), quart.getY() & 3, quart.getZ(), labels.get(surface.pos()));
            }
        });
    }

    private Holder<Biome> originalSurfaceLabel(BlockPos surface) {
        int x = QuartPos.fromBlock(surface.getX()) & 3;
        int y = QuartPos.fromBlock(surface.getY()) & 3;
        int z = QuartPos.fromBlock(surface.getZ()) & 3;
        Holder<Biome> original = chunk.getSection(chunk.getSectionIndex(surface.getY())).getNoiseBiome(x, y, z);
        return palette.at(original.value(), surface);
    }

    private record Surface(BlockPos pos, boolean wet) {
        boolean preferredTo(Surface other, int quartCenterY) {
            if (wet != other.wet) {
                return wet;
            }
            int distance = Math.abs(pos.getY() - quartCenterY);
            int otherDistance = Math.abs(other.pos.getY() - quartCenterY);
            return distance < otherDistance || (distance == otherDistance && pos.getY() < other.pos.getY());
        }
    }
}
