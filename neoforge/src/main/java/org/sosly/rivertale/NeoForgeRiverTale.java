package org.sosly.rivertale;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.sosly.rivertale.command.RiverTaleCommand;
import org.sosly.rivertale.command.VisCommand;
import org.sosly.rivertale.event.ServerLifecycleHandler;
import org.sosly.rivertale.networking.RegionPacket;
import org.sosly.rivertale.networking.VisClearPacket;
import org.sosly.rivertale.networking.VisTogglePacket;

@Mod(RiverTale.MOD_ID)
public final class NeoForgeRiverTale {
    public NeoForgeRiverTale(IEventBus modBus) {
        RiverTale.initialize(FMLPaths.CONFIGDIR.get(), !FMLLoader.isProduction(), ModList.get().isLoaded("reterraforged"));
        modBus.addListener(NeoForgeRiverTale::registerPayloads);
        var lifecycle = new ServerLifecycleHandler();
        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener((RegisterCommandsEvent event) -> RiverTaleCommand.onCommandRegister(event.getDispatcher()));
        bus.addListener((ServerAboutToStartEvent event) -> lifecycle.onServerAboutToStart(event.getServer()));
        bus.addListener((LevelEvent.Load event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                lifecycle.onLevelLoad(level);
            }
        });
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                lifecycle.preparePlayerRegion(player);
            }
        });
        bus.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                lifecycle.preparePlayerRegion(player);
            }
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                lifecycle.preparePlayerRegion(player);
                VisCommand.onPlayerChangedDimension(player);
            }
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                lifecycle.onPlayerLogout(player);
                VisCommand.onPlayerLogout(player);
            }
        });
        bus.addListener((ServerTickEvent.Post event) -> VisCommand.onServerTick(event.getServer()));
        bus.addListener((ServerStoppedEvent event) -> lifecycle.onServerStopped());
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("8");
        registrar.playToClient(RegionPacket.TYPE, RegionPacket.CODEC, (packet, context) -> packet.handleClient());
        registrar.playToClient(VisTogglePacket.TYPE, VisTogglePacket.CODEC, (packet, context) -> packet.handleClient());
        registrar.playToClient(VisClearPacket.TYPE, VisClearPacket.CODEC, (packet, context) -> packet.handleClient());
    }
}
