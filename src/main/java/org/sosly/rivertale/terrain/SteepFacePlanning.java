package org.sosly.rivertale.terrain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellType;
import org.sosly.rivertale.cell.feature.Confluence;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.cell.feature.LakeInlet;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.SplineEncoding;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.ChannelSection.Profile;

public final class SteepFacePlanning {
    private SteepFacePlanning() {}

    public static RiverSpline decodeFitted(CompoundTag tag) {
        Vec3[] shifts = SplineEncoding.vectors(tag, "shifts");
        if (shifts.length < 2) {
            throw new IllegalArgumentException("Invalid river face shifts");
        }
        return new FaceInset.Fitted(SplineEncoding.path(tag), shifts, tag.getBoolean("endsAtFall"));
    }

    public static Map<CellPos, List<RiverSpline>> fit(Map<CellPos, List<RiverSpline>> courses, Watershed watershed,
                                                      Function<CellPos, Cell> cells, Runnable checkCancelled) {
        Map<CellPos, List<RiverSpline>> result = new HashMap<>();
        courses.forEach((pos, paths) -> {
            checkCancelled.run();
            result.put(pos, tracks(cells.apply(pos), watershed, paths));
        });
        connect(result, checkCancelled);
        return result;
    }

    static void connect(Map<CellPos, List<RiverSpline>> courses, Runnable checkCancelled) {
        Map<Join, List<RiverSpline>> entries = new HashMap<>();
        Map<Join, List<RiverSpline>> exits = new HashMap<>();
        for (List<RiverSpline> paths : courses.values()) {
            for (RiverSpline path : paths) {
                entries.computeIfAbsent(Join.at(path.pointAt(0)), key -> new ArrayList<>()).add(path);
                exits.computeIfAbsent(Join.at(path.pointAt(1)), key -> new ArrayList<>()).add(path);
            }
        }
        Map<FaceInset, FaceInset> next = new IdentityHashMap<>();
        Map<FaceInset, FaceInset> previous = new IdentityHashMap<>();
        entries.forEach((join, paths) -> {
            List<RiverSpline> before = exits.getOrDefault(join, List.of());
            if (before.size() == 1 && paths.size() == 1 && before.get(0) instanceof FaceInset a
                && paths.get(0) instanceof FaceInset b && a != b) {
                next.put(a, b);
                previous.put(b, a);
            }
        });
        Map<RiverSpline, RiverSpline> fitted = new IdentityHashMap<>();
        for (List<RiverSpline> paths : courses.values()) {
            for (RiverSpline path : paths) {
                if (path instanceof FaceInset start && !previous.containsKey(start)) {
                    FallTransition transition = new FallTransition();
                    for (FaceInset reach = start; reach != null; reach = next.get(reach)) {
                        checkCancelled.run();
                        transition.append(reach);
                    }
                    transition.fit(fitted, checkCancelled);
                }
            }
        }
        courses.replaceAll((cell, paths) -> paths.stream().map(path -> path instanceof FaceInset reach
            ? fitted.getOrDefault(reach, reach.path()) : path).toList());
    }

    private record Join(long x, long y, long z) {
        static Join at(Vec3 point) {
            return new Join(Math.round(point.x * 1e6), Math.round(point.y * 1e6), Math.round(point.z * 1e6));
        }
    }

    private static List<RiverSpline> tracks(Cell cell, Watershed watershed, List<RiverSpline> paths) {
        OptionalDouble outflow = watershed.flow(cell.pos());
        if (paths.isEmpty() || outflow.isEmpty()) {
            return paths;
        }
        Feature feature = cell.feature();
        List<CellPos> entries = watershed.upstream(cell.pos()).stream().sorted(Comparator.comparingLong(CellPos::toLong)).toList();
        double flow = outflow.getAsDouble();
        if (feature.type == CellType.COURSE) {
            double inflow = entries.isEmpty() ? flow : watershed.flow(entries.get(0)).orElse(flow);
            return CourseCarver.faceTracks(paths, inflow, flow, Profile.COURSE);
        }
        if (feature.type == CellType.SOURCE && entries.isEmpty() && watershed.downstream(cell.pos()) != null && feature != Feature.SNOWMELT) {
            return CourseCarver.faceTracks(paths, flow, flow, Profile.HEADWATER_OUTLET);
        }
        if (feature == Feature.CONFLUENCE) {
            Optional<Cell> exit = Optional.ofNullable(watershed.downstream(cell.pos())).map(watershed::elevatedCell);
            entries = Confluence.rankEntries(cell, entries.stream().map(watershed::elevatedCell).toList(), exit).stream().map(Cell::pos).toList();
        } else if (!(feature.handler instanceof LakeInlet) && feature.type != CellType.SOURCE) {
            return paths;
        }
        List<RiverSpline> fitted = new ArrayList<>(paths);
        for (int i = 0; i < paths.size(); i++) {
            if (feature.handler instanceof LakeInlet && (i < entries.size()
                ? watershed.elevatedCell(entries.get(i)).feature().handler instanceof LakeInlet : !watershed.hasSpillway(cell.pos()))) {
                continue;
            }
            double discharge = i < entries.size() ? watershed.flow(entries.get(i)).orElse(flow) : flow;
            Profile profile = Profile.COURSE;
            if (feature == Feature.SNOWMELT && entries.isEmpty() && watershed.downstream(cell.pos()) != null) {
                boolean stem = i == paths.size() - 1;
                discharge = stem ? flow : flow / 2;
                profile = stem ? Profile.HEADWATER_OUTLET : Profile.HEADWATER;
            }
            fitted.set(i, CourseCarver.faceTracks(List.of(paths.get(i)), discharge, discharge, profile).get(0));
        }
        return List.copyOf(fitted);
    }
}
