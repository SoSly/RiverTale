package org.sosly.rivertale.networking;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.client.ClientRegionCache;

public final class VisClearPacket implements Message {
    public static final Type<VisClearPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(RiverTale.MOD_ID, "vis_clear"));
    public static final StreamCodec<FriendlyByteBuf, VisClearPacket> CODEC = StreamCodec.ofMember(VisClearPacket::encode, VisClearPacket::decode);

    @Override
    public Type<VisClearPacket> type() {
        return TYPE;
    }

    public static VisClearPacket decode(FriendlyByteBuf buf) {
        return new VisClearPacket();
    }

    public void encode(FriendlyByteBuf buf) {
    }

    @Override
    public void handleClient() {
        if (ClientRegionCache.isEnabled()) {
            ClientRegionCache.get().clear();
        }
    }
}
