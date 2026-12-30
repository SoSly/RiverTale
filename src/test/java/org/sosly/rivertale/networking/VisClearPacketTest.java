package org.sosly.rivertale.networking;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.client.ClientRegionCache;
import org.sosly.rivertale.command.VisMode;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.region.RegionType;

import static org.junit.jupiter.api.Assertions.assertTrue;

class VisClearPacketTest {
    @Test
    void clearsTheClientRegionCacheWithoutChangingEnabledModes() {
        ClientRegionCache.init();
        try {
            ClientRegionCache.setEnabledModes(Set.of(VisMode.CELLS));
            ClientRegionCache cache = ClientRegionCache.get();
            cache.put(new ClientRegionCache.Region(new RegionPos(0, 0), RegionType.OCEANIC,
                List.of(), List.of(), List.of(), List.of(), List.of(), Map.of(), CommonConfig.get().grid()));
            new VisClearPacket().handleClient();

            assertTrue(cache.getRegions().isEmpty());
            assertTrue(ClientRegionCache.isModeEnabled(VisMode.CELLS));
        } finally {
            ClientRegionCache.shutdown();
        }
    }
}
