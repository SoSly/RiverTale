package org.sosly.rivertale.networking;

import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;

public final class Network {
    private Network() {}

    public static void sendToPlayer(Message message, ServerPlayer player) {
        player.connection.send(new ClientboundCustomPayloadPacket(message));
    }
}
