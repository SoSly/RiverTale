package org.sosly.rivertale.cell.feature;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.world.level.ChunkPos;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.CarveProposal;
import org.sosly.rivertale.terrain.CourseCarver;

public interface LakeInlet extends FeatureHandler {
    @Override
    default List<CarveProposal> carve(Cell lake, Watershed watershed, ChunkPos chunk, long seed, int seaLevel) {
        if (lake.cellY().isEmpty()) {
            return List.of();
        }
        List<Cell> entries = watershed.upstream(lake.pos()).stream().sorted(Comparator.comparingLong(CellPos::toLong))
            .map(watershed::elevatedCell).toList();
        List<RiverSpline> paths = watershed.waterlineSplines(lake.pos());
        if (paths.isEmpty()) {
            paths = buildWaterlineSplines(lake, entries, Optional.empty(), seed, seaLevel);
        }
        List<CarveProposal> cuts = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            Cell river = entries.get(i);
            if (river.feature() == Feature.KETTLE || river.feature() == Feature.ENDORHEIC) {
                continue;
            }
            OptionalDouble flow = watershed.flow(river.pos());
            if (flow.isPresent()) {
                cuts.addAll(CourseCarver.inlet(paths.get(i), flow.getAsDouble(), chunk));
            }
        }
        OptionalDouble outflow = watershed.flow(lake.pos());
        if (watershed.hasSpillway(lake.pos()) && paths.size() > entries.size() && outflow.isPresent()) {
            double flow = outflow.getAsDouble();
            cuts.addAll(CourseCarver.carve(List.of(paths.get(paths.size() - 1)), flow, flow, chunk, CommonConfig.get().cellBlocks()));
        }
        return cuts;
    }
}
