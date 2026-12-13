package org.sosly.rivertale.river;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.core.CellPos;

final class SurfaceTaperPlanner {
    private static final double MAX_APPROACH = 8;
    private static final double MIN_APPROACH = 1;
    private static final double EPSILON = 1e-6;
    private static final int HALF_BLOCK_IN_SIXTEENTHS = 8;

    private SurfaceTaperPlanner() {}

    static Map<CellPos, List<RiverSpline>> plan(Watershed watershed, Map<CellPos, ? extends List<? extends RiverSpline>> waterlines,
                                                Runnable checkCancelled) {
        Map<CellPos, List<Track>> tracks = new HashMap<>();
        for (var cell : waterlines.entrySet()) {
            checkCancelled.run();
            tracks.put(cell.getKey(), cell.getValue().stream().map(Track::new).toList());
        }
        for (Map.Entry<CellPos, List<Track>> cell : tracks.entrySet()) {
            checkCancelled.run();
            List<Track> local = cell.getValue();
            List<Track> downstream = tracks.getOrDefault(watershed.downstream(cell.getKey()), List.of());
            for (int i = 0; i < local.size(); i++) {
                Track track = local.get(i);
                if (track.bands.isEmpty()) {
                    continue;
                }
                Track next = startingAt(track.end, local.subList(i + 1, local.size()));
                if (next == null) {
                    next = startingAt(track.end, downstream);
                }
                if (next != null) {
                    track.bands.get(track.bands.size() - 1).connect(next.bands.get(0));
                }
            }
        }
        Map<CellPos, List<RiverSpline>> result = new HashMap<>();
        for (Map.Entry<CellPos, List<Track>> cell : tracks.entrySet()) {
            checkCancelled.run();
            for (Track track : cell.getValue()) {
                for (Band band : track.bands) {
                    addTaperAtLip(band);
                }
            }
        }
        tracks.forEach((cell, paths) -> result.put(cell, paths.stream().map(Track::finish).toList()));
        return result;
    }

    private static Track startingAt(Vec3 point, List<Track> candidates) {
        for (Track candidate : candidates) {
            if (!candidate.bands.isEmpty() && horizontalDistance(point, candidate.start) <= EPSILON) {
                return candidate;
            }
        }
        return null;
    }

    private static void addTaperAtLip(Band upper) {
        Band lower = upper.next;
        if (lower == null || upper.waterY - lower.waterY != 1 || continuesSteeply(lower)) {
            return;
        }

        List<Span> spans = new ArrayList<>();
        ArrayDeque<Span> pending = new ArrayDeque<>();
        pending.add(new Span(upper, 0));
        double length = 0;
        while (!pending.isEmpty()) {
            Span span = pending.removeFirst();
            spans.add(span);
            Band band = span.band();
            double available = MAX_APPROACH - span.toLip();
            double from = Math.max(band.start, band.end - available);
            if (band.lastGentle > from) {
                length = Math.max(length, span.toLip() + band.end - Math.max(from, band.firstGentle));
            }
            double toPrevious = span.toLip() + band.end - band.start;
            if (toPrevious >= MAX_APPROACH) {
                continue;
            }
            for (Band previous : band.previous) {
                if (previous.waterY == upper.waterY) {
                    pending.addLast(new Span(previous, toPrevious));
                }
            }
        }
        if (length < MIN_APPROACH - EPSILON) {
            return;
        }
        for (Span span : spans) {
            if (span.toLip() < length) {
                Band band = span.band();
                double from = Math.max(band.start, band.end - (length - span.toLip()));
                band.track.approaches.add(new Approach(band.waterY, from, band.end, span.toLip(), length));
            }
        }
    }

    private static boolean continuesSteeply(Band lower) {
        if (!lower.startsSteep) {
            return false;
        }
        Band band = lower;
        while (band != null && band.waterY == lower.waterY) {
            if (band.lastGentle > band.start) {
                return false;
            }
            band = band.next;
        }
        return band != null && band.waterY < lower.waterY && band.startsSteep;
    }

    private static double horizontalDistance(Vec3 a, Vec3 b) {
        return Math.hypot(b.x - a.x, b.z - a.z);
    }

    private record Span(Band band, double toLip) {}

    private record Approach(int waterY, double start, double end, double toLip, double length) {
        int loweringAt(double distance) {
            double progress = 1 - (toLip + end - distance) / length;
            return (int) Math.round(Mth.clamp(progress, 0, 1) * HALF_BLOCK_IN_SIXTEENTHS + EPSILON);
        }
    }

    private static final class Track {
        private final RiverSpline path;
        private final Vec3 start;
        private final Vec3 end;
        private final double[] distances;
        private final List<Band> bands = new ArrayList<>();
        private final List<Approach> approaches = new ArrayList<>();

        private Track(RiverSpline path) {
            this.path = path;
            start = path.pointAt(0);
            end = path.pointAt(1);
            int steps = Math.max(1, Mth.ceil(3 * horizontalDistance(start, end)));
            distances = new double[steps + 1];
            Vec3 previous = start;
            for (int i = 1; i <= steps; i++) {
                Vec3 point = path.pointAt((double) i / steps);
                double run = horizontalDistance(previous, point);
                distances[i] = distances[i - 1] + run;
                if (run > 0) {
                    addSegment(previous.y, point.y, distances[i - 1], distances[i], previous.y - point.y >= run * (1 - EPSILON));
                }
                previous = point;
            }
        }

        private void addSegment(double fromY, double toY, double from, double to, boolean steep) {
            int floor = Mth.floor(fromY);
            int endFloor = Mth.floor(toY);
            int step = Integer.compare(endFloor, floor);
            double beginning = from;
            while (floor != endFloor) {
                int boundary = step < 0 ? floor : floor + 1;
                double crossing = Mth.lerp((boundary - fromY) / (toY - fromY), from, to);
                addPiece(floor, beginning, crossing, steep);
                floor += step;
                beginning = crossing;
            }
            addPiece(floor, beginning, to, steep);
        }

        private void addPiece(int waterY, double from, double to, boolean steep) {
            if (to <= from) {
                return;
            }
            Band previous = bands.isEmpty() ? null : bands.get(bands.size() - 1);
            if (previous != null && previous.waterY == waterY) {
                previous.extend(from, to, steep);
                return;
            }
            Band band = new Band(this, waterY, from, to, steep);
            if (previous != null) {
                previous.connect(band);
            }
            bands.add(band);
        }

        private RiverSpline finish() {
            return approaches.isEmpty() ? path : new TaperedSpline(path, distances, List.copyOf(approaches));
        }
    }

    private static final class Band {
        private final Track track;
        private final int waterY;
        private final double start;
        private final boolean startsSteep;
        private final List<Band> previous = new ArrayList<>();
        private double end;
        private double firstGentle = Double.POSITIVE_INFINITY;
        private double lastGentle = Double.NEGATIVE_INFINITY;
        private Band next;

        private Band(Track track, int waterY, double from, double to, boolean steep) {
            this.track = track;
            this.waterY = waterY;
            start = from;
            startsSteep = steep;
            extend(from, to, steep);
        }

        private void extend(double from, double to, boolean steep) {
            end = to;
            if (!steep) {
                firstGentle = Math.min(firstGentle, from);
                lastGentle = to;
            }
        }

        private void connect(Band downstream) {
            next = downstream;
            downstream.previous.add(this);
        }
    }

    static RiverSpline decodeTaper(CompoundTag tag) {
        ListTag saved = tag.getList("approaches", Tag.TAG_COMPOUND);
        List<Approach> approaches = new ArrayList<>();
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag approach = saved.getCompound(i);
            approaches.add(new Approach(approach.getInt("waterY"), approach.getDouble("start"), approach.getDouble("end"),
                approach.getDouble("toLip"), approach.getDouble("length")));
        }
        double[] distances = SplineEncoding.doubles(tag, "distances");
        if (distances.length < 2) {
            throw new IllegalArgumentException("Invalid river surface taper distances");
        }
        return new TaperedSpline(SplineEncoding.path(tag), distances, List.copyOf(approaches));
    }

    private record TaperedSpline(RiverSpline path, double[] distances, List<Approach> approaches) implements SplineEncoding.Stored {
        @Override
        public CompoundTag encode() {
            CompoundTag tag = SplineEncoding.tag("taper", path);
            SplineEncoding.putDoubles(tag, "distances", distances);
            ListTag saved = new ListTag();
            for (Approach approach : approaches) {
                CompoundTag entry = new CompoundTag();
                entry.putInt("waterY", approach.waterY());
                entry.putDouble("start", approach.start());
                entry.putDouble("end", approach.end());
                entry.putDouble("toLip", approach.toLip());
                entry.putDouble("length", approach.length());
                saved.add(entry);
            }
            tag.put("approaches", saved);
            return tag;
        }

        @Override
        public Vec3 pointAt(double t) {
            return path.pointAt(t);
        }

        @Override
        public List<Vec3> previewPoints() {
            return path.previewPoints();
        }

        @Override
        public int tunnelClearanceAt(double t) {
            return path.tunnelClearanceAt(t);
        }

        @Override
        public double mouthProgressAt(double t) {
            return path.mouthProgressAt(t);
        }

        @Override
        public int surfaceLoweringAt(double t, int waterY) {
            double u = Mth.clamp(t, 0, 1) * (distances.length - 1);
            int i = Math.min((int) u, distances.length - 2);
            double distance = Mth.lerp(u - i, distances[i], distances[i + 1]);
            for (Approach approach : approaches) {
                if (approach.waterY() == waterY && distance >= approach.start() && distance <= approach.end()) {
                    return approach.loweringAt(distance);
                }
            }
            return 0;
        }
    }
}
