package org.sosly.rivertale.cell.feature;

import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.river.Watershed;

public class Subterranean implements FeatureHandler {
    @Override
    public boolean classify(Cell cell, Watershed watershed) {
        return watershed != null && watershed.undergroundFeature(cell.pos()).orElse(Feature.NONE) == Feature.SUBTERRANEAN;
    }
}
