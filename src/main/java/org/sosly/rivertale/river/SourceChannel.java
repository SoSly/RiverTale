package org.sosly.rivertale.river;

import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;

public final class SourceChannel {
    private final Cell cell;
    private final Vec3 center;
    private final Vec3 crossing;
    private final Vec3 downstream;
    private final Vec3 across;
    private final double size;
    private final long seed;

    public SourceChannel(Cell cell, Cell exit, long seed) {
        this.cell = cell;
        this.seed = seed;
        center = CellCrossings.center(cell);
        crossing = CellCrossings.between(cell, exit);
        downstream = new Vec3(crossing.x - center.x, 0, crossing.z - center.z).normalize();
        across = new Vec3(-downstream.z, 0, downstream.x);
        size = cell.pos().getMaxBlockX() - cell.pos().getMinBlockX();
    }

    /** Along is a fraction of the center-to-crossing distance; lateral is a fraction of cell width. */
    public Vec3 origin(double along, double lateral) {
        return new Vec3(center.x + (crossing.x - center.x) * along, center.y,
            center.z + (crossing.z - center.z) * along).add(across.scale(lateral * size));
    }

    public RiverSpline toExit(Vec3 start) {
        Vec3 last = crossing.subtract(downstream);
        double run = last.subtract(start).dot(downstream);
        Vec3 control = last.subtract(downstream.scale(run / 2));
        double approachFraction = run / (run + 1);
        RiverSpline curve = SplineShape.graded(SplineShape.quadratic(start, control, last), start.y, last.y);
        RiverSpline bend = CourseMeander.apply(cell.pos(), seed, start, crossing, curve);
        return SplineShape.join(bend, SplineShape.line(last, crossing), approachFraction);
    }

    public RiverSpline rill(RiverSpline channel, double lateral, double startAt, double mergeAt) {
        Vec3 offset = across.scale(lateral * size);
        return SplineShape.rill(channel, offset, startAt, mergeAt);
    }
}
