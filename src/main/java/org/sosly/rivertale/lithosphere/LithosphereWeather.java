package org.sosly.rivertale.lithosphere;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.density.Sample;
import org.sosly.rivertale.metric.Store;
import org.sosly.rivertale.metric.Timer;

final class LithosphereWeather {
    private static final double HUMID = 0.3;
    private final LoadingCache<Sample, Biome.Precipitation> precipitation;

    LithosphereWeather(BiomeResolver biomes, Climate.Sampler climate) {
        precipitation = CacheBuilder.newBuilder().weakKeys().maximumSize(CommonConfig.get().caches().samples()).build(new CacheLoader<>() {
            @Override
            public Biome.Precipitation load(Sample sample) {
                BlockPos surface = sample.pos().getMiddleBlockPosition(sample.terrainHeight() + 1);
                int x = QuartPos.fromBlock(surface.getX());
                int y = QuartPos.fromBlock(surface.getY());
                int z = QuartPos.fromBlock(surface.getZ());
                Holder<Biome> biome;
                Timer.Record timer = Store.getTimer(LithosphereSamples.class, "surfaceBiome").start();
                try {
                    biome = biomes.getNoiseBiome(x, y, z, climate);
                } finally {
                    timer.stop();
                }
                return biome.value().getPrecipitationAt(surface);
            }
        });
    }

    boolean snowy(Sample sample) {
        return precipitation.getUnchecked(sample) == Biome.Precipitation.SNOW;
    }

    boolean humidRain(Sample sample) {
        return sample.vegetation() >= HUMID && precipitation.getUnchecked(sample) == Biome.Precipitation.RAIN;
    }
}
