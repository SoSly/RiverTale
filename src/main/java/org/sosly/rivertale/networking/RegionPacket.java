package org.sosly.rivertale.networking;

import com.mojang.logging.LogUtils;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import org.sosly.rivertale.client.ClientRegionCache;
import org.sosly.rivertale.river.RiverRegion;

public final class RegionPacket extends Message {
    private final CompoundTag data;

    public RegionPacket(RiverRegion region) {
        this(RiverPreviewEncoding.encode(region));
    }

    private RegionPacket(CompoundTag data) {
        this.data = data;
    }

    public static RegionPacket decode(FriendlyByteBuf buf) {
        CompoundTag tag = buf.readNbt();
        if (tag == null) {
            LogUtils.getLogger().warn("Received null NBT in Region packet");
            return new RegionPacket(new CompoundTag());
        }
        return new RegionPacket(tag);
    }

    public static void encode(RegionPacket msg, FriendlyByteBuf buf) {
        buf.writeNbt(msg.data);
    }

    public static void handle(RegionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (context.getDirection() == NetworkDirection.PLAY_TO_CLIENT) {
            context.enqueueWork(() -> handleClient(msg.data));
        }
        context.setPacketHandled(true);
    }

    private static void handleClient(CompoundTag data) {
        if (data.isEmpty()) {
            return;
        }
        ClientRegionCache.Region region = ClientRegionCache.Region.decode(data);
        ClientRegionCache.get().put(region);
    }
}
