package org.sosly.rivertale.density;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.config.SourceConfig;
import org.sosly.rivertale.core.Boundary;

/** Seeded, world-scoped terrain queries. Preparation and chunk workers may query concurrently. */
public interface SampleProvider {
    /** Chunk-center base terrain and climate signals. Higher temperature means warmer; higher vegetation means wetter. */
    Sample sampleCore(ChunkPos pos);

    /** Estimated solid base terrain at this block column, without loading or generating chunks. */
    int estimatedHeight(int x, int z);

    default boolean isSnowBearing(Cell cell, SourceConfig config) {
        return cell.averageTemperature() < config.snowmeltMaxTemperature();
    }

    default boolean isSeepTerrain(Cell cell, SourceConfig config) {
        return cell.averageVegetation() > config.seepMinVegetation() && cell.averageErosion() < config.seepMaxErosion();
    }

    default boolean isInlandWater(Sample sample, int seaLevel) {
        return !sample.isOcean() && sample.terrainHeight() < seaLevel;
    }

    /** A pre-generation estimate of where to join standing water, at the expected water surface Y. */
    default Optional<BlockPos> shoreOutlet(Boundary shore) {
        return Optional.empty();
    }

    default double sample(DensityField field, ChunkPos pos) {
        Sample sample = sampleCore(pos);
        return switch (field) {
            case CONTINENTS -> sample.continents();
            case EROSION -> sample.erosion();
            case RIDGES -> sample.ridges();
            case TEMPERATURE -> sample.temperature();
            case VEGETATION -> sample.vegetation();
        };
    }
}
