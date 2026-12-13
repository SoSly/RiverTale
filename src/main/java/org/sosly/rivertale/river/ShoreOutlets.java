package org.sosly.rivertale.river;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.core.CellPos;

record ShoreOutlets(Map<CellPos, CellPos> crossings, Map<CellPos, BlockPos> water) {
    List<RiverSpline> connect(Cell cell, List<RiverSpline> paths, int seaLevel) {
        BlockPos outlet = water.get(cell.pos());
        if (outlet == null) {
            return paths;
        }
        Vec3 start = paths.isEmpty() ? new Vec3(cell.pos().getMiddleBlockX(), RiverSpline.waterlineY(cell.cellY().orElseThrow(), seaLevel),
            cell.pos().getMiddleBlockZ()) : paths.get(paths.size() - 1).pointAt(1);
        Vec3 end = new Vec3(outlet.getX() + 0.5, outlet.getY(), outlet.getZ() + 0.5);
        List<RiverSpline> connected = new ArrayList<>(paths);
        connected.add(SplineShape.line(start, end));
        return connected;
    }
}
