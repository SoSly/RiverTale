package org.sosly.rivertale.event;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.cell.CellCache;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.density.TerrainAccess;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.region.RegionCache;
import org.sosly.rivertale.region.RegionTypeCache;
import org.sosly.rivertale.world.LakeTerrain;
import org.sosly.rivertale.world.RiverBiomes;
import org.sosly.rivertale.world.RiverShaping;

public class ServerLifecycleHandler {
    private final Map<UUID, RegionPos> playerRegions = new HashMap<>();

    @SubscribeEvent
    public void onLevelLoad(LevelEvent.Load event) {
        if (SampleCache.isInitialized()) {
            return;
        }

        LevelAccessor level = event.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }

        if (!serverLevel.dimension().equals(Level.OVERWORLD)) {
            return;
        }

        RandomState randomState = serverLevel.getChunkSource().randomState();
        TerrainAccess terrain = TerrainAccess.select(serverLevel);
        if (terrain == null) {
            RiverTale.LOGGER.info("No supported terrain generator in this Overworld; river shaping is inactive.");
            return;
        }
        SampleCache.init(terrain.samples());
        CellCache.init();
        RegionTypeCache.init();
        RegionCache.init();

        Registry<Biome> biomes = serverLevel.registryAccess().registryOrThrow(Registries.BIOME);
        RiverBiomes riverBiomes = new RiverBiomes(biomes.getHolderOrThrow(Biomes.RIVER), biomes.getHolderOrThrow(Biomes.FROZEN_RIVER),
            terrain.frozenRiver());
        LakeTerrain lakeTerrain = serverLevel.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noise
            ? new LakeTerrain(randomState, noise.generatorSettings().value(), serverLevel) : null;
        RiverShaping.init(terrain.seaLevel(), randomState, BiomeManager.obfuscateSeed(serverLevel.getSeed()), riverBiomes, lakeTerrain);
        RiverTale.LOGGER.info("RiverTale initialized with {} terrain and sea level {}", terrain.name(), terrain.seaLevel());
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            preparePlayerRegion(player);
        }
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player) {
            preparePlayerRegion(player);
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        playerRegions.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            preparePlayerRegion(player);
        }
    }

    private void preparePlayerRegion(ServerPlayer player) {
        UUID id = player.getUUID();
        ServerLevel level = player.serverLevel();
        RandomState state = level.getChunkSource().randomState();
        if (!level.dimension().equals(Level.OVERWORLD) || !RiverShaping.isActive(state)) {
            playerRegions.remove(id);
            return;
        }

        RegionPos current = new RegionPos(player.blockPosition());
        RegionPos previous = playerRegions.put(id, current);
        if (!current.equals(previous)) {
            RiverShaping.prepareNearby(current, state);
        }
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        playerRegions.clear();
        RiverShaping.shutdown();
        RegionCache.shutdown();
        RegionTypeCache.shutdown();
        CellCache.shutdown();
        SampleCache.shutdown();
        RiverTale.LOGGER.info("Caches cleared");
    }
}
