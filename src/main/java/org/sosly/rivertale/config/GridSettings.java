package org.sosly.rivertale.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public record GridSettings(int cellSize, int regionSize) {
    static final int MIN_CELL_SIZE = 1;
    static final int MAX_CELL_SIZE = 8;
    static final int MIN_REGION_SIZE = 8;
    static final int MAX_REGION_SIZE = 64;

    public GridSettings {
        validate(cellSize, regionSize);
    }

    static void validate(int cellSize, int regionSize) {
        if (cellSize < MIN_CELL_SIZE || cellSize > MAX_CELL_SIZE) {
            throw new IllegalArgumentException("cellSize must be 1-8 chunks");
        }
        if (regionSize < MIN_REGION_SIZE || regionSize > MAX_REGION_SIZE) {
            throw new IllegalArgumentException("regionSize must be 8-64 cells");
        }
    }

    public Optional<String> mismatchWarning(GridSettings configured) {
        List<String> differences = new ArrayList<>(2);
        if (configured.cellSize != cellSize) {
            differences.add("cellSize (configured " + configured.cellSize + ", saved " + cellSize + ")");
        }
        if (configured.regionSize != regionSize) {
            differences.add("regionSize (configured " + configured.regionSize + ", saved " + regionSize + ")");
        }
        if (differences.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("RiverTale grid settings differ: " + String.join(", ", differences) + ". This world will use its saved values.");
    }
}
