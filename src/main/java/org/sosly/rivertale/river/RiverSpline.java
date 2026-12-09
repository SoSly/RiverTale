package org.sosly.rivertale.river;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** One continuous path in downstream order, in world block coordinates. */
@FunctionalInterface
public interface RiverSpline {
    /** Samples the path from its start (0) to its end (1). */
    Vec3 pointAt(double t);

    /** Returns the desired surface lowering in sixteenths of a block for the selected top water block. */
    default int surfaceLoweringAt(double t, int waterY) {
        return 0;
    }

    /** Returns the clearance above the top water block, or zero for an open channel. */
    default int tunnelClearanceAt(double t) {
        return 0;
    }

    /** Zero at a cave mouth, rising to one where the normal tunnel profile resumes. */
    default double mouthProgressAt(double t) {
        return 1;
    }

    default RiverSpline asWaterline(int seaLevel) {
        return t -> {
            Vec3 point = pointAt(t);
            return new Vec3(point.x, waterlineY(point.y, seaLevel), point.z);
        };
    }

    default List<Vec3> previewPoints() {
        Vec3 start = pointAt(0);
        Vec3 end = pointAt(1);
        double length = start.distanceTo(end);
        int steps = Math.max(2, (int) Math.ceil(length / 4));
        double nearJoin = 0.5 / Math.max(2, length * 2);
        List<Vec3> points = new ArrayList<>(steps + 3);
        points.add(start);
        points.add(pointAt(nearJoin));
        for (int i = 1; i < steps; i++) {
            points.add(pointAt((double) i / steps));
        }
        points.add(pointAt(1 - nearJoin));
        points.add(end);
        return points;
    }

    static double waterlineY(double referenceY, int seaLevel) {
        return Math.max(seaLevel - 1.0, referenceY - 1.0);
    }
}
