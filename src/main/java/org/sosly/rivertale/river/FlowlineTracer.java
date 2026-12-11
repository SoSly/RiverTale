package org.sosly.rivertale.river;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.metric.Distribution;
import org.sosly.rivertale.metric.Ratio;
import org.sosly.rivertale.metric.Store;
import org.sosly.rivertale.metric.Timer;
import org.sosly.rivertale.region.Region;
import org.sosly.rivertale.region.RegionType;
import org.sosly.rivertale.river.PreparedRiverData.Routing;
import org.sosly.rivertale.river.PreparedRiverData.Step;

public class FlowlineTracer {
    private final TraceTerrain data;
    private final Runnable checkCancelled;
    private final boolean reuseOutlets;
    private final int awayStepAllowance;
    private final int maxBacktrack = CommonConfig.get().maxBacktrackCells();
    private final int maxBacktrackRise = CommonConfig.get().maxBacktrackRise();
    private final SpillSearch spillSearch;
    private final Map<Arrival, Step> outlets = new ConcurrentHashMap<>();

    public FlowlineTracer(PreparedRiverData data) {
        this(data, () -> { });
    }

    FlowlineTracer(TraceTerrain data, Runnable checkCancelled) {
        this.data = data;
        this.checkCancelled = checkCancelled;
        this.reuseOutlets = data instanceof PreparedRiverData;
        this.spillSearch = new SpillSearch(data, checkCancelled);
        this.awayStepAllowance = data.awayStepAllowance();
    }

    PreparedRiverData data() {
        return (PreparedRiverData) data;
    }

    Region region(RegionPos pos) {
        return data().region(pos);
    }

    List<RegionPos> preparedSourceRegions() {
        return data().sources().entrySet().stream().filter(entry -> !entry.getValue().isEmpty())
            .map(Map.Entry::getKey).toList();
    }

    List<CellPos> sources(RegionPos pos) {
        return data().sources(pos);
    }

    List<CellPos> predecessors(CellPos pos) {
        return data().predecessors(pos);
    }

    int awayStepAllowance() {
        return awayStepAllowance;
    }

    boolean movesAway(CellPos from, CellPos to) {
        return steps(from).stream().anyMatch(step -> step.pos().equals(to) && !step.approaching());
    }

    boolean hasDestinations(RegionPos pos) {
        return !routing(pos).termini().isEmpty();
    }

    private Routing routing(RegionPos pos) {
        return data.routing(pos);
    }

    private List<Step> steps(CellPos pos) {
        return data.traceSteps(pos, true);
    }

    private boolean isDivide(CellPos pos) {
        return data.cell(pos).feature() == Feature.DIVIDE;
    }

    private boolean isTerminus(CellPos pos) {
        return routing(pos.getRegion()).terminusCells().contains(pos);
    }

    private boolean isCoastal(CellPos pos) {
        return data.type(pos.getRegion()) == RegionType.COASTAL;
    }

    public Flowline trace(CellPos source) {
        Timer.Record timer = Store.getTimer(FlowlineTracer.class, "trace").start();
        try {
            Flowline path = traceSource(source);
            Ratio successes = Store.getRatio(FlowlineTracer.class, "success");
            if (path.isValid()) {
                successes.success();
                recordPathMetrics(path);
            } else {
                successes.failure();
            }
            return path;
        } finally {
            timer.stop();
        }
    }

    private void recordPathMetrics(Flowline path) {
        if (!CommonConfig.get().enableMetrics()) {
            return;
        }
        Store.getDistribution(FlowlineTracer.class, "lengthBlocks").record(path.lengthBlocks(CommonConfig.get().cellBlocks()));
        int[] heights = path.cells().stream().mapToInt(pos -> data.cell(pos).height()).toArray();
        int outlet = data.seaLevel();
        Store.getDistribution(FlowlineTracer.class, "netFallBlocks").record((long) heights[0] - outlet);
        if (heights.length < 2) {
            return;
        }
        Distribution sampled = Store.getDistribution(FlowlineTracer.class, "cellFallBlocks");
        FlowlineProfile.sampledFalls(heights, outlet).forEach(sampled::record);
        recordCarvedFalls("carveFlat", FlowlineProfile.carvedFalls(heights, outlet, 0));
        recordCarvedFalls("carveDescending", FlowlineProfile.carvedFalls(heights, outlet, 1));
    }

    private void recordCarvedFalls(String name, Optional<List<Long>> falls) {
        Ratio feasible = Store.getRatio(FlowlineTracer.class, name + "Feasible");
        if (falls.isEmpty()) {
            feasible.failure();
            return;
        }
        feasible.success();
        Distribution distribution = Store.getDistribution(FlowlineTracer.class, name + "FallBlocks");
        falls.get().forEach(distribution::record);
    }

    private Flowline traceSource(CellPos source) {
        Routing local = routing(source.getRegion());
        if (!local.allows(source) || local.termini().isEmpty()) {
            return new Flowline(List.of(source), null, false);
        }
        if (isTerminus(source)) {
            return new Flowline(List.of(source), source, true);
        }
        ArrayDeque<LakeRoutes> searches = new ArrayDeque<>();
        searches.push(new LakeRoutes(new Segment(new Notes(source), new Passage(List.of(), List.of(), Set.of()), null)));
        while (true) {
            LakeRoutes search = searches.element();
            Flowline result = search.find(source);
            if (search.retry != null) {
                searches.push(search.retry);
                continue;
            }
            searches.pop();
            if (searches.isEmpty() || drains(result)) {
                return result;
            }
        }
    }

    private static boolean drains(Flowline route) {
        return route.isValid() && route.lakes().stream().noneMatch(lake -> lake.feature() == Feature.ENDORHEIC);
    }

    private void recordChosen(List<Step> chosen, List<Integer> awayAtCell) {
        if (!CommonConfig.get().enableMetrics()) {
            return;
        }
        long total = 0;
        Distribution rises = Store.getDistribution(FlowlineTracer.class, "uphillNudgeBlocks");
        for (Step step : chosen) {
            if (step.nudgingRise() > 0) {
                total += step.nudgingRise();
                rises.record(step.nudgingRise());
            }
        }
        Store.getDistribution(FlowlineTracer.class, "nudgingRiseBlocks").record(total);
        int awayTotal = 0;
        int longestRun = 0;
        for (int away : awayAtCell) {
            if (away > 0) {
                awayTotal++;
                longestRun = Math.max(longestRun, away);
            }
        }
        Store.getDistribution(FlowlineTracer.class, "awaySteps").record(awayTotal);
        Store.getDistribution(FlowlineTracer.class, "maxConsecutiveAwaySteps").record(longestRun);
    }

    private Arrival advance(Arrival from, Step step) {
        int away = step.approaching() ? 0 : from.awaySteps + 1;
        int change = data.cell(step.pos()).height() - data.cell(from.cell).height();
        boolean wall = change < 0 ? data.cell(step.pos()).flowDirections().isEmpty()
            : from.wall && step.approaching() && change <= CommonConfig.get().nudgingLimit();
        return new Arrival(step.pos(), away, wall);
    }

    private record Arrival(CellPos cell, int awaySteps, boolean wall) {
    }

    private enum Search { NATURAL, CUT }

    private final class Notes {
        private final CellPos source;
        private final Set<Arrival> expanded = new HashSet<>();
        private final PriorityQueue<Node> pending = new PriorityQueue<>(FlowlineTracer::byPreference);
        private int order;
        private int[] committed = EMPTY_CHOICES;
        private int committedDepth;
        private int furthest;
        private Node tip;
        private long returnCeiling;
        private Node lake;
        private Node cutStart;
        private Node suspended;
        private Node retry;
        private final Set<CellPos> blocked;
        private final Search search;

        private Notes(CellPos source) {
            this(source, Set.of());
        }

        private Notes(CellPos source, Set<CellPos> blocked) {
            this(source, blocked, Search.NATURAL);
        }

        private Notes(CellPos source, Set<CellPos> blocked, Search search) {
            this(source, blocked, search, new Node(new Arrival(source, 0, false), EMPTY_CHOICES, 0, null, null));
        }

        private Notes(CellPos source, Set<CellPos> blocked, Search search, Node start) {
            this.source = source;
            this.blocked = blocked;
            this.search = search;
            pending.add(start);
            order = start.order + 1;
        }

        private Flowline advanceToLakeOrOutlet() {
            lake = null;
            retry = null;
            while (suspended != null || !pending.isEmpty()) {
                checkCancelled.run();
                boolean resuming = suspended != null;
                Node current = resuming ? suspended : pending.remove();
                suspended = null;
                if (!withinWindow(current.choices) || !canSwitchTo(current)) {
                    continue;
                }
                if (current.lake != null) {
                    lake = current;
                    return null;
                }
                if (expanded.contains(current.arrival)) {
                    continue;
                }
                if (!resuming) {
                    retry = retryBefore(current);
                    if (retry != null) {
                        suspended = current;
                        return null;
                    }
                }
                expanded.add(current.arrival);
                current.markTried();
                tip = current;
                returnCeiling = (long) data.cell(current.arrival.cell).height() + maxBacktrackRise;
                advanceWindow(current.choices, current.choices.length);
                if (reachedOutlet(current.arrival.cell)) {
                    List<CellPos> cells = path(current, List.of());
                    publish(cells);
                    return finish(cells);
                }
                if (search == Search.NATURAL && !data.seaCuts(current.arrival.cell).isEmpty()) {
                    cutStart = current;
                }
                Set<CellPos> ancestors = exclusions(current);
                List<CellPos> joined = reuseOutlets && search == Search.NATURAL && blocked.isEmpty()
                    ? follow(current.arrival, new HashSet<>(ancestors)) : null;
                if (joined != null && joined.size() > 1) {
                    List<CellPos> cells = path(current, joined.subList(1, joined.size()));
                    publish(cells);
                    return finish(cells);
                }
                enqueueSteps(current, ancestors);
            }
            return null;
        }

        private void enqueueSteps(Node current, Set<CellPos> ancestors) {
            List<Step> candidates = searchSteps(current.arrival.cell, current.arrival.wall);
            if (search == Search.NATURAL && current.parent != null) {
                LakePlan lake = data.lake(current.parent.arrival.cell, current.step);
                if (lake != null) {
                    pending.add(new Node(current.arrival, extend(current.choices, candidates.size()), order++, current.parent, null, lake));
                }
            }
            for (int index = 0; index < candidates.size(); index++) {
                Step step = candidates.get(index);
                Arrival next = advance(current.arrival, step);
                if (canStep(current, step, next, ancestors) && !expanded.contains(next)) {
                    pending.add(new Node(next, extend(current.choices, index), order++, current, step));
                }
            }
        }

        private Node retryBefore(Node climb) {
            if (search != Search.NATURAL || climb.step == null || climb.step.nudgingRise() <= 0 || climb.parent.parent == null) {
                return null;
            }
            Node fork = climb.parent.parent;
            Set<CellPos> ancestors = exclusions(fork);
            int height = data.cell(fork.arrival.cell).height();
            List<Step> candidates = searchSteps(fork.arrival.cell, fork.arrival.wall);
            for (int index = 0; index < candidates.size(); index++) {
                Step step = candidates.get(index);
                if (fork.tried(index) || data.cell(step.pos()).height() >= height) {
                    continue;
                }
                Arrival next = advance(fork.arrival, step);
                if (canStep(fork, step, next, ancestors)) {
                    return new Node(next, extend(fork.choices, index), 0, fork, step);
                }
            }
            return null;
        }

        private boolean canStep(Node from, Step step, Arrival next, Set<CellPos> ancestors) {
            if ((step.wall() && !from.arrival.wall) || next.awaySteps > awayStepAllowance || isDivide(step.pos())
                || ancestors.contains(step.pos())) {
                return false;
            }
            return search != Search.NATURAL || blocked.isEmpty() || from.parent != null
                || data.cell(step.pos()).height() < data.cell(source).height();
        }

        private boolean reachedOutlet(CellPos pos) {
            if (search == Search.CUT) {
                return routing(pos.getRegion()).oceanOutlets().contains(pos);
            }
            return isTerminus(pos);
        }

        private List<Step> searchSteps(CellPos pos, boolean walls) {
            if (search == Search.CUT) {
                return data.seaCuts(pos);
            }
            return data.traceSteps(pos, walls);
        }

        private boolean canSwitchTo(Node next) {
            if (tip == null || (next.parent != null && tip.arrival.equals(next.parent.arrival))
                || (next.lake != null && tip.arrival.equals(next.arrival))) {
                return true;
            }
            int fork = Arrays.mismatch(tip.choices, next.choices);
            return fork < 0 || canReturnToDepth(fork);
        }

        private boolean canReturnToDepth(int fork) {
            Node cursor = tip;
            for (int i = tip.choices.length; i >= fork; i--) {
                if (data.cell(cursor.arrival.cell).height() > returnCeiling) {
                    return false;
                }
                cursor = cursor.parent;
            }
            return true;
        }

        private boolean withinWindow(int[] choices) {
            return choices.length >= committedDepth && Arrays.equals(choices, 0, committedDepth, committed, 0, committedDepth);
        }

        private void advanceWindow(int[] choices, int depth) {
            furthest = Math.max(furthest, depth);
            int floor = depth - maxBacktrack;
            if (floor > committedDepth) {
                committed = choices;
                committedDepth = floor;
            }
        }

        private Flowline finish(List<CellPos> cells) {
            if (CommonConfig.get().enableMetrics()) {
                List<Step> chosen = stepsBetween(cells);
                List<Integer> away = new ArrayList<>();
                away.add(0);
                for (Step step : chosen) {
                    int previous = away.get(away.size() - 1);
                    away.add(step.approaching() ? 0 : previous + 1);
                }
                recordChosen(chosen, away);
            }
            return new Flowline(cells, cells.get(cells.size() - 1), true);
        }

        private void publish(List<CellPos> cells) {
            if (!reuseOutlets || search == Search.CUT || !blocked.isEmpty()) {
                return;
            }
            List<Step> chosen = stepsBetween(cells);
            Arrival arrival = new Arrival(cells.get(0), 0, false);
            for (Step step : chosen) {
                outlets.putIfAbsent(arrival, step);
                arrival = advance(arrival, step);
            }
        }

        private List<Step> stepsBetween(List<CellPos> cells) {
            List<Step> chosen = new ArrayList<>();
            for (int i = 0; i < cells.size() - 1; i++) {
                CellPos from = cells.get(i);
                CellPos to = cells.get(i + 1);
                Step match = searchSteps(from, false).stream().filter(step -> step.pos().equals(to)).findFirst()
                    .orElseGet(() -> searchSteps(from, true).stream().filter(step -> step.pos().equals(to)).findFirst()
                        .orElseThrow(() -> new IllegalStateException("Stored river step is no longer legal at " + from)));
                chosen.add(match);
            }
            return chosen;
        }

        private List<CellPos> path(Node end, List<CellPos> tail) {
            List<CellPos> cells = new ArrayList<>();
            for (Node cursor = end; cursor != null; cursor = cursor.parent) {
                cells.add(cursor.arrival.cell);
            }
            Collections.reverse(cells);
            cells.addAll(tail);
            return cells;
        }

        private Set<CellPos> exclusions(Node from) {
            Set<CellPos> cells = new HashSet<>(blocked);
            for (Node cursor = from.parent; cursor != null; cursor = cursor.parent) {
                cells.add(cursor.arrival.cell);
            }
            return cells;
        }

        private List<CellPos> follow(Arrival start, Set<CellPos> used) {
            if (!outlets.containsKey(start) && !isTerminus(start.cell)) {
                return null;
            }
            List<CellPos> tail = new ArrayList<>();
            Arrival cursor = start;
            while (cursor != null) {
                if (!used.add(cursor.cell)) {
                    return null;
                }
                tail.add(cursor.cell);
                if (isTerminus(cursor.cell)) {
                    return tail;
                }
                Step step = outlets.get(cursor);
                if (step == null) {
                    return null;
                }
                Arrival next = advance(cursor, step);
                if ((step.wall() && !cursor.wall) || next.awaySteps > awayStepAllowance || isDivide(step.pos())) {
                    return null;
                }
                cursor = next;
            }
            return null;
        }
    }

    private record Passage(List<CellPos> channel, List<Flowline.Lake> lakes, Set<CellPos> blocked) {
        List<CellPos> through(List<CellPos> tail) {
            List<CellPos> cells = new ArrayList<>(channel);
            cells.addAll(tail);
            return cells;
        }

        List<Flowline.Lake> flooded(Feature feature, Map<CellPos, Integer> depths) {
            List<Flowline.Lake> result = new ArrayList<>(lakes);
            result.add(new Flowline.Lake(feature, depths));
            return result;
        }
    }

    private record OutletTask(LakeFill.Spill spill, Passage passage, Flowline basin) {}

    private record CutStart(Passage passage, List<CellPos> cells) {}

    private record Segment(Notes notes, Passage passage, OutletTask inlet, ArrayDeque<OutletTask> outlets) {
        Segment(Notes notes, Passage passage, OutletTask inlet) {
            this(notes, passage, inlet, new ArrayDeque<>());
        }
    }

    private final class LakeRoutes {
        private final Set<SpillSearch.Outlet> examined = new HashSet<>();
        private final ArrayDeque<Segment> stack = new ArrayDeque<>();
        private final List<CutStart> lakeCuts = new ArrayList<>();
        private Flowline fallback;
        private CutStart cut;
        private LakeRoutes retry;

        LakeRoutes(Segment start) {
            stack.push(start);
        }

        Flowline find(CellPos source) {
            retry = null;
            while (!stack.isEmpty()) {
                checkCancelled.run();
                Segment segment = stack.element();
                if (!segment.outlets.isEmpty()) {
                    OutletTask task = segment.outlets.remove();
                    stack.push(new Segment(new Notes(task.spill.lip(), task.passage.blocked()), task.passage, task));
                    continue;
                }
                Flowline route = segment.notes.advanceToLakeOrOutlet();
                if (route != null) {
                    return new Flowline(segment.passage.through(route.cells()), route.terminus(), true, segment.passage.lakes());
                }
                if (segment.notes.retry != null) {
                    Notes alternate = new Notes(segment.notes.source, segment.notes.blocked, Search.NATURAL, segment.notes.retry);
                    retry = new LakeRoutes(new Segment(alternate, segment.passage, null));
                    return null;
                }
                if (segment.notes.cutStart != null) {
                    List<CellPos> cells = segment.notes.path(segment.notes.cutStart, List.of());
                    cut = new CutStart(segment.passage, cells);
                }
                if (segment.notes.lake != null) {
                    prepareOutlets(segment);
                    continue;
                }
                stack.pop();
                if (!stack.isEmpty() && !mayRetryAfter(segment)) {
                    if (segment.inlet.basin != null) {
                        return segment.inlet.basin;
                    }
                    break;
                }
            }
            for (CutStart outlet : lakeCuts) {
                Flowline forced = cutLakeOutlet(outlet);
                if (forced != null) {
                    return forced;
                }
            }
            if (fallback != null && isCoastal(fallback.terminus())) {
                return fallback;
            }
            Flowline forced = cut == null ? null : cutToSea(cut);
            if (forced != null) {
                return forced;
            }
            return fallback == null ? new Flowline(List.of(source), null, false) : fallback;
        }

        private Flowline cutToSea(CutStart start) {
            Passage passage = start.passage();
            List<CellPos> incoming = start.cells();
            List<CellPos> approach = incoming.subList(0, incoming.size() - 1);
            Set<CellPos> blocked = new HashSet<>(passage.blocked());
            blocked.addAll(approach);
            Notes notes = new Notes(incoming.get(incoming.size() - 1), blocked, Search.CUT);
            Flowline outlet = notes.advanceToLakeOrOutlet();
            if (outlet == null) {
                return null;
            }
            List<CellPos> channel = passage.through(approach);
            channel.addAll(outlet.cells());
            return new Flowline(channel, outlet.terminus(), true, passage.lakes());
        }

        private Flowline cutLakeOutlet(CutStart start) {
            Passage passage = start.passage();
            List<CellPos> approach = start.cells();
            CellPos rim = approach.get(approach.size() - 1);
            Set<CellPos> visited = new HashSet<>(passage.blocked());
            visited.addAll(approach);
            ArrayDeque<CellPos> pending = new ArrayDeque<>();
            Map<CellPos, CellPos> parents = new HashMap<>();
            pending.add(rim);
            while (!pending.isEmpty()) {
                checkCancelled.run();
                CellPos pos = pending.remove();
                if (routing(pos.getRegion()).oceanOutlets().contains(pos)) {
                    List<CellPos> outlet = new ArrayList<>();
                    for (CellPos cursor = pos; !cursor.equals(rim); cursor = parents.get(cursor)) {
                        outlet.add(cursor);
                    }
                    Collections.reverse(outlet);
                    List<CellPos> channel = passage.through(approach);
                    channel.addAll(outlet);
                    return new Flowline(channel, pos, true, passage.lakes());
                }
                for (Step step : data.seaCuts(pos)) {
                    CellPos next = step.pos();
                    if (!isDivide(next) && visited.add(next)) {
                        parents.put(next, pos);
                        pending.add(next);
                    }
                }
            }
            return null;
        }

        private boolean mayRetryAfter(Segment segment) {
            Notes tail = segment.notes;
            List<CellPos> crossing = segment.inlet.spill.route();
            int distance = tail.furthest + crossing.size() - 1;
            if (distance > maxBacktrack || !tail.canReturnToDepth(0)
                || crossing.stream().anyMatch(pos -> data.cell(pos).height() > tail.returnCeiling)) {
                return false;
            }
            Notes parent = stack.element().notes;
            Node candidate = parent.lake;
            int entryDepth = candidate.choices.length - 1;
            parent.advanceWindow(candidate.choices, entryDepth + distance);
            parent.tip = new Node(candidate.arrival, Arrays.copyOf(candidate.choices, entryDepth), 0, candidate.parent, null);
            parent.returnCeiling = tail.returnCeiling;
            return true;
        }

        private void prepareOutlets(Segment segment) {
            Notes notes = segment.notes;
            Node candidate = notes.lake;
            Passage prefix = segment.passage;
            LakePlan plan = candidate.lake;
            if (!Collections.disjoint(prefix.blocked(), plan.closed().keySet()) || plan.closed().isEmpty()) {
                return;
            }
            List<CellPos> incoming = notes.path(candidate, List.of());
            CellPos shore = incoming.stream().filter(plan.closed()::containsKey).findFirst().orElseThrow();
            List<CellPos> approach = incoming.subList(0, incoming.indexOf(shore) + 1);
            Flowline basin = new Flowline(prefix.through(approach), shore, true, prefix.flooded(Feature.ENDORHEIC, plan.closed()));
            if (fallback == null || basin.lakes().size() > fallback.lakes().size()) {
                fallback = basin;
            }
            if (isCoastal(shore)) {
                prepareLakeCuts(prefix, approach, plan);
                basin = null;
            }
            ArrayDeque<OutletTask> inland = new ArrayDeque<>();
            for (LakeFill.Spill spill : plan.spills()) {
                enqueue(prefix, incoming, spill, basin, segment.outlets, inland);
            }
            segment.outlets.addAll(inland);
        }

        private void prepareLakeCuts(Passage prefix, List<CellPos> approach, LakePlan plan) {
            Set<CellPos> wet = plan.closed().keySet();
            Set<CellPos> blocked = new HashSet<>(prefix.blocked());
            blocked.addAll(wet);
            List<Flowline.Lake> lakes = new ArrayList<>(prefix.lakes());
            lakes.add(new Flowline.Lake(Feature.KETTLE, plan.closed(), true));
            Passage passage = new Passage(prefix.channel(), lakes, blocked);
            ArrayDeque<List<CellPos>> pending = new ArrayDeque<>();
            Set<CellPos> visited = new HashSet<>(approach);
            pending.add(approach);
            while (!pending.isEmpty()) {
                checkCancelled.run();
                List<CellPos> path = pending.remove();
                CellPos rim = path.get(path.size() - 1);
                if (data.seaCuts(rim).stream().anyMatch(step -> !wet.contains(step.pos()))) {
                    lakeCuts.add(new CutStart(passage, path));
                }
                for (FlowDirection direction : FlowDirection.D8) {
                    CellPos next = rim.relative(direction);
                    if (wet.contains(next) && visited.add(next)) {
                        List<CellPos> branch = new ArrayList<>(path);
                        branch.add(next);
                        pending.add(branch);
                    }
                }
            }
        }

        private void enqueue(Passage prefix, List<CellPos> incoming, LakeFill.Spill spill, Flowline basin,
                             ArrayDeque<OutletTask> pending, ArrayDeque<OutletTask> inland) {
            if (prefix.blocked().contains(spill.lip()) || !Collections.disjoint(prefix.blocked(), spill.overFill().keySet())) {
                return;
            }
            Set<CellPos> exclude = new HashSet<>(prefix.blocked());
            exclude.addAll(incoming);
            exclude.addAll(spill.overFill().keySet());
            exclude.remove(spill.lip());
            SpillSearch.Outlet outlet = spillSearch.outlet(spill.lip(), exclude);
            if (!examined.add(outlet)) {
                return;
            }
            List<CellPos> channel = new ArrayList<>(incoming);
            for (CellPos pos : spill.route().subList(1, spill.route().size())) {
                int repeated = channel.indexOf(pos);
                if (repeated >= 0) {
                    channel.subList(repeated + 1, channel.size()).clear();
                } else {
                    channel.add(pos);
                }
            }
            channel.remove(channel.size() - 1);
            Passage passage = new Passage(prefix.through(channel), prefix.flooded(Feature.KETTLE, spill.overFill()), exclude);
            OutletTask task = new OutletTask(spill, passage, basin);
            if (outlet.possibleShore()) {
                pending.add(task);
            } else {
                inland.add(task);
            }
        }
    }

    private static final int[] EMPTY_CHOICES = new int[0];

    private static int[] extend(int[] prefix, int index) {
        int[] choices = new int[prefix.length + 1];
        System.arraycopy(prefix, 0, choices, 0, prefix.length);
        choices[prefix.length] = index;
        return choices;
    }

    private static int byPreference(Node left, Node right) {
        int length = Math.min(left.choices.length, right.choices.length);
        for (int i = 0; i < length; i++) {
            if (left.choices[i] != right.choices[i]) {
                return Integer.compare(left.choices[i], right.choices[i]);
            }
        }
        int byLength = Integer.compare(left.choices.length, right.choices.length);
        if (byLength != 0) {
            return byLength;
        }
        return Integer.compare(left.order, right.order);
    }

    private static final class Node {
        private final Arrival arrival;
        private final int[] choices;
        private final int order;
        private final Node parent;
        private final Step step;
        private final LakePlan lake;
        private int tried;

        Node(Arrival arrival, int[] choices, int order, Node parent, Step step) {
            this(arrival, choices, order, parent, step, null);
        }

        Node(Arrival arrival, int[] choices, int order, Node parent, Step step, LakePlan lake) {
            this.arrival = arrival;
            this.choices = choices;
            this.order = order;
            this.parent = parent;
            this.step = step;
            this.lake = lake;
        }

        boolean tried(int index) {
            return (tried & (1 << index)) != 0;
        }

        void markTried() {
            if (parent != null) {
                parent.tried |= 1 << choices[choices.length - 1];
            }
        }
    }
}
