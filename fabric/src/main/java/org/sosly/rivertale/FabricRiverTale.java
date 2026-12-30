package org.sosly.rivertale;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.sosly.rivertale.command.RiverTaleCommand;
import org.sosly.rivertale.command.VisCommand;
import org.sosly.rivertale.event.ServerLifecycleHandler;
import org.sosly.rivertale.networking.RegionPacket;
import org.sosly.rivertale.networking.VisClearPacket;
import org.sosly.rivertale.networking.VisTogglePacket;

public final class FabricRiverTale implements ModInitializer {
    @Override
    public void onInitialize() {
        FabricLoader loader = FabricLoader.getInstance();
        RiverTale.initialize(loader.getConfigDir(), loader.isDevelopmentEnvironment(), loader.isModLoaded("reterraforged"));
        PayloadTypeRegistry.playS2C().register(RegionPacket.TYPE, RegionPacket.CODEC);
        PayloadTypeRegistry.playS2C().register(VisTogglePacket.TYPE, VisTogglePacket.CODEC);
        PayloadTypeRegistry.playS2C().register(VisClearPacket.TYPE, VisClearPacket.CODEC);
        var lifecycle = new ServerLifecycleHandler();
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> RiverTaleCommand.onCommandRegister(dispatcher));
        ServerLifecycleEvents.SERVER_STARTING.register(lifecycle::onServerAboutToStart);
        ServerWorldEvents.LOAD.register((server, level) -> lifecycle.onLevelLoad(level));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> lifecycle.preparePlayerRegion(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            lifecycle.onPlayerLogout(handler.player);
            VisCommand.onPlayerLogout(handler.player);
        });
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> {
            lifecycle.preparePlayerRegion(player);
            VisCommand.onPlayerChangedDimension(player);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            server.getPlayerList().getPlayers().forEach(lifecycle::preparePlayerRegion);
            VisCommand.onServerTick(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> lifecycle.onServerStopped());
    }
}
