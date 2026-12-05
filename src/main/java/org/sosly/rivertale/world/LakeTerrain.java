package org.sosly.rivertale.world;

import java.util.Arrays;
import java.util.function.Function;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction.FunctionContext;
import net.minecraft.world.level.levelgen.DensityFunctions.BeardifierOrMarker;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

public final class LakeTerrain implements Function<ChunkPos, int[]> {
    private final RandomState random;
    private final NoiseGeneratorSettings generator;
    private final NoiseSettings settings;
    private final Aquifer.FluidPicker fluids;

    public LakeTerrain(RandomState random, NoiseGeneratorSettings generator, LevelHeightAccessor height) {
        this.random = random;
        this.generator = generator;
        settings = generator.noiseSettings().clampToHeightAccessor(height);
        Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
        Aquifer.FluidStatus sea = new Aquifer.FluidStatus(generator.seaLevel(), generator.defaultFluid());
        fluids = (x, y, z) -> y < Math.min(-54, generator.seaLevel()) ? lava : sea;
    }

    @Override
    public int[] apply(ChunkPos chunk) {
        return new SurfaceNoise(chunk).heights(chunk);
    }

    private enum NoStructures implements BeardifierOrMarker {
        INSTANCE;

        @Override
        public double compute(FunctionContext context) {
            return 0;
        }

        @Override
        public double minValue() {
            return 0;
        }

        @Override
        public double maxValue() {
            return 0;
        }
    }

    private final class SurfaceNoise extends NoiseChunk {
        SurfaceNoise(ChunkPos chunk) {
            super(16 / settings.getCellWidth(), random, chunk.getMinBlockX(), chunk.getMinBlockZ(), settings,
                NoStructures.INSTANCE, generator, fluids, Blender.empty());
        }

        int[] heights(ChunkPos chunk) {
            int width = settings.getCellWidth();
            int stepY = settings.getCellHeight();
            int cells = 16 / width;
            int[] heights = new int[256];
            Arrays.fill(heights, settings.minY() - 1);
            initializeForFirstCellX();
            for (int x = 0; x < cells; x++) {
                advanceCellX(x);
                for (int z = 0; z < cells; z++) {
                    sampleCell(chunk, heights, x * width, z * width, stepY, width);
                }
                swapSlices();
            }
            stopInterpolation();
            return heights;
        }

        private void sampleCell(ChunkPos chunk, int[] heights, int x, int z, int stepY, int width) {
            int remaining = width * width;
            int unresolved = settings.minY() - 1;
            for (int cellY = settings.height() / stepY - 1; cellY >= 0 && remaining > 0; cellY--) {
                selectCellYZ(cellY, z / width);
                for (int dy = stepY - 1; dy >= 0 && remaining > 0; dy--) {
                    int y = settings.minY() + cellY * stepY + dy;
                    updateForY(y, (double) dy / stepY);
                    for (int dx = 0; dx < width; dx++) {
                        updateForX(chunk.getMinBlockX() + x + dx, (double) dx / width);
                        for (int dz = 0; dz < width; dz++) {
                            int index = (x + dx) * 16 + z + dz;
                            if (heights[index] != unresolved) {
                                continue;
                            }
                            updateForZ(chunk.getMinBlockZ() + z + dz, (double) dz / width);
                            BlockState block = getInterpolatedState();
                            if (Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(block == null ? generator.defaultBlock() : block)) {
                                heights[index] = y;
                                remaining--;
                            }
                        }
                    }
                }
            }
        }
    }
}
