package org.sosly.rivertale.region;

import java.util.ArrayList;
import java.util.List;
import org.sosly.rivertale.cell.CellCache;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.Boundary;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.terrain.Coastal;
import org.sosly.rivertale.terrain.Fluvial;

public record Region(RegionPos pos, RegionType type, List<Boundary> boundaries) {

    public Region(RegionPos pos, RegionType type) {
        this(pos, type, List.of());
    }

    static Region create(RegionPos pos, CellCache cellCache, SampleCache sampleCache, int seaLevel) {
        RegionType type = RegionTypeCache.get().getOrCompute(pos, sampleCache);
        List<Boundary> boundaries = switch (type) {
            case COASTAL -> Coastal.boundaries(pos, cellCache, seaLevel);
            case FLUVIAL, INLAND -> Fluvial.boundaries(pos, cellCache, seaLevel);
            default -> List.of();
        };
        return new Region(pos, type, boundaries);
    }

    public Region withBoundaries(List<Boundary> boundaries) {
        return new Region(pos, type, boundaries);
    }

    public List<CellPos> cells() {
        List<CellPos> result = new ArrayList<>();
        CellPos min = pos.getMinCell();
        int count = CommonConfig.get().cellsPerRegion();
        for (int x = 0; x < count; x++) {
            for (int z = 0; z < count; z++) {
                result.add(new CellPos(min.x() + x, min.z() + z));
            }
        }
        return result;
    }
}
