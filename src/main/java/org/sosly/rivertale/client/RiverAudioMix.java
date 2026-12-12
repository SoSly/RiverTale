package org.sosly.rivertale.client;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.world.RiverSoundSources.Kind;

final class RiverAudioMix {
    static final double WATER_SURFACE_OFFSET = 0.875;
    private static final double STREAM_FLOW = 0.2;
    private static final double RIVER_FLOW = 0.7;

    private final Map<Layer, Target> channel = new EnumMap<>(Layer.class);
    private final Map<BlockPos, Target> waterfalls = new HashMap<>();
    private final Vec3 listener;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    RiverAudioMix(Vec3 listener) {
        this.listener = listener;
    }

    void add(int x, int y, int z, Kind kind, double flow, Predicate<BlockPos> isWater) {
        double distanceSquared = listener.distanceToSqr(x + 0.5, y + WATER_SURFACE_OFFSET, z + 0.5);
        cursor.set(x, y, z);
        if (kind == Kind.WATERFALL) {
            float gain = Layer.WATERFALL.gain(distanceSquared);
            if (gain > 0 && isWater.test(cursor)) {
                BlockPos pos = cursor.immutable();
                waterfalls.put(pos, new Target(Layer.WATERFALL, pos, gain));
            }
            return;
        }
        float river = (float) smooth((flow - STREAM_FLOW) / (RIVER_FLOW - STREAM_FLOW));
        consider(Layer.RIVER, river * Layer.RIVER.gain(distanceSquared), isWater);
        if (kind == Kind.RAPIDS) {
            consider(Layer.RAPIDS, Layer.RAPIDS.gain(distanceSquared), isWater);
            return;
        }
        consider(Layer.STREAM, (1 - river) * Layer.STREAM.gain(distanceSquared), isWater);
    }

    private void consider(Layer layer, float gain, Predicate<BlockPos> isWater) {
        Target best = channel.get(layer);
        if (gain > (best == null ? 0 : best.gain()) && isWater.test(cursor)) {
            channel.put(layer, new Target(layer, cursor.immutable(), gain));
        }
    }

    Map<Layer, Target> channel() {
        return channel;
    }

    Map<BlockPos, Target> waterfalls() {
        return waterfalls;
    }

    private static double smooth(double value) {
        double t = Mth.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    record Target(Layer layer, BlockPos pos, float gain) {}

    enum Layer {
        STREAM("stream", 16, 0.26f, 1.0f),
        RIVER("river", 32, 0.45f, 1.0f),
        RAPIDS("rapids", 48, 0.24f, 1.0f),
        WATERFALL("waterfall", 64, 0.60f, 1.0f);

        final String sound;
        final int range;
        final float pitch;
        private final float volume;

        Layer(String sound, int range, float volume, float pitch) {
            this.sound = sound;
            this.range = range;
            this.volume = volume;
            this.pitch = pitch;
        }

        float gain(double distanceSquared) {
            return distanceSquared >= range * range ? 0 : (float) (volume * smooth(1 - Math.sqrt(distanceSquared) / range));
        }
    }
}
