package org.sosly.rivertale.lithosphere;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.density.Sample;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LithosphereDensityCacheTest {
    private static final Holder<NormalNoise.NoiseParameters> NOISE_DATA = Holder.direct(new NormalNoise.NoiseParameters(-3, 1.0, 0.25));

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void sharesOnlyStructurallyEqualSelectedVanillaNodes() {
        var cache = new LithosphereDensityCache();
        DensityFunction noise = DensityFunctions.noise(NOISE_DATA, 1, 2);
        DensityFunction equalNoise = DensityFunctions.noise(NOISE_DATA, 1, 2);
        DensityFunction differentNoise = DensityFunctions.noise(NOISE_DATA, 1, 3);
        DensityFunction zero = DensityFunctions.zero();
        DensityFunction shifted = DensityFunctions.shiftedNoise2d(noise, zero, 0.25, NOISE_DATA);
        DensityFunction equalShifted = DensityFunctions.shiftedNoise2d(equalNoise, zero, 0.25, NOISE_DATA);

        assertNotSame(noise, noise.mapAll(cache));
        assertSame(noise.mapAll(cache), equalNoise.mapAll(cache));
        assertNotSame(noise.mapAll(cache), differentNoise.mapAll(cache));
        assertNotSame(shifted, shifted.mapAll(cache));
        assertSame(shifted.mapAll(cache), equalShifted.mapAll(cache));
        var markers = List.<UnaryOperator<DensityFunction>>of(DensityFunctions::interpolated, DensityFunctions::flatCache,
            DensityFunctions::cache2d, DensityFunctions::cacheOnce, DensityFunctions::cacheAllInCell);
        for (var marker : markers) {
            DensityFunction first = marker.apply(noise);
            DensityFunction second = marker.apply(equalNoise);
            assertNotSame(first, first.mapAll(cache));
            assertSame(first.mapAll(cache), second.mapAll(cache));
        }
        var shift = DensityFunctions.shiftA(NOISE_DATA);
        var marked = mock(DensityFunctions.MarkerOrMarked.class);
        assertSame(shift, cache.apply(shift));
        assertSame(zero, cache.apply(zero));
        assertSame(marked, cache.apply(marked));
        assertThrows(UnsupportedOperationException.class, noise.mapAll(cache)::codec);
    }

    @Test
    void preservesSeededDensityBitsAcrossRepeatedPointsAtDifferentHeights() {
        DensityFunction zero = DensityFunctions.zero();
        DensityFunction shifted = DensityFunctions.shiftedNoise2d(DensityFunctions.shiftA(NOISE_DATA), zero, 0.25, NOISE_DATA);
        DensityFunction noise = DensityFunctions.noise(NOISE_DATA, 0.25, 0.125);
        DensityFunction graph = DensityFunctions.flatCache(DensityFunctions.add(shifted, noise));
        DensityFunction raw = withNoise(graph, NormalNoise.create(RandomSource.create(116L), NOISE_DATA.value()));
        DensityFunction cached = raw.mapAll(new LithosphereDensityCache());
        var a = new SinglePointContext(-257, 63, 613);
        var b = new SinglePointContext(-257, 62, 613);
        var c = new SinglePointContext(16385, -59, -8191);
        for (var point : List.of(a, a, b, c, c, a, b)) {
            assertEquals(Double.doubleToRawLongBits(raw.compute(point)), Double.doubleToRawLongBits(cached.compute(point)), point.toString());
        }
        assertEquals(raw.minValue(), cached.minValue());
        assertEquals(raw.maxValue(), cached.maxValue());
    }

    @Test
    void sharesOneCacheAcrossAllSixInputsWithoutWrappingTheRouter() {
        NormalNoise noise = mock(NormalNoise.class);
        when(noise.getValue(-8, 63, 8)).thenReturn(-0.25);
        DensityFunction marker = DensityFunctions.cacheOnce(DensityFunctions.noise(NOISE_DATA));
        DensityFunction slope = withNoise(marker, noise);
        DensityFunction orogeny = withNoise(marker, noise);
        DensityFunction temperature = withNoise(marker, noise);
        DensityFunction vegetation = withNoise(marker, noise);
        DensityFunction continents = withNoise(marker, noise);
        DensityFunction erosion = withNoise(marker, noise);
        DensityFunction zero = DensityFunctions.zero();
        var router = new NoiseRouter(zero, zero, zero, zero, temperature, vegetation, continents, erosion, zero, zero, zero, zero, zero, zero, zero);
        var terrain = new LithosphereSamples(router, slope, orogeny, 63, -64, 512, null);
        var pos = new ChunkPos(-1, 0);
        Sample expected = new Sample(pos, -0.25, 26, true, -0.25, -0.25, -0.25, -0.25);
        assertEquals(expected, terrain.sampleCore(pos));
        assertEquals(expected, terrain.sampleCore(pos));
        verify(noise).getValue(-8, 63, 8);

        assertSame(temperature, router.temperature());
        var point = new SinglePointContext(-8, 63, 8);
        assertEquals(-0.25, router.temperature().compute(point));
        assertEquals(-0.25, router.temperature().compute(point));
        verify(noise, times(3)).getValue(-8, 63, 8);

        var secondTerrain = new LithosphereSamples(router, slope, orogeny, 63, -64, 512, null);
        assertEquals(expected, secondTerrain.sampleCore(pos));
        verify(noise, times(4)).getValue(-8, 63, 8);
    }

    @Test
    void bypassesTheOuterSlopeEntryButStillCachesItsChildren() {
        DensityFunction inner = directFunction();
        DensityFunction outer = directFunction();
        var slope = DensityFunctions.cacheOnce(DensityFunctions.add(outer, DensityFunctions.cacheOnce(inner)));
        var directSlope = new LithosphereDensityCache().mapSlope(slope);
        var point = new SinglePointContext(13, -26, 39);

        directSlope.compute(point);
        directSlope.compute(point);

        verify(outer, times(2)).compute(point);
        verify(inner).compute(point);
    }

    @Test
    void remembersOnlyTheLastFullCoordinate() {
        DensityFunction base = directFunction();
        DensityFunction cached = DensityFunctions.cache2d(base).mapAll(new LithosphereDensityCache());
        var origin = new SinglePointContext(0, 0, 0);
        var x = new SinglePointContext(-1, 0, 0);
        var y = new SinglePointContext(-1, 1, 0);
        var z = new SinglePointContext(-1, 1, 2048);
        for (var point : List.of(origin, origin, x, x, y, y, z, z, origin)) {
            cached.compute(point);
        }
        verify(base, times(2)).compute(origin);
        verify(base).compute(x);
        verify(base).compute(y);
        verify(base).compute(z);
    }

    @Test
    void keepsTheLastCoordinateIndependentPerThread() throws Exception {
        DensityFunction base = directFunction();
        DensityFunction cached = DensityFunctions.cacheOnce(base).mapAll(new LithosphereDensityCache());
        var point = new SinglePointContext(1, 2, 3);
        var workerPoint = new SinglePointContext(1, 2, 4);
        cached.compute(point);
        var worker = Executors.newSingleThreadExecutor();
        try {
            worker.submit(() -> {
                cached.compute(point);
                cached.compute(point);
                verify(base, times(2)).compute(point);
                cached.compute(workerPoint);
            }).get(5, TimeUnit.SECONDS);
        } finally {
            worker.shutdownNow();
        }
        cached.compute(point);
        verify(base, times(2)).compute(point);
        verify(base).compute(workerPoint);
    }

    @Test
    void otherContextsAndArrayFillsGoStraightToTheDelegate() {
        DensityFunction base = directFunction();
        DensityFunction cached = DensityFunctions.cacheOnce(base).mapAll(new LithosphereDensityCache());
        var point = new SinglePointContext(0, 0, 0);
        var other = mock(DensityFunction.FunctionContext.class);
        when(base.compute(point)).thenReturn(0.25);
        when(base.compute(other)).thenReturn(0.5, 0.75);

        assertEquals(0.25, cached.compute(point));
        assertEquals(0.5, cached.compute(other));
        assertEquals(0.75, cached.compute(other));
        var contexts = mock(DensityFunction.ContextProvider.class);
        double[] values = new double[1];
        cached.fillArray(values, contexts);
        verify(base).fillArray(values, contexts);
        assertEquals(0.25, cached.compute(point));
        verify(base).compute(point);
    }

    private static DensityFunction directFunction() {
        DensityFunction function = mock(DensityFunction.class);
        when(function.mapAll(any())).thenAnswer(call -> call.<DensityFunction.Visitor>getArgument(0).apply(function));
        return function;
    }

    private static DensityFunction withNoise(DensityFunction function, NormalNoise noise) {
        return function.mapAll(new DensityFunction.Visitor() {
            @Override
            public DensityFunction apply(DensityFunction node) {
                return node;
            }

            @Override
            public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder holder) {
                return new DensityFunction.NoiseHolder(holder.noiseData(), noise);
            }
        });
    }
}
