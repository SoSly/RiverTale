package org.sosly.rivertale.world;

import com.mojang.serialization.Lifecycle;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class RiverSurfaceFreezeTest {
    private static final BlockPos MOVING = new BlockPos(-31, 83, 50);
    private static final BlockPos STILL = new BlockPos(-30, 83, 50);
    private static final BlockPos WARM_BIOME = new BlockPos(-25, 83, 50);

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void worldgenSuppressesOnlyMarkedWaterInTheFrozenRiverQuart() {
        WorldGenRegion region = mock(WorldGenRegion.class);
        ProtoChunk chunk = mock(ProtoChunk.class, withSettings().extraInterfaces(RiverChunkStorage.class));
        setUpChunk(chunk, generatedWater());
        when(region.getChunk(-2, 3, ChunkStatus.NOISE, false)).thenReturn(chunk);

        assertTrue(RiverSurfaceFreeze.shouldSuppress(region, MOVING));
        assertTrue(RiverSurfaceFreeze.shouldSuppress(region, STILL));
        assertFalse(RiverSurfaceFreeze.shouldSuppress(region, MOVING.below()));
        assertFalse(RiverSurfaceFreeze.shouldSuppress(region, WARM_BIOME));
        verify(region, times(4)).getChunk(-2, 3, ChunkStatus.NOISE, false);
        verifyNoMoreInteractions(region);
    }

    @Test
    void weatherUsesPersistedMetadataInTheAlreadyLoadedChunk() {
        ServerLevel level = mock(ServerLevel.class);
        ServerChunkCache cache = mock(ServerChunkCache.class);
        LevelChunk chunk = mock(LevelChunk.class, withSettings().extraInterfaces(RiverChunkStorage.class));
        CompoundTag tag = new CompoundTag();
        generatedWater().write(tag);
        setUpChunk(chunk, RiverChunkData.read(tag));
        when(level.getChunkSource()).thenReturn(cache);
        when(cache.getChunkNow(-2, 3)).thenReturn(chunk);

        assertTrue(RiverSurfaceFreeze.shouldSuppress(level, MOVING));
        assertTrue(RiverSurfaceFreeze.shouldSuppress(level, STILL));
        assertFalse(RiverSurfaceFreeze.shouldSuppress(level, MOVING.north()));
        assertFalse(RiverSurfaceFreeze.shouldSuppress(level, WARM_BIOME));
        verify(cache, times(4)).getChunkNow(-2, 3);
        verifyNoMoreInteractions(cache);
    }

    @Test
    void missingChunksDoNotChangeVanillaBehaviorOrTriggerLoads() {
        WorldGenRegion region = mock(WorldGenRegion.class);
        ServerLevel level = mock(ServerLevel.class);
        ServerChunkCache cache = mock(ServerChunkCache.class);
        when(level.getChunkSource()).thenReturn(cache);

        assertFalse(RiverSurfaceFreeze.shouldSuppress(region, MOVING));
        assertFalse(RiverSurfaceFreeze.shouldSuppress(level, MOVING));
        verify(region).getChunk(-2, 3, ChunkStatus.NOISE, false);
        verify(cache).getChunkNow(-2, 3);
        verifyNoMoreInteractions(region, cache);
    }

    private static RiverChunkData generatedWater() {
        RiverCurrents.Builder builder = new RiverCurrents.Builder();
        builder.add(MOVING.getX(), MOVING.getY(), MOVING.getZ(), RiverCurrents.heading(new Vec3(1, 0, 0)));
        builder.add(STILL.getX(), STILL.getY(), STILL.getZ(), RiverCurrents.STILL);
        builder.add(WARM_BIOME.getX(), WARM_BIOME.getY(), WARM_BIOME.getZ(), RiverCurrents.STILL);
        return new RiverChunkData(builder.build(), SurfaceTapers.EMPTY, RiverAudioData.EMPTY);
    }

    private static void setUpChunk(ChunkAccess chunk, RiverChunkData data) {
        Registry<Biome> biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        Registry.register(biomes, Biomes.FROZEN_RIVER, mock(Biome.class));
        Registry.register(biomes, Biomes.RIVER, mock(Biome.class));
        when(((RiverChunkStorage) chunk).rivertaleGetRiverData()).thenReturn(data);
        when(chunk.getNoiseBiome(-8, 20, 12)).thenReturn(biomes.getHolderOrThrow(Biomes.FROZEN_RIVER));
        when(chunk.getNoiseBiome(-7, 20, 12)).thenReturn(biomes.getHolderOrThrow(Biomes.RIVER));
    }
}
