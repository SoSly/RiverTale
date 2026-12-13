package org.sosly.rivertale.cell.feature;

import java.util.List;
import java.util.Optional;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellClassifier;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.SourceChannel;

public class Seep implements SourceFeature {

    @Override
    public boolean classifyTerrain(Cell cell, CellClassifier classifier) {
        if (cell.hasInflowingNeighbor()) {
            return false;
        }
        return SampleCache.get().provider().isSeepTerrain(cell, CommonConfig.get().sources());
    }

    @Override
    public List<RiverSpline> buildSplines(Cell cell, List<Cell> entries, Optional<Cell> exit, long meanderSeed) {
        if (!entries.isEmpty() || exit.isEmpty()) {
            return SourceFeature.super.buildSplines(cell, entries, exit, meanderSeed);
        }
        SourceChannel channel = new SourceChannel(cell, exit.get(), meanderSeed);
        return List.of(channel.toExit(channel.origin(0.4, 0)));
    }
}
