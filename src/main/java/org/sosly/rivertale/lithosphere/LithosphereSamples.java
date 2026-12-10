package org.sosly.rivertale.lithosphere;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext;
import net.minecraft.world.level.levelgen.NoiseRouter;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.config.SourceConfig;
import org.sosly.rivertale.core.Boundary;
import org.sosly.rivertale.density.Sample;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.density.SampleProvider;
import org.sosly.rivertale.metric.Store;
import org.sosly.rivertale.metric.Timer;

final class LithosphereSamples implements SampleProvider {
    private static final double BLOCKS_PER_DENSITY = 144; // sloped_cheese: 4 density units over 576 blocks
    private static final double OCEAN_CONTINENTALNESS = -0.19;
    private static final double SOURCE_TEMPERATURE_CUTOFF = -0.5;
    private static final int COOLING_START_Y = 80;
    private static final double COOLING_PER_BLOCK = 0.05 / 40;
    private static final double SEEP_MIN_VEGETATION = 0.3;
    private final DensityFunction continents;
    private final DensityFunction erosion;
    private final DensityFunction orogeny;
    private final DensityFunction temperature;
    private final DensityFunction vegetation;
    private final int sea;
    private final int minY;
    private final int maxY;
    private final LoadingCache<Long, Double> lattice;
    private final LithosphereShore shoreline;

    LithosphereSamples(NoiseRouter router, DensityFunction slope, DensityFunction orogeny, int sea, int minY, int maxY,
                       LithosphereShore shoreline) {
        this.shoreline = shoreline;
        LithosphereDensityCache cache = new LithosphereDensityCache();
        this.temperature = router.temperature().mapAll(cache);
        this.vegetation = router.vegetation().mapAll(cache);
        this.continents = router.continents().mapAll(cache);
        this.erosion = router.erosion().mapAll(cache);
        this.orogeny = orogeny.mapAll(cache);
        DensityFunction directSlope = cache.mapSlope(slope);
        this.sea = sea;
        this.minY = minY;
        this.maxY = maxY;
        lattice = CacheBuilder.newBuilder().maximumSize(32768).build(new CacheLoader<>() {
            @Override
            public Double load(Long key) {
                return sea + BLOCKS_PER_DENSITY * directSlope.compute(new SinglePointContext(ChunkPos.getX(key), sea, ChunkPos.getZ(key)));
            }
        });
    }

    @Override
    public Sample sampleCore(ChunkPos pos) {
        Timer.Record timer = Store.getTimer(SampleProvider.class, "sampleCore").start();
        try {
            int x = pos.getMiddleBlockX();
            int z = pos.getMiddleBlockZ();
            SinglePointContext point = new SinglePointContext(x, sea, z);
            int y = baseHeight(x, z);
            double continentalness = continents.compute(point);
            return new Sample(pos, continentalness, y, y < sea - 1 && continentalness < OCEAN_CONTINENTALNESS, erosion.compute(point),
                orogeny.compute(point), temperature.compute(point), vegetation.compute(point));
        } finally {
            timer.stop();
        }
    }

    @Override
    public boolean isInlandWater(Sample sample, int seaLevel) {
        return !sample.isOcean() && sample.terrainHeight() < seaLevel - 1;
    }

    @Override
    public boolean isSnowBearing(Cell cell, SourceConfig config) {
        return majority(cell, LithosphereSamples::votesSnow);
    }

    private static boolean votesSnow(Sample sample) {
        return temperatureScore(sample) < SOURCE_TEMPERATURE_CUTOFF;
    }

    @Override
    public boolean isSeepTerrain(Cell cell, SourceConfig config) {
        return !cell.isOcean() && !cell.isBasin() && majority(cell, LithosphereSamples::votesSeep);
    }

    private static boolean votesSeep(Sample sample) {
        return sample.vegetation() >= SEEP_MIN_VEGETATION && temperatureScore(sample) > SOURCE_TEMPERATURE_CUTOFF;
    }

    private static double temperatureScore(Sample sample) {
        int surfaceY = sample.terrainHeight() + 1;
        double cooling = COOLING_PER_BLOCK * Math.max(0, surfaceY - COOLING_START_Y);
        return sample.temperature() - cooling;
    }

    private boolean majority(Cell cell, Predicate<Sample> qualifies) {
        int remaining = cell.samplePositions().size();
        int needed = remaining / 2 + 1;
        for (ChunkPos pos : cell.samplePositions()) {
            if (qualifies.test(SampleCache.get().getOrCompute(pos)) && --needed == 0) {
                return true;
            }
            if (--remaining < needed) {
                return false;
            }
        }
        return false;
    }

    @Override
    public int estimatedHeight(int x, int z) {
        Timer.Record timer = Store.getTimer(SampleProvider.class, "centerlineHeight").start();
        try {
            return baseHeight(x, z);
        } finally {
            timer.stop();
        }
    }

    private int baseHeight(int x, int z) {
        int west = x & ~3;
        int north = z & ~3;
        double a = lattice.getUnchecked(ChunkPos.asLong(west, north));
        double dx = (x & 3) / 4.0;
        double dz = (z & 3) / 4.0;
        double b = dx == 0 ? a : lattice.getUnchecked(ChunkPos.asLong(west + 4, north));
        double c = dz == 0 ? a : lattice.getUnchecked(ChunkPos.asLong(west, north + 4));
        double d = dx == 0 || dz == 0 ? c : lattice.getUnchecked(ChunkPos.asLong(west + 4, north + 4));
        return Mth.clamp(Mth.ceil(Mth.lerp2(dx, dz, a, b, c, d)) - 1, minY - 1, maxY - 1);
    }

    @Override
    public Optional<BlockPos> shoreOutlet(Boundary shore) {
        return shoreline.find(shore, this::baseHeight);
    }
}
