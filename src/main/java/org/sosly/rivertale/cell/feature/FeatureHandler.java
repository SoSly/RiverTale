package org.sosly.rivertale.cell.feature;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellClassifier;
import org.sosly.rivertale.river.CellCrossings;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.SplineShape;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.CarveProposal;

public interface FeatureHandler {
    boolean classify(Cell cell, @Nullable Watershed watershed);

    default boolean classifyTerrain(Cell cell, CellClassifier classifier) {
        return classify(cell, null);
    }

    /** Returns proposed bed and bank cuts for columns in the target chunk without changing blocks. */
    default List<CarveProposal> carve(Cell cell, Watershed watershed, ChunkPos chunk, long meanderSeed, int seaLevel) {
        return List.of();
    }

    /** Returns the waterline paths used for carving and display. */
    default List<RiverSpline> buildWaterlineSplines(Cell cell, List<Cell> entries, Optional<Cell> exit, long meanderSeed, int seaLevel) {
        return buildSplines(cell, entries, exit, meanderSeed).stream().map(spline -> spline.asWaterline(seaLevel)).toList();
    }

    /** Returns independent downstream paths, sharing the outgoing leg when tributaries merge. */
    default List<RiverSpline> buildSplines(Cell cell, List<Cell> entries, Optional<Cell> exit, long meanderSeed) {
        if (entries.isEmpty() && exit.isEmpty()) {
            return List.of();
        }
        Vec3 center = CellCrossings.center(cell);
        List<RiverSpline> paths = new ArrayList<>();
        for (Cell entry : entries) {
            Vec3 start = CellCrossings.between(entry, cell);
            paths.add(SplineShape.line(start, center));
        }
        exit.ifPresent(next -> paths.add(SplineShape.exitLeg(center, CellCrossings.between(cell, next))));
        return List.copyOf(paths);
    }
}
