package org.sosly.rivertale.lithosphere;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

final class LithosphereDensityCache implements DensityFunction.Visitor {
    private static final Holder<NormalNoise.NoiseParameters> TYPE_SAMPLE = Holder.direct(new NormalNoise.NoiseParameters(0, 1.0));
    // Factory types survive remapping and distinguish inert markers from NoiseChunk's runtime caches.
    private static final Class<?> MARKER = DensityFunctions.cacheOnce(DensityFunctions.zero()).getClass();
    private static final Class<?> NOISE = DensityFunctions.noise(TYPE_SAMPLE).getClass();
    private static final Class<?> SHIFTED_NOISE = DensityFunctions.shiftedNoise2d(DensityFunctions.zero(), DensityFunctions.zero(), 1.0, TYPE_SAMPLE).getClass();

    private final Map<DensityFunction, Cached> instances = new HashMap<>();

    @Override
    public DensityFunction apply(DensityFunction function) {
        Class<?> type = function.getClass();
        if (type != MARKER && type != NOISE && type != SHIFTED_NOISE) {
            return function;
        }
        return instances.computeIfAbsent(function, Cached::new);
    }

    DensityFunction mapSlope(DensityFunction slope) {
        DensityFunction mapped = slope.mapAll(this);
        // The height lattice already stores the result of the outer slope function.
        return mapped instanceof Cached cached ? cached.base : mapped;
    }

    private static final class Last {
        private boolean valid;
        private int x;
        private int y;
        private int z;
        private double value;
    }

    private static final class Cached implements DensityFunction.SimpleFunction {
        private final DensityFunction base;
        private final ThreadLocal<Last> last = ThreadLocal.withInitial(Last::new);

        private Cached(DensityFunction base) {
            this.base = base;
        }

        @Override
        public double compute(FunctionContext context) {
            if (!(context instanceof SinglePointContext point)) {
                return base.compute(context);
            }
            Last entry = last.get();
            int x = point.blockX();
            int y = point.blockY();
            int z = point.blockZ();
            if (entry.valid && entry.x == x && entry.y == y && entry.z == z) {
                return entry.value;
            }
            double value = base.compute(point);
            entry.x = x;
            entry.y = y;
            entry.z = z;
            entry.value = value;
            entry.valid = true;
            return value;
        }

        @Override
        public void fillArray(double[] values, ContextProvider contexts) {
            base.fillArray(values, contexts);
        }

        @Override
        public double minValue() {
            return base.minValue();
        }

        @Override
        public double maxValue() {
            return base.maxValue();
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            throw new UnsupportedOperationException("Direct sampler only");
        }
    }
}
