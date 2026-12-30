package org.sosly.rivertale;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import org.sosly.rivertale.client.ClientEventHandler;
import org.sosly.rivertale.client.ClientRegionCache;
import org.sosly.rivertale.client.RegionRenderer;
import org.sosly.rivertale.networking.RegionPacket;
import org.sosly.rivertale.networking.VisClearPacket;
import org.sosly.rivertale.networking.VisTogglePacket;

public final class FabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientRegionCache.init();
        ClientPlayNetworking.registerGlobalReceiver(RegionPacket.TYPE, (packet, context) -> packet.handleClient());
        ClientPlayNetworking.registerGlobalReceiver(VisTogglePacket.TYPE, (packet, context) -> packet.handleClient());
        ClientPlayNetworking.registerGlobalReceiver(VisClearPacket.TYPE, (packet, context) -> packet.handleClient());
        ClientTickEvents.END_CLIENT_TICK.register(client -> ClientEventHandler.onClientTick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientEventHandler.onPlayerLogout());
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> RegionRenderer.onRenderLevel(context.camera(), context.matrixStack()));
    }
}
