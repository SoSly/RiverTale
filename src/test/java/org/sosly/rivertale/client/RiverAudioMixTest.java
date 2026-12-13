package org.sosly.rivertale.client;

import net.minecraft.SharedConstants;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.client.RiverAudioMix.Layer;
import org.sosly.rivertale.client.RiverAudioMix.Target;
import org.sosly.rivertale.world.RiverAudioData.Kind;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class RiverAudioMixTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void streamBlendsIntoRiverAsSurfaceFlowIncreases() {
        RiverAudioMix low = mix(Kind.CHANNEL, 0.1);
        RiverAudioMix middle = mix(Kind.CHANNEL, 0.45);
        RiverAudioMix high = mix(Kind.CHANNEL, 0.8);

        assertFalse(low.channel().containsKey(Layer.RIVER));
        assertFalse(high.channel().containsKey(Layer.STREAM));
        assertTrue(gain(low, Layer.STREAM) > gain(middle, Layer.STREAM));
        assertTrue(gain(high, Layer.RIVER) > gain(middle, Layer.RIVER));
    }

    @Test
    void rapidsUseOneRecordingOverTheSteadyRiver() {
        RiverAudioMix run = mix(Kind.CHANNEL, 0.8);
        RiverAudioMix rapids = mix(Kind.RAPIDS, 0.8);
        assertEquals(run.channel().get(Layer.RIVER), rapids.channel().get(Layer.RIVER));
        assertFalse(run.channel().containsKey(Layer.RAPIDS));
        assertEquals(new BlockPos(0, 65, 0), rapids.channel().get(Layer.RAPIDS).pos());
        assertEquals(2, rapids.channel().size());
        assertTrue(rapids.waterfalls().isEmpty());
        assertFalse(mix(Kind.RAPIDS, 0.1).channel().containsKey(Layer.STREAM));
    }

    @Test
    void streamsFadeOutAtTwoChunksAndRiversAtFour() {
        RiverAudioMix mix = new RiverAudioMix(new Vec3(0.5, 65.875, 0.5));
        mix.add(32, 65, 0, Kind.CHANNEL, 0.1, pos -> true);
        mix.add(64, 65, 0, Kind.CHANNEL, 0.8, pos -> true);
        assertTrue(mix.channel().isEmpty());
        mix.add(31, 65, 0, Kind.CHANNEL, 0.1, pos -> true);
        mix.add(63, 65, 0, Kind.CHANNEL, 0.8, pos -> true);
        assertTrue(gain(mix, Layer.STREAM) > 0);
        assertTrue(gain(mix, Layer.RIVER) > 0);
    }

    @Test
    void rapidsFadeOutAtSixChunks() {
        RiverAudioMix mix = new RiverAudioMix(new Vec3(0.5, 65.875, 0.5));
        mix.add(96, 65, 0, Kind.RAPIDS, 0.8, pos -> true);
        assertTrue(mix.channel().isEmpty());
        mix.add(95, 65, 0, Kind.RAPIDS, 0.8, pos -> true);
        assertTrue(gain(mix, Layer.RAPIDS) > 0);
    }

    @Test
    void nearestWetSurfaceWinsAcrossAChunkBoundaryWithoutStackingVolume() {
        RiverAudioMix mix = new RiverAudioMix(new Vec3(16.5, 66.5, 0.5));
        mix.add(12, 65, 0, Kind.CHANNEL, 0.8, pos -> true);
        mix.add(17, 65, 0, Kind.CHANNEL, 0.8, pos -> true);
        Target nearest = mix.channel().get(Layer.RIVER);
        mix.add(16, 65, 0, Kind.CHANNEL, 0.8, pos -> false);
        mix.add(18, 65, 0, Kind.CHANNEL, 0.8, pos -> true);
        assertEquals(new BlockPos(17, 65, 0), nearest.pos());
        assertEquals(nearest, mix.channel().get(Layer.RIVER));
    }

    @Test
    void fallsCarryBeyondStreamsAndHaveIndependentImpactPositions() {
        RiverAudioMix mix = new RiverAudioMix(new Vec3(0.5, 65.875, 0.5));
        mix.add(48, 65, 0, Kind.CHANNEL, 0.1, pos -> true);
        mix.add(48, 65, 0, Kind.WATERFALL, 0, pos -> true);
        mix.add(127, 65, 0, Kind.WATERFALL, 0, pos -> true);
        mix.add(128, 65, 0, Kind.WATERFALL, 0, pos -> true);
        mix.add(0, 65, 0, Kind.WATERFALL, 0, pos -> false);
        assertTrue(mix.channel().isEmpty());
        assertEquals(2, mix.waterfalls().size());
        assertTrue(mix.waterfalls().get(new BlockPos(48, 65, 0)).gain() > mix.waterfalls().get(new BlockPos(127, 65, 0)).gain());
    }

    @Test
    void aLoopChangesPositionWithoutRestartingAndFadesBeforeStopping() {
        RiverSoundLoop loop = new RiverSoundLoop(new Target(Layer.RIVER, new BlockPos(15, 65, 0), 0.4f));
        loop.resolve(mock(SoundManager.class));
        assertEquals(0, loop.getVolume());
        loop.tick();
        assertTrue(loop.getVolume() > 0 && loop.getVolume() < 0.4f);
        loop.aimAt(new Target(Layer.RIVER, new BlockPos(16, 65, 0), 0.4f));
        assertEquals(16.5, loop.getX());
        assertTrue(loop.isLooping());
        assertFalse(loop.isRelative());
        loop.aimAt(null);
        loop.tick();
        assertFalse(loop.isStopped());
        for (int tick = 0; tick < 30; tick++) {
            loop.tick();
        }
        assertTrue(loop.isStopped());
    }

    private static RiverAudioMix mix(Kind kind, double flow) {
        RiverAudioMix mix = new RiverAudioMix(new Vec3(0.5, 66.5, 0.5));
        mix.add(0, 65, 0, kind, flow, pos -> true);
        return mix;
    }

    private static float gain(RiverAudioMix mix, Layer layer) {
        return mix.channel().get(layer).gain();
    }
}
