package org.sosly.rivertale.client;

import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.cell.CellType;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.core.CellPos;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RiverCellLabelsTest {
    @Test
    void undergroundTagsKeepTheUndergroundColorWithoutChangingTheFeature() {
        CellPos pos = new CellPos(0, 0);
        for (CellTag tag : Set.of(CellTag.SWALLET, CellTag.RESURGENCE, CellTag.SUBTERRANEAN)) {
            ClientRegionCache.Cell cell = new ClientRegionCache.Cell(pos, Feature.WATERFALL, Set.of(tag),
                80, OptionalInt.empty(), OptionalDouble.empty(), 0);
            assertEquals(Feature.WATERFALL, cell.feature());
            assertEquals(CellType.UNDERGROUND, cell.displayType());
        }
        ClientRegionCache.Cell open = new ClientRegionCache.Cell(pos, Feature.WATERFALL, 80, OptionalInt.empty(), OptionalDouble.empty());
        assertEquals(CellType.COURSE, open.displayType());
    }

    @Test
    void cellYValueIsOrangeWhenRaisedCyanWhenLoweredAndGrayWhenUnchanged() {
        assertEquals(0xFFFFA044, RiverCellLabels.cellYColor(77, 72));
        assertEquals(0xFF00FFFF, RiverCellLabels.cellYColor(66, 72));
        assertEquals(0xFFD0D0D0, RiverCellLabels.cellYColor(72, 72));
    }
}
