package org.sosly.rivertale.cell;

import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.Watershed;

public record CellClassifier(int seaLevel, PositionalRandomFactory craterRandom) {
    public Cell preclassify(CellPos pos) {
        CellCache cache = CellCache.get();
        Cell cell = cache.getOrComputeWithFlow(pos);
        return cell.feature() == Feature.NONE ? cache.setFeatureIfNone(Feature.classifyTerrain(cell, this)) : cell;
    }

    public static Cell qualifyWatershed(CellPos pos, Watershed watershed) {
        CellCache cache = CellCache.get();
        Cell cell = watershed.elevatedCell(pos);
        if (cell == null || cell.feature() != Feature.SNOWMELT) {
            cell = cache.getOrCompute(pos);
        }
        if (cell.feature() == Feature.SNOWMELT) {
            return Feature.classifyWatershed(cell, watershed);
        }
        return cell.feature() == Feature.NONE ? cache.setFeatureIfNone(Feature.classifyWatershed(cell, watershed)) : cell;
    }
}
