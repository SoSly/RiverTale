package org.sosly.rivertale.river;

import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.Flowline.Lake;
import org.sosly.rivertale.river.PreparedRiverData.CellData;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LakeWaterlineTest {
    @Test
    void lowestPlannedInletCapsBothShoreCellsIncludingAnOffRouteMember() {
        CellPos inlet = new CellPos(0, 0);
        CellPos pocket = new CellPos(1, 0);
        CellPos west = new CellPos(-1, 0);
        CellPos north = new CellPos(0, -1);
        Lake lake = new Lake(Feature.KETTLE, Map.of(inlet, 2, pocket, 3));
        Watershed watershed = mock(Watershed.class);
        when(watershed.allCells()).thenReturn(Set.of(west, north, inlet));
        when(watershed.upstream(inlet)).thenReturn(Set.of(west, north));
        when(watershed.waterlineSplines(west)).thenReturn(List.of(t -> new Vec3(t, 82, 0)));
        when(watershed.waterlineSplines(north)).thenReturn(List.of(t -> new Vec3(0, 79.5, t)));
        Map<CellPos, CellData> cells = Map.of(inlet, new CellData(new Cell(inlet, Set.of()).withOverFill(2), 80),
            pocket, new CellData(new Cell(pocket, Set.of()).withOverFill(3), 79));

        assertEquals(Map.of(inlet, 79, pocket, 79), RiverNetwork.lakeInletCaps(List.of(lake), List.of(watershed), cells));
    }
}
