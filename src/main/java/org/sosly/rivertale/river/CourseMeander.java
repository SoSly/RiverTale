package org.sosly.rivertale.river;

import java.util.SplittableRandom;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.core.CellPos;

public final class CourseMeander {
    private CourseMeander() {}

    public static RiverSpline apply(CellPos cell, long seed, Vec3 start, Vec3 end, RiverSpline bend) {
        Vec3 across = new Vec3(start.z - end.z, 0, end.x - start.x).normalize();
        double size = cell.getMaxBlockX() - cell.getMinBlockX();
        double distance = new SplittableRandom(seed ^ cell.toLong()).nextDouble(-0.125, 0.125) * size;
        Vec3 offset = across.scale(distance);
        return SplineShape.meander(bend, offset);
    }
}
