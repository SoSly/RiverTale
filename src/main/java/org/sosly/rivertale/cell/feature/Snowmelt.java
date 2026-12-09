package org.sosly.rivertale.cell.feature;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import javax.annotation.Nullable;
import net.minecraft.world.level.ChunkPos;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellCache;
import org.sosly.rivertale.cell.feature.ChannelSection.Profile;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.config.SourceConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.CarveProposal;

public class Snowmelt implements SourceFeature {

    @Override
    public boolean classify(Cell cell, Watershed watershed) {
        SourceConfig config = CommonConfig.get().sources();
        int height = cell.averageEstimatedTerrainHeight();
        if (height < config.snowmeltMinHeight() || !isLand(cell) || !isSnowBearing(cell, config)) {
            return false;
        }

        int contributors = 0;
        List<Cell> directInflows = new ArrayList<>();
        for (FlowDirection direction : FlowDirection.D8) {
            Cell inflow = primaryInflow(cell.pos(), height, direction);
            if (inflow == null) {
                continue;
            }
            if (isSnowBearing(inflow, config) && ++contributors == 2) {
                return true;
            }
            directInflows.add(inflow);
        }
        for (Cell connector : directInflows) {
            int connectorHeight = connector.averageEstimatedTerrainHeight();
            for (FlowDirection direction : FlowDirection.D8) {
                Cell inflow = primaryInflow(connector.pos(), connectorHeight, direction);
                if (inflow != null && isSnowBearing(inflow, config) && ++contributors == 2) {
                    return true;
                }
            }
        }
        return false;
    }

    @Nullable
    private Cell primaryInflow(CellPos target, int height, FlowDirection direction) {
        CellCache cache = CellCache.get();
        CellPos pos = target.relative(direction);
        Cell neighbor = cache.getOrCompute(pos);
        if (neighbor.averageEstimatedTerrainHeight() <= height || !isLand(neighbor)) {
            return null;
        }
        List<FlowDirection> arrows = cache.getOrComputeWithFlow(pos).flowDirections();
        return !arrows.isEmpty() && arrows.get(0) == direction.opposite() ? neighbor : null;
    }

    private boolean isLand(Cell cell) {
        return !cell.isOcean() && !cell.isBasin();
    }

    private boolean isSnowBearing(Cell cell, SourceConfig config) {
        return SampleCache.get().provider().isSnowBearing(cell, config);
    }

    @Override
    public List<CarveProposal> carveHeadwater(List<RiverSpline> paths, double flow, ChunkPos chunk, int size) {
        List<CarveProposal> proposals = new ArrayList<>();
        for (int i = 0; i < paths.size(); i++) {
            boolean stem = i == paths.size() - 1;
            double discharge = stem ? flow : flow / 2;
            Profile profile = stem ? Profile.HEADWATER_OUTLET : Profile.HEADWATER;
            proposals.addAll(CourseCarver.carve(List.of(paths.get(i)), discharge, discharge, chunk, size, profile));
        }
        return proposals;
    }

    @Override
    public List<RiverSpline> buildSplines(Cell cell, List<Cell> entries, Optional<Cell> exit, long meanderSeed) {
        if (!entries.isEmpty() || exit.isEmpty()) {
            return SourceFeature.super.buildSplines(cell, entries, exit, meanderSeed);
        }
        SourceChannel channel = new SourceChannel(cell, exit.get(), meanderSeed);
        RiverSpline main = channel.toExit(channel.origin(-0.6, 0));
        SplittableRandom layout = new SplittableRandom(meanderSeed ^ cell.pos().toLong()).split();
        double mergeAt = layout.nextDouble(0.39, 0.63);
        double stagger = layout.nextDouble(0.07, 0.18);
        boolean leftStartsFirst = layout.nextBoolean();
        double left = layout.nextDouble(-0.19, -0.095);
        double right = layout.nextDouble(0.095, 0.19);
        return List.of(channel.rill(main, left, leftStartsFirst ? 0 : stagger, mergeAt),
            channel.rill(main, right, leftStartsFirst ? stagger : 0, mergeAt),
            t -> main.pointAt(mergeAt + t * (1 - mergeAt)));
    }
}
