package org.sosly.rivertale.river;

import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;

public final class RunSpline implements SplineEncoding.Stored {
    private final Vec3 start;
    private final Vec3 end;
    private final Vec3 first;
    private final Vec3 last;
    private final RiverSpline bend;
    private final double joinFraction;

    public RunSpline(Cell cell, Optional<Cell> entry, Optional<Cell> exit, long seed) {
        Vec3 center = CellCrossings.center(cell);
        start = entry.map(upstream -> CellCrossings.between(upstream, cell)).orElse(center);
        end = exit.map(downstream -> CellCrossings.between(cell, downstream)).orElse(center);
        Vec3 intoCell = horizontal(center.subtract(start)).normalize();
        Vec3 outOfCell = horizontal(end.subtract(center)).normalize();
        first = start.add(intoCell);
        last = end.subtract(outOfCell);
        double length = first.distanceTo(center) + last.distanceTo(center) + 2;
        joinFraction = 1 / length;
        bend = CourseMeander.apply(cell.pos(), seed, start, end, SplineShape.quadratic(first, center, last));
    }

    private RunSpline(Vec3[] points, RiverSpline bend, double joinFraction) {
        start = points[0];
        end = points[1];
        first = points[2];
        last = points[3];
        this.bend = bend;
        this.joinFraction = joinFraction;
    }

    @Override
    public CompoundTag encode() {
        CompoundTag tag = SplineEncoding.tag("run", bend);
        SplineEncoding.putVectors(tag, "points", start, end, first, last);
        tag.putDouble("joinFraction", joinFraction);
        return tag;
    }

    static RunSpline decode(CompoundTag tag) {
        return new RunSpline(SplineEncoding.vectors(tag, "points"), SplineEncoding.path(tag), tag.getDouble("joinFraction"));
    }

    @Override
    public Vec3 pointAt(double t) {
        if (t == 1) {
            return end;
        }
        if (t <= joinFraction) {
            return start.lerp(first, t / joinFraction);
        }
        if (t >= 1 - joinFraction) {
            return last.lerp(end, (t - (1 - joinFraction)) / joinFraction);
        }
        double u = (t - joinFraction) / (1 - 2 * joinFraction);
        Vec3 point = bend.pointAt(u);
        return new Vec3(point.x, first.y + (last.y - first.y) * u, point.z);
    }

    private static Vec3 horizontal(Vec3 vector) {
        return new Vec3(vector.x, 0, vector.z);
    }
}
