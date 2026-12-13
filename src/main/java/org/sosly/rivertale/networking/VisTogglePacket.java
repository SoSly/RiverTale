package org.sosly.rivertale.networking;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import org.sosly.rivertale.client.ClientRegionCache;
import org.sosly.rivertale.client.RegionRenderer;
import org.sosly.rivertale.command.VisMode;

public final class VisTogglePacket extends Message {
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

    public static void encode(VisTogglePacket msg, FriendlyByteBuf buf) {
        int flags = 0;
        for (VisMode mode : VisMode.values()) {
            if (!msg.modes.contains(mode)) {
                continue;
            }
            flags |= (1 << mode.ordinal());
        }
        buf.writeInt(flags);
        buf.writeInt(msg.seaLevel);
        buf.writeLong(msg.meanderSeed);
    }

    public static void handle(VisTogglePacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (context.getDirection() == NetworkDirection.PLAY_TO_CLIENT) {
            context.enqueueWork(() -> {
                RegionRenderer.setSeaLevel(msg.modes.isEmpty() ? null : msg.seaLevel);
                ClientRegionCache.get().setMeanderSeed(msg.meanderSeed);
                ClientRegionCache.setEnabledModes(msg.modes);
            });
        }
        context.setPacketHandled(true);
    }
}
