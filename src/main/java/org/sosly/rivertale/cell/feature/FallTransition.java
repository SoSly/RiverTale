package org.sosly.rivertale.cell.feature;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.river.RiverSpline;

/** Fits connected reaches in horizontal course distance. A setback moves a water elevation upstream along its own course. */
final class FallTransition {
    // Limiting the change in setback to less than the run keeps stations in downstream order.
    private static final double BLEND_GRADE = 0.5;
    private final List<Station> stations = new ArrayList<>();
    private final List<Span> spans = new ArrayList<>();
    private final ToIntFunction<BlockPos> ground;

    FallTransition(ToIntFunction<BlockPos> ground) {
        this.ground = ground;
    }

    void append(FaceInset reach) {
        int start = Math.max(0, stations.size() - 1);
        if (stations.isEmpty()) {
            stations.add(new Station(reach.pointAt(0), 0, reach.section(0)));
        }
        Station previous = stations.get(start);
        previous.fixed |= reach.path().tunnelClearanceAt(0) > 0;
        for (int i = 1; i <= reach.steps(); i++) {
            double t = (double) i / reach.steps();
            Vec3 point = reach.pointAt(t);
            double run = Math.hypot(point.x - previous.point.x, point.z - previous.point.z);
            Station next = new Station(point, previous.distance + run, reach.section(t));
            next.fixed = reach.path().tunnelClearanceAt(t) > 0;
            if (!previous.fixed && !next.fixed && SteepFace.applies(previous.point, point)) {
                double normalXz = (previous.point.y - point.y) / previous.point.distanceTo(point);
                previous.front = Math.max(previous.front, SteepFace.OUTWARD_CLEARANCE / normalXz);
                next.front = Math.max(next.front, SteepFace.OUTWARD_CLEARANCE / normalXz);
            }
            stations.add(next);
            previous = next;
        }
        spans.add(new Span(reach, start));
    }

    void fit(Map<RiverSpline, RiverSpline> result, Runnable checkCancelled) {
        stations.get(0).fixed = true;
        stations.get(stations.size() - 1).fixed = true;
        boolean exposed = false;
        for (int i = 0; i < stations.size(); i++) {
            if ((i & 255) == 0) {
                checkCancelled.run();
            }
            Station station = stations.get(i);
            if (station.front > 0 && !station.fixed) {
                station.setback = measure(station, station.section.wetRadius(), station.front);
                exposed |= station.setback > 0;
            }
        }
        if (exposed) {
            blend();
            for (Station station : stations) {
                if (station.front == 0 && station.setback > 0) {
                    // At the lip and landing the bed carver also needs a solid bank just outside the wet edge.
                    station.setback = Math.max(station.setback, measure(station, station.section.wetRadius() + 1, 0));
                }
            }
            blend();
        }
        boolean nextStartsSteep = false;
        for (int i = spans.size() - 1; i >= 0; i--) {
            Span span = spans.get(i);
            RiverSpline path = exposed ? fitted(span, nextStartsSteep) : span.reach.path();
            result.put(span.reach, path);
            double first = 1.0 / span.reach.steps();
            nextStartsSteep = exposed && path.tunnelClearanceAt(0) == 0 && path.tunnelClearanceAt(first) == 0
                && SteepFace.applies(path.pointAt(0), path.pointAt(first));
        }
    }

    private double measure(Station station, double radius, double front) {
        int intervals = Math.max(2, Mth.ceil(2 * radius));
        int y = Mth.floor(station.point.y);
        double distance = station.distance + front;
        int supported = support(distance, radius, intervals, y);
        if (supported == intervals + 1) {
            return 0;
        }
        if (front > 0 && supported == 0) {
            int atFace = support(station.distance, radius, intervals, y);
            if (atFace == 0 || atFace == intervals + 1) {
                return 0;
            }
        }
        double grooveDepth = station.section.depth() + SteepFace.EXTRA_INWARD_DEPTH + SteepFace.OUTWARD_CLEARANCE;
        int localReach = Mth.ceil(grooveDepth * Math.max(1, front / SteepFace.OUTWARD_CLEARANCE));
        int best = 0;
        for (int move = 1; move <= localReach; move++) {
            int count = support(distance - move, radius, intervals, y);
            if (count > supported) {
                best = move;
                supported = count;
            }
            if (count == intervals + 1) {
                break;
            }
        }
        return best;
    }

    private int support(double distance, double radius, int intervals, int y) {
        int i = segment(distance);
        Station a = stations.get(i);
        Station b = stations.get(i + 1);
        if (b.distance <= a.distance) {
            return 0;
        }
        Vec3 center = interpolate(a, b, distance);
        Vec3 across = SteepFace.across(b.point.subtract(a.point));
        int supported = 0;
        for (int j = 0; j <= intervals; j++) {
            double lateral = radius * (2.0 * j / intervals - 1);
            BlockPos column = BlockPos.containing(center.x + across.x * lateral, 0, center.z + across.z * lateral);
            if (ground.applyAsInt(column) >= y) {
                supported++;
            }
        }
        return supported;
    }

    private void blend() {
        int last = stations.size() - 1;
        spread(0, last, 1);
        spread(last, 0, -1);
        constrain(0, last, 1);
        constrain(last, 0, -1);
    }

    private void spread(int start, int end, int step) {
        Station previous = stations.get(start);
        for (int i = start + step; i != end + step; i += step) {
            Station next = stations.get(i);
            double change = BLEND_GRADE * Math.abs(next.distance - previous.distance);
            next.setback = next.fixed ? 0 : Math.max(next.setback, previous.setback - change);
            previous = next;
        }
    }

    private void constrain(int start, int end, int step) {
        Station previous = stations.get(start);
        for (int i = start + step; i != end + step; i += step) {
            Station next = stations.get(i);
            double change = BLEND_GRADE * Math.abs(next.distance - previous.distance);
            next.setback = Math.min(next.setback, previous.setback + change);
            previous = next;
        }
    }

    private RiverSpline fitted(Span span, boolean endsAtFall) {
        Vec3[] shifts = null;
        for (int i = 0; i <= span.reach.steps(); i++) {
            Station station = stations.get(span.start + i);
            if (station.setback == 0) {
                continue;
            }
            if (shifts == null) {
                shifts = new Vec3[span.reach.steps() + 1];
                Arrays.fill(shifts, Vec3.ZERO);
            }
            double fitted = station.distance - station.setback;
            int segment = segment(fitted);
            Vec3 moved = interpolate(stations.get(segment), stations.get(segment + 1), fitted);
            shifts[i] = new Vec3(moved.x - station.point.x, 0, moved.z - station.point.z);
        }
        return shifts == null ? span.reach.path() : new FaceInset.Fitted(span.reach.path(), shifts, endsAtFall);
    }

    private int segment(double distance) {
        int low = 0;
        int high = stations.size() - 1;
        while (high - low > 1) {
            int middle = (high + low) >>> 1;
            if (stations.get(middle).distance <= distance) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return low;
    }

    private static Vec3 interpolate(Station a, Station b, double distance) {
        double run = b.distance - a.distance;
        return run == 0 ? a.point : a.point.lerp(b.point, Mth.clamp((distance - a.distance) / run, 0, 1));
    }

    private static final class Station {
        private final Vec3 point;
        private final double distance;
        private final ChannelSection section;
        private boolean fixed;
        private double front;
        private double setback;

        private Station(Vec3 point, double distance, ChannelSection section) {
            this.point = point;
            this.distance = distance;
            this.section = section;
        }
    }

    private record Span(FaceInset reach, int start) {}
}
