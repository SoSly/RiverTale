package org.sosly.rivertale.networking;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import org.sosly.rivertale.RiverTale;

public class Network {
    private static final String PROTOCOL_VERSION = "8";

    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
        new ResourceLocation(RiverTale.MOD_ID, "main"),
        () -> PROTOCOL_VERSION,
        PROTOCOL_VERSION::equals,
        PROTOCOL_VERSION::equals);

    private static int packetId = 0;

    public static void register() {
        CHANNEL.registerMessage(packetId++,
            RegionPacket.class,
            RegionPacket::encode,
            RegionPacket::decode,
            RegionPacket::handle);

        CHANNEL.registerMessage(packetId++,
            VisTogglePacket.class,
            VisTogglePacket::encode,
            VisTogglePacket::decode,
            VisTogglePacket::handle);

        CHANNEL.registerMessage(packetId++,
            VisClearPacket.class,
            VisClearPacket::encode,
            VisClearPacket::decode,
            VisClearPacket::handle);
    }

    public static void sendToPlayer(Message message, ServerPlayer player) {
        CHANNEL.sendTo(message, player.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
    }
}
