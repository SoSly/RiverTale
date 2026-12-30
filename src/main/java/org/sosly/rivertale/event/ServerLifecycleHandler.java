package org.sosly.rivertale.event;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.storage.LevelResource;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.cell.CellCache;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.config.GridSettings;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.density.TerrainAccess;
import org.sosly.rivertale.region.RegionCache;
import org.sosly.rivertale.region.RegionTypeCache;
import org.sosly.rivertale.river.RiverRegionFiles;
import org.sosly.rivertale.world.RiverBiomes;
import org.sosly.rivertale.world.RiverShaping;
import org.sosly.rivertale.world.RiverWorldGrid;

public class ServerLifecycleHandler {
    private final Map<UUID, RegionPos> playerRegions = new HashMap<>();
    @Nullable
    private RandomState activeState;
    @Nullable
    private CommonConfig instanceConfig;

    public void onServerAboutToStart(MinecraftServer server) {
        if (!(server.getWorldData() instanceof RiverWorldGrid world)) {
            return;
        }

        CommonConfig configured = CommonConfig.get();
        GridSettings configuredGrid = configured.grid();
        world.rivertaleOpen(configuredGrid);
        GridSettings savedGrid = world.rivertaleGrid();
        if (savedGrid == null) {
            return;
        }

        savedGrid.mismatchWarning(configuredGrid).ifPresent(RiverTale.LOGGER::warn);
        instanceConfig = configured;
        CommonConfig.set(configured.withGrid(savedGrid, CommonConfig.Spec.SAMPLES_PER_CELL.get()));
    }

    public void onLevelLoad(ServerLevel serverLevel) {
        if (SampleCache.isInitialized()) {
            return;
        }

        if (!RiverWorldGrid.activates(serverLevel)) {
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
        RegionCache.init(terrain.seaLevel());

        Registry<Biome> biomes = serverLevel.registryAccess().registryOrThrow(Registries.BIOME);
        RiverBiomes riverBiomes = new RiverBiomes(biomes.getHolderOrThrow(Biomes.RIVER), biomes.getHolderOrThrow(Biomes.FROZEN_RIVER),
            terrain.frozenRiver());
        var worldRoot = serverLevel.getServer().getWorldPath(LevelResource.ROOT);
        var files = new RiverRegionFiles(worldRoot.resolve("data").resolve(RiverTale.MOD_ID), !CommonConfig.get().disableChunkSaving());
        RiverShaping.init(terrain.seaLevel(), randomState, BiomeManager.obfuscateSeed(serverLevel.getSeed()), riverBiomes, files);
        activeState = randomState;
        RiverTale.LOGGER.info("RiverTale initialized with {} terrain and sea level {}", terrain.name(), terrain.seaLevel());
    }

    public void onPlayerLogout(ServerPlayer player) {
        playerRegions.remove(player.getUUID());
    }

    public void preparePlayerRegion(ServerPlayer player) {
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

    public void onServerStopped() {
        playerRegions.clear();
        RiverShaping.shutdown(activeState);
        activeState = null;
        RegionCache.shutdown();
        RegionTypeCache.shutdown();
        CellCache.shutdown();
        SampleCache.shutdown();
        if (instanceConfig != null) {
            CommonConfig.set(instanceConfig);
            instanceConfig = null;
        }
        RiverTale.LOGGER.info("Caches cleared");
    }
}
