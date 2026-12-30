package org.sosly.rivertale.networking;

import java.util.EnumSet;
import java.util.Set;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.client.ClientRegionCache;
import org.sosly.rivertale.client.RegionRenderer;
import org.sosly.rivertale.command.VisMode;

public final class VisTogglePacket implements Message {
    public static final Type<VisTogglePacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(RiverTale.MOD_ID, "vis_toggle"));
    public static final StreamCodec<FriendlyByteBuf, VisTogglePacket> CODEC = StreamCodec.ofMember(VisTogglePacket::encode, VisTogglePacket::decode);

    @Override
    public Type<VisTogglePacket> type() {
        return TYPE;
    }

    private final EnumSet<VisMode> modes;
    private final int seaLevel;
    private final long meanderSeed;

    public VisTogglePacket(Set<VisMode> modes, int seaLevel, long meanderSeed) {
        this.modes = modes.isEmpty()
            ? EnumSet.noneOf(VisMode.class)
            : EnumSet.copyOf(modes);
        this.seaLevel = seaLevel;
        this.meanderSeed = meanderSeed;
    }

    public static VisTogglePacket decode(FriendlyByteBuf buf) {
        int flags = buf.readInt();
        EnumSet<VisMode> modes = EnumSet.noneOf(VisMode.class);
        for (VisMode mode : VisMode.values()) {
            if ((flags & (1 << mode.ordinal())) == 0) {
                continue;
            }
            modes.add(mode);
        }
        return new VisTogglePacket(modes, buf.readInt(), buf.readLong());
    }

    public void encode(FriendlyByteBuf buf) {
        int flags = 0;
        for (VisMode mode : VisMode.values()) {
            if (!modes.contains(mode)) {
                continue;
            }
            flags |= (1 << mode.ordinal());
        }
        buf.writeInt(flags);
        buf.writeInt(seaLevel);
        buf.writeLong(meanderSeed);
    }

    @Override
    public void handleClient() {
        RegionRenderer.setSeaLevel(modes.isEmpty() ? null : seaLevel);
        ClientRegionCache.get().setMeanderSeed(meanderSeed);
        ClientRegionCache.setEnabledModes(modes);
    }
}
