package org.sosly.rivertale.river;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.terrain.CaveSection;

final class SubterraneanPlanner {
    private static final int SWALLET_COVER = 32;
    private static final int RESURGENCE_COVER = 10;
    private static final int MIN_CLEARANCE = 3;
    private static final int MAX_CLEARANCE = 8;
    private static final double NOISE_SCALE = 16;
    private static final long CLEARANCE_SALT = 0xD9F1C691E5C23745L;

    private SubterraneanPlanner() {}

    static Result plan(Watershed watershed, Map<CellPos, ? extends List<? extends RiverSpline>> waterlines,
                       ToIntFunction<BlockPos> ground, Set<CellPos> lakes, long seed,
                       Predicate<CellPos> canStartIn, Runnable checkCancelled) {
        List<CellPos> cells = watershed.outletToSources();
        Collections.reverse(cells);
        Map<CellPos, List<Track>> tracks = new HashMap<>();
        List<Node> nodes = new ArrayList<>();
        for (CellPos cell : cells) {
            checkCancelled.run();
            List<? extends RiverSpline> paths = waterlines.get(cell);
            if (paths == null || paths.isEmpty()) {
                continue;
            }
            Map<Join, Node> joins = new HashMap<>();
            for (CellPos parent : watershed.upstream(cell)) {
                List<Track> upstream = tracks.getOrDefault(parent, List.of());
                if (!upstream.isEmpty()) {
                    Node end = upstream.get(upstream.size() - 1).end();
                    joins.putIfAbsent(Join.at(end.point), end);
                }
            }
            List<Track> local = new ArrayList<>();
            for (RiverSpline path : paths) {
                local.add(sample(path, cell, lakes.contains(cell), ground, joins, nodes));
            }
            tracks.put(cell, local);
        }

        List<Node> ordered = inFlowOrder(nodes);
        if (!markPortals(ordered, canStartIn, checkCancelled)) {
            Map<CellPos, List<RiverSpline>> unchanged = new HashMap<>();
            waterlines.forEach((cell, paths) -> unchanged.put(cell, List.copyOf(paths)));
            return new Result(unchanged, Map.of());
        }
        gradeTunnels(ordered, checkCancelled);
        Map<CellPos, Set<CellTag>> tags = findBreakouts(ordered, seed, checkCancelled);
        measureMouthDistances(ordered, checkCancelled);
        Map<CellPos, List<RiverSpline>> result = new HashMap<>();
        tracks.forEach((cell, paths) -> result.put(cell, paths.stream().map(track -> track.finish(seed)).toList()));
        return new Result(result, tags);
    }

    private static Track sample(RiverSpline path, CellPos cell, boolean lake, ToIntFunction<BlockPos> ground,
                                Map<Join, Node> joins, List<Node> nodes) {
        Vec3 start = path.pointAt(0);
        Vec3 end = path.pointAt(1);
        Vec3 middle = path.pointAt(0.5);
        double length = horizontalDistance(start, middle) + horizontalDistance(middle, end);
        int steps = Math.max(1, Mth.ceil(2 * length));
        Node[] samples = new Node[steps + 1];
        Node entry = joins.get(Join.at(start));
        samples[0] = entry == null || entry.next != null || Math.abs(entry.point.y - start.y) > 1e-6
            ? addNode(start, ground.applyAsInt(column(start)), nodes) : entry;
        for (int i = 1; i <= steps; i++) {
            Vec3 point = path.pointAt((double) i / steps);
            Node previous = samples[i - 1];
            Node next = i == steps ? joins.get(Join.at(point)) : null;
            if (next == null || next == samples[0] || next.next != null || Math.abs(next.point.y - point.y) > 1e-6) {
                boolean sameColumn = Mth.floor(point.x) == Mth.floor(previous.point.x) && Mth.floor(point.z) == Mth.floor(previous.point.z);
                next = addNode(point, sameColumn ? previous.ground : ground.applyAsInt(column(point)), nodes);
            }
            previous.next = next;
            previous.cell = cell;
            previous.lake = lake;
            next.parents++;
            samples[i] = next;
        }
        joins.put(Join.at(end), samples[steps]);
        return new Track(path, samples);
    }

    private static BlockPos column(Vec3 point) {
        return BlockPos.containing(point.x, 0, point.z);
    }

    private static Node addNode(Vec3 point, int ground, List<Node> nodes) {
        Node node = new Node(point, ground);
        nodes.add(node);
        return node;
    }

    private static List<Node> inFlowOrder(List<Node> nodes) {
        ArrayDeque<Node> pending = new ArrayDeque<>();
        nodes.stream().filter(node -> node.parents == 0).forEach(pending::addLast);
        List<Node> ordered = new ArrayList<>(nodes.size());
        while (!pending.isEmpty()) {
            Node node = pending.removeFirst();
            ordered.add(node);
            if (node.next != null && ++node.next.visitedParents == node.next.parents) {
                pending.addLast(node.next);
            }
        }
        return ordered;
    }

    private static boolean markPortals(List<Node> nodes, Predicate<CellPos> canStartIn, Runnable checkCancelled) {
        boolean tunnels = false;
        for (Node node : nodes) {
            if (node.cell == null) {
                continue;
            }
            node.checkCell(checkCancelled);
            int limit = node.incomingTunnel ? RESURGENCE_COVER : SWALLET_COVER;
            node.tunnel = !node.lake && node.ground - Mth.floor(node.point.y) >= limit
                && (node.incomingTunnel || (canStartIn.test(node.cell) && canStartIn.test(new CellPos(column(node.point)))));
            if (node.tunnel) {
                node.next.incomingTunnel = true;
                tunnels = true;
            }
        }
        return tunnels;
    }

    private static void gradeTunnels(List<Node> nodes, Runnable checkCancelled) {
        for (Node start : nodes) {
            if (!start.tunnel || (start.incomingTunnel && start.parents == 1)) {
                continue;
            }
            checkCancelled.run();
            Node end = start.next;
            double length = horizontalDistance(start.point, end.point);
            while (end.tunnel && end.parents == 1) {
                end.checkCell(checkCancelled);
                length += horizontalDistance(end.point, end.next.point);
                end = end.next;
            }
            if (length == 0) {
                continue;
            }
            double distance = 0;
            for (Node node = start; node != end; node = node.next) {
                node.grade = Mth.lerp(distance / length, start.point.y, end.point.y);
                distance += horizontalDistance(node.point, node.next.point);
            }
        }
    }

    private static Map<CellPos, Set<CellTag>> findBreakouts(List<Node> nodes, long seed, Runnable checkCancelled) {
        Map<CellPos, Set<CellTag>> tags = new HashMap<>();
        for (Node node : nodes) {
            if (node.cell != null) {
                node.checkCell(checkCancelled);
                node.next.previousCell = node.cell;
            }
            if (node.tunnel && (!node.incomingTunnel || node.incomingRoof)) {
                int roofY = Mth.floor(node.grade) + clearance(node.point, seed);
                node.roof = roofY < node.ground;
                if (!node.roof && node.grade >= node.ground) {
                    node.grade = Math.min(node.grade, node.point.y);
                }
            }
            if (node.roof) {
                node.next.incomingRoof = true;
                tag(tags, node.cell, node.incomingRoof ? CellTag.SUBTERRANEAN : CellTag.SWALLET);
                continue;
            }
            if (node.tunnel && !node.incomingRoof) {
                node.grade = Math.min(node.grade, node.point.y);
            }
            if (node.incomingRoof && (node.next != null || node.ground - Mth.floor(node.grade) < RESURGENCE_COVER)) {
                node.toExit = 0;
                tag(tags, node.cell == null ? node.previousCell : node.cell, CellTag.RESURGENCE);
            }
        }
        tags.replaceAll((cell, roles) -> Set.copyOf(roles));
        return Map.copyOf(tags);
    }

    private static void measureMouthDistances(List<Node> nodes, Runnable checkCancelled) {
        for (Node node : nodes) {
            if (!node.roof) {
                continue;
            }
            node.checkCell(checkCancelled);
            if (!node.incomingRoof) {
                node.fromEntry = 0;
            }
            double length = horizontalDistance(node.point, node.next.point);
            node.next.fromEntry = Math.min(node.next.fromEntry, node.fromEntry + length);
        }
        for (int i = nodes.size() - 1; i >= 0; i--) {
            Node node = nodes.get(i);
            if (node.roof) {
                node.checkCell(checkCancelled);
                node.toExit = node.next.toExit + horizontalDistance(node.point, node.next.point);
            }
        }
    }

    private static void tag(Map<CellPos, Set<CellTag>> tags, CellPos cell, CellTag tag) {
        tags.computeIfAbsent(cell, ignored -> EnumSet.noneOf(CellTag.class)).add(tag);
    }

    private static int clearance(Vec3 point, long seed) {
        double x = point.x / NOISE_SCALE;
        double z = point.z / NOISE_SCALE;
        int ix = Mth.floor(x);
        int iz = Mth.floor(z);
        double u = smooth(x - ix);
        double v = smooth(z - iz);
        long salted = seed ^ CLEARANCE_SALT;
        double near = Mth.lerp(u, noise(salted, ix, iz), noise(salted, ix + 1, iz));
        double far = Mth.lerp(u, noise(salted, ix, iz + 1), noise(salted, ix + 1, iz + 1));
        return (int) Math.round(Mth.lerp(Mth.lerp(v, near, far), MIN_CLEARANCE, MAX_CLEARANCE));
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double noise(long seed, int x, int z) {
        long mixed = seed ^ (0x9E3779B97F4A7C15L * x) ^ (0xC2B2AE3D27D4EB4FL * z);
        mixed = (mixed ^ (mixed >>> 30)) * 0xBF58476D1CE4E5B9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94D049BB133111EBL;
        return ((mixed ^ (mixed >>> 31)) >>> 11) * 0x1.0p-53;
    }

    private static double horizontalDistance(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    record Result(Map<CellPos, List<RiverSpline>> waterlines, Map<CellPos, Set<CellTag>> tags) {}

    private record Join(long x, long z) {
        static Join at(Vec3 point) {
            return new Join(Math.round(point.x * 1_000_000), Math.round(point.z * 1_000_000));
        }
    }

    private static final class Node {
        private final Vec3 point;
        private final int ground;
        private Node next;
        private CellPos cell;
        private CellPos previousCell;
        private boolean lake;
        private int parents;
        private int visitedParents;
        private boolean incomingTunnel;
        private boolean tunnel;
        private boolean incomingRoof;
        private boolean roof;
        private double fromEntry = Double.POSITIVE_INFINITY;
        private double toExit = Double.POSITIVE_INFINITY;
        private double grade;

        Node(Vec3 point, int ground) {
            this.point = point;
            this.ground = ground;
            grade = point.y;
        }

        void checkCell(Runnable checkCancelled) {
            if (!cell.equals(next.cell)) {
                checkCancelled.run();
            }
        }
    }

    private record Track(RiverSpline path, Node[] samples) {
        Node end() {
            return samples[samples.length - 1];
        }

        RiverSpline finish(long seed) {
            int steps = samples.length - 1;
            double[] grades = new double[samples.length];
            boolean[] roof = new boolean[steps];
            boolean[] graded = new boolean[steps];
            double[] mouthProgress = new double[samples.length];
            boolean changed = false;
            for (int i = 0; i < steps; i++) {
                Node sample = samples[i];
                grades[i] = sample.grade;
                roof[i] = sample.roof;
                mouthProgress[i] = CaveSection.progress(sample.fromEntry, sample.toExit);
                graded[i] = sample.tunnel;
                changed |= sample.tunnel;
            }
            grades[steps] = end().grade;
            mouthProgress[steps] = CaveSection.progress(end().fromEntry, end().toExit);
            return changed ? new TunnelSpline(path, grades, roof, graded, mouthProgress, seed) : path;
        }
    }

    static RiverSpline decodeTunnel(CompoundTag tag) {
        double[] grades = SplineEncoding.doubles(tag, "grades");
        double[] mouth = SplineEncoding.doubles(tag, "mouthProgress");
        if (grades.length < 2 || mouth.length != grades.length) {
            throw new IllegalArgumentException("Invalid subterranean river grades");
        }
        int spans = grades.length - 1;
        return new TunnelSpline(SplineEncoding.path(tag), grades, SplineEncoding.flags(tag, "roof", spans),
            SplineEncoding.flags(tag, "graded", spans), mouth, tag.getLong("seed"));
    }

    private record TunnelSpline(RiverSpline path, double[] grades, boolean[] roof, boolean[] graded,
                                double[] mouthProgress, long seed) implements SplineEncoding.Stored {
        @Override
        public CompoundTag encode() {
            CompoundTag tag = SplineEncoding.tag("tunnel", path);
            SplineEncoding.putDoubles(tag, "grades", grades);
            SplineEncoding.putFlags(tag, "roof", roof);
            SplineEncoding.putFlags(tag, "graded", graded);
            SplineEncoding.putDoubles(tag, "mouthProgress", mouthProgress);
            tag.putLong("seed", seed);
            return tag;
        }

        @Override
        public double mouthProgressAt(double t) {
            double u = Mth.clamp(t, 0, 1) * roof.length;
            int i = Math.min((int) u, roof.length - 1);
            return roof[i] ? Mth.lerp(u - i, mouthProgress[i], mouthProgress[i + 1]) : 1;
        }

        @Override
        public Vec3 pointAt(double t) {
            Vec3 point = path.pointAt(t);
            double u = Mth.clamp(t, 0, 1) * roof.length;
            int i = Math.min((int) u, roof.length - 1);
            return graded[i] ? new Vec3(point.x, Mth.lerp(u - i, grades[i], grades[i + 1]), point.z) : point;
        }

        @Override
        public int tunnelClearanceAt(double t) {
            int i = Math.min((int) (Mth.clamp(t, 0, 1) * roof.length), roof.length - 1);
            return roof[i] ? clearance(path.pointAt(t), seed) : 0;
        }
    }
}
