package org.sosly.rivertale.world;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.WorldData;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.config.GridSettings;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RiverWorldGridTest {
    @Test
    void onlyTheOverworldWithARiverTaleMarkerActivates() {
        ServerLevel level = mock(ServerLevel.class);
        MinecraftServer server = mock(MinecraftServer.class);
        MarkableWorldData world = mock(MarkableWorldData.class);
        when(level.getServer()).thenReturn(server);
        when(server.getWorldData()).thenReturn(world);
        when(level.dimension()).thenReturn(Level.OVERWORLD);

        assertFalse(RiverWorldGrid.activates(level));

        when(world.rivertaleGrid()).thenReturn(new GridSettings(4, 24));
        assertTrue(RiverWorldGrid.activates(level));

        when(level.dimension()).thenReturn(Level.NETHER);
        assertFalse(RiverWorldGrid.activates(level));
    }

    private interface MarkableWorldData extends WorldData, RiverWorldGrid {}
}
