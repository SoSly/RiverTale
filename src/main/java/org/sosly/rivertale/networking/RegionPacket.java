package org.sosly.rivertale.networking;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.client.ClientRegionCache;
import org.sosly.rivertale.river.RiverRegion;

public final class RegionPacket implements Message {
    public static final Type<RegionPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(RiverTale.MOD_ID, "region"));
    public static final StreamCodec<FriendlyByteBuf, RegionPacket> CODEC = StreamCodec.ofMember(RegionPacket::encode, RegionPacket::decode);

    @Override
    public Type<RegionPacket> type() {
        return TYPE;
    }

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

    public void encode(FriendlyByteBuf buf) {
        buf.writeNbt(data);
    }

    @Override
    public void handleClient() {
        if (data.isEmpty()) {
            return;
        }
        ClientRegionCache.Region region = ClientRegionCache.Region.decode(data);
        ClientRegionCache.get().put(region);
    }
}
