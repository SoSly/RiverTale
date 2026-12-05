package org.sosly.rivertale.river;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.PreparedRiverData.CellData;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LakeWaterlineTest {
    @Test
    void backsUpIntoBothLowInletsWithoutLoweringTheLakeOrRaisingTheDownstreamRiver() {
        CellPos lake = new CellPos(0, 0);
        CellPos west = new CellPos(-1, 0);
        CellPos north = new CellPos(0, -1);
        CellPos higher = new CellPos(-2, 0);
        CellPos spill = new CellPos(1, 0);
        CellPos downstream = new CellPos(2, 0);
        Watershed topology = Watershed.fromLinks(downstream, Map.of(higher, west, west, lake, north, lake, lake, spill, spill, downstream));
        Map<CellPos, CellData> cells = Map.of(lake, cell(lake, Feature.KETTLE, 83), west, cell(west, Feature.RUN, 72),
            north, cell(north, Feature.RUN, 71), higher, cell(higher, Feature.RUN, 95), spill, cell(spill, Feature.RUN, 83),
            downstream, cell(downstream, Feature.RUN, 68));
        Watershed plan = topology.withWaterlines(cells, point -> point.getX() < west.getMinBlockX() ? 95 : 75,
            63, 0, Map.of(lake, 83), Map.of(), () -> { });

        assertEquals(94, plan.waterlineSplines(higher).get(0).pointAt(0).y);
        assertEquals(82, plan.waterlineSplines(west).get(0).pointAt(1).y);
        assertEquals(82, plan.waterlineSplines(north).get(0).pointAt(1).y);
        for (RiverSpline path : plan.waterlineSplines(lake)) {
            assertEquals(82, path.pointAt(0).y);
            assertEquals(82, path.pointAt(1).y);
        }
        List<RiverSpline> exit = plan.waterlineSplines(spill);
        assertEquals(82, exit.get(0).pointAt(0).y);
        assertEquals(67, exit.get(exit.size() - 1).pointAt(1).y);
    }

    private static CellData cell(CellPos pos, Feature feature, int height) {
        return new CellData(new Cell(pos, Set.of()).withFeature(feature).withCellY(height), height);
    }
}
