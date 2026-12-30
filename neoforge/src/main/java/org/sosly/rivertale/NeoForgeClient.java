package org.sosly.rivertale;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.sosly.rivertale.client.ClientEventHandler;
import org.sosly.rivertale.client.ClientRegionCache;
import org.sosly.rivertale.client.RegionRenderer;

@Mod(value = RiverTale.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeClient {
    public NeoForgeClient() {
        ClientRegionCache.init();
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> ClientEventHandler.onClientTick());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ClientEventHandler.onPlayerLogout());
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                RegionRenderer.onRenderLevel(event.getCamera(), event.getPoseStack());
            }
        });
    }
}
