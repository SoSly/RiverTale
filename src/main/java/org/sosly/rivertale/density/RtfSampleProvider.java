package org.sosly.rivertale.density;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.sosly.rivertale.metric.Store;
import org.sosly.rivertale.metric.Timer;
import raccoonman.reterraforged.world.worldgen.GeneratorContext;
import raccoonman.reterraforged.world.worldgen.RTFRandomState;
import raccoonman.reterraforged.world.worldgen.cell.Cell;
import raccoonman.reterraforged.world.worldgen.cell.heightmap.Heightmap;
import raccoonman.reterraforged.world.worldgen.cell.heightmap.Levels;
import raccoonman.reterraforged.world.worldgen.densityfunction.CellSampler;

public class RtfSampleProvider implements SampleProvider {
    private final Heightmap heightmap;
    private final Levels levels;

    @Nullable
    static TerrainAccess open(ServerLevel level) {
        if (!((Object) level.getChunkSource().randomState() instanceof RTFRandomState state) || state.generatorContext() == null) {
            return null;
        }
        GeneratorContext context = state.generatorContext();
        RtfSampleProvider samples = new RtfSampleProvider(context.generator.getHeightmap(), context.levels);
        return new TerrainAccess("ReTerraForged", context.levels.waterLevel, samples, (biome, surface) -> samples.isFrozen(surface));
    }

    RtfSampleProvider(Heightmap heightmap, Levels levels) {
        this.heightmap = heightmap;
        this.levels = levels;
    }

    @Override
    public Sample sampleCore(ChunkPos pos) {
        Timer.Record timer = Store.getTimer(SampleProvider.class, "sampleCore").start();
        try {
            Cell cell = sampleClimate(pos.getMiddleBlockX(), pos.getMiddleBlockZ());

            return new Sample(
                pos,
                CellSampler.Field.CONTINENT.read(cell, heightmap),
                levels.scale(cell.height),
                cell.terrain.isDeepOcean() || cell.terrain.isShallowOcean(),
                (double) cell.erosion,
                (double) cell.weirdness,
                (double) cell.temperature,
                (double) cell.moisture
            );
        } finally {
            timer.stop();
        }
    }

    boolean isFrozen(BlockPos pos) {
        return temperatureAt(pos) <= -0.5;
    }

    public double temperatureAt(BlockPos pos) {
        return sampleClimate(pos.getX(), pos.getZ()).temperature;
    }

    private Cell sampleClimate(int x, int z) {
        Cell cell = new Cell();
        heightmap.applyTerrain(cell, x, z);
        heightmap.applyClimate(cell, x, z, true);
        return cell;
    }

    @Override
    public int estimatedHeight(int x, int z) {
        Timer.Record timer = Store.getTimer(SampleProvider.class, "centerlineHeight").start();
        try {
            Cell cell = new Cell();
            heightmap.applyTerrain(cell, x, z);
            return levels.scale(cell.height);
        } finally {
            timer.stop();
        }
    }

}
