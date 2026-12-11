package org.sosly.rivertale.density;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext;
import net.minecraft.world.level.levelgen.NoiseSettings;

final class VanillaSurfaceHeight {
    private final DensityFunction density;
    private final int minY;
    private final int maxY;
    private final int step;

    VanillaSurfaceHeight(DensityFunction density, NoiseSettings settings) {
        this.density = density.mapAll(new NoiseTerrainDensityCache());
        minY = settings.minY();
        maxY = minY + settings.height();
        step = settings.getCellHeight();
    }

    double estimate(SinglePointContext column) {
        int x = column.blockX();
        int z = column.blockZ();
        double above = density.compute(new SinglePointContext(x, maxY, z));
        if (above > 0) {
            return maxY;
        }
        for (int y = maxY - step; y >= minY; y -= step) {
            double below = density.compute(new SinglePointContext(x, y, z));
            if (below > 0) {
                return y + step * below / (below - above);
            }
            above = below;
        }
        return minY;
    }
}
