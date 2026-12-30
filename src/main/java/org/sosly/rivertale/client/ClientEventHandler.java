package org.sosly.rivertale.client;

import java.util.EnumSet;
import net.minecraft.client.Minecraft;
import org.sosly.rivertale.command.VisMode;

public class ClientEventHandler {
    private static final ClientRiverAudio RIVER_AUDIO = new ClientRiverAudio();

    public static void onPlayerLogout() {
        RegionRenderer.setSeaLevel(null);
        ClientRegionCache.setEnabledModes(EnumSet.noneOf(VisMode.class));
        RIVER_AUDIO.clear(Minecraft.getInstance().getSoundManager());
    }

    public static void onClientTick() {
        RIVER_AUDIO.tick(Minecraft.getInstance());
    }
}
