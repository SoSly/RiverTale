package org.sosly.rivertale.networking;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import org.sosly.rivertale.client.ClientRegionCache;

public final class VisClearPacket extends Message {
    public static VisClearPacket decode(FriendlyByteBuf buf) {
        return new VisClearPacket();
    }

    public static void encode(VisClearPacket msg, FriendlyByteBuf buf) {
    }

    public static void handle(VisClearPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (context.getDirection() == NetworkDirection.PLAY_TO_CLIENT) {
            context.enqueueWork(() -> {
                if (ClientRegionCache.isEnabled()) {
                    ClientRegionCache.get().clear();
                }
            });
        }
        context.setPacketHandled(true);
    }
}
