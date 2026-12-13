package org.sosly.rivertale.river;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;

public final class CellCrossings {
    private CellCrossings() {}

    public static Vec3 center(Cell cell) {
        return new Vec3(cell.pos().getMiddleBlockX(), cell.cellY().orElseThrow(), cell.pos().getMiddleBlockZ());
    }

    public static Vec3 between(Cell upstream, Cell downstream) {
        BlockPos crossing = upstream.pos().getCrossingBlockPosition(downstream.pos(), downstream.cellY().orElseThrow());
        return new Vec3(crossing.getX(), crossing.getY(), crossing.getZ());
    }
}
