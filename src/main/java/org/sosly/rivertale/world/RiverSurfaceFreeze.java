package org.sosly.rivertale.world;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

public final class RiverSurfaceFreeze {
    private RiverSurfaceFreeze() {}

    public static boolean shouldSuppress(LevelReader level, BlockPos water) {
        ChunkAccess chunk = availableChunk(level, water);
        if (chunk == null || RiverChunkStorage.currents(chunk).at(water) == null) {
            return false;
        }

        return chunk.getNoiseBiome(QuartPos.fromBlock(water.getX()), QuartPos.fromBlock(water.getY()),
            QuartPos.fromBlock(water.getZ())).is(Biomes.FROZEN_RIVER);
    }

    @Nullable
    private static ChunkAccess availableChunk(LevelReader level, BlockPos water) {
        int x = SectionPos.blockToSectionCoord(water.getX());
        int z = SectionPos.blockToSectionCoord(water.getZ());
        if (level instanceof WorldGenRegion region) {
            return region.getChunk(x, z, ChunkStatus.NOISE, false);
        }
        if (level instanceof ServerLevel server) {
            return server.getChunkSource().getChunkNow(x, z);
        }
        return null;
    }
}
