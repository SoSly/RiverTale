package org.sosly.rivertale.river;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.cell.feature.WaterfallHideout;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.Watershed.Geometry;

final class WatershedEncoding {
    private WatershedEncoding() {}

    static CompoundTag encode(Watershed watershed) {
        Geometry geometry = watershed.geometry();
        CompoundTag tag = new CompoundTag();
        tag.put("cells", RiverRegionEncoding.list(watershed.links().entrySet(),
            link -> encodeCell(link.getKey(), link.getValue(), geometry)));
        return tag;
    }

    private static CompoundTag encodeCell(CellPos pos, @Nullable CellPos downstream, Geometry geometry) {
        CompoundTag cell = new CompoundTag();
        cell.putLong("pos", pos.toLong());
        if (downstream != null) {
            cell.putLong("downstream", downstream.toLong());
        }
        if (geometry.elevations().containsKey(pos)) {
            cell.put("elevated", RiverRegionEncoding.encodeCell(geometry.elevations().get(pos)));
        }
        if (geometry.flows().containsKey(pos)) {
            cell.putDouble("flow", geometry.flows().get(pos));
        }
        if (geometry.waterlines().containsKey(pos)) {
            cell.put("waterlines", RiverRegionEncoding.list(geometry.waterlines().get(pos), SplineEncoding::encode));
        }
        if (geometry.tags().containsKey(pos)) {
            cell.put("tags", RiverRegionEncoding.enumNames(geometry.tags().get(pos)));
        }
        if (geometry.plungePoolEnds().containsKey(pos)) {
            cell.putDouble("poolEnd", geometry.plungePoolEnds().get(pos));
        }
        if (geometry.hideouts().containsKey(pos)) {
            cell.put("hideout", encodeHideout(geometry.hideouts().get(pos)));
        }
        if (geometry.spillways().contains(pos)) {
            cell.putBoolean("spillway", true);
        }
        return cell;
    }

    static Watershed decode(CompoundTag tag) {
        List<CompoundTag> cells = RiverRegionEncoding.list(tag, "cells", Function.identity());
        Map<CellPos, CellPos> links = new HashMap<>();
        CellPos terminus = null;
        for (CompoundTag cell : cells) {
            CellPos pos = new CellPos(cell.getLong("pos"));
            if (cell.contains("downstream", Tag.TAG_LONG)) {
                links.put(pos, new CellPos(cell.getLong("downstream")));
            } else if (terminus == null) {
                terminus = pos;
            } else {
                throw new IllegalArgumentException("Multiple outlets in saved watershed");
            }
        }
        if (terminus == null || links.size() + 1 != cells.size()) {
            throw new IllegalArgumentException("Invalid links in saved watershed");
        }
        return Watershed.fromLinks(terminus, links).withGeometry(decodeGeometry(cells));
    }

    private static Geometry decodeGeometry(List<CompoundTag> cells) {
        Map<CellPos, Cell> elevations = new HashMap<>();
        Map<CellPos, Double> flows = new HashMap<>();
        Map<CellPos, List<RiverSpline>> paths = new HashMap<>();
        Map<CellPos, Set<CellTag>> tags = new HashMap<>();
        Map<CellPos, Double> pools = new HashMap<>();
        Map<CellPos, WaterfallHideout> hideouts = new HashMap<>();
        Set<CellPos> spillways = new HashSet<>();
        for (CompoundTag cell : cells) {
            CellPos pos = new CellPos(cell.getLong("pos"));
            if (cell.contains("elevated", Tag.TAG_COMPOUND)) {
                elevations.put(pos, RiverRegionEncoding.decodeCell(cell.getCompound("elevated")));
            }
            if (cell.contains("flow", Tag.TAG_DOUBLE)) {
                flows.put(pos, cell.getDouble("flow"));
            }
            if (cell.contains("waterlines", Tag.TAG_LIST)) {
                paths.put(pos, RiverRegionEncoding.list(cell, "waterlines", SplineEncoding::decode));
            }
            if (cell.contains("tags", Tag.TAG_LIST)) {
                tags.put(pos, Set.copyOf(RiverRegionEncoding.enumNames(cell, "tags", CellTag::valueOf)));
            }
            if (cell.contains("poolEnd", Tag.TAG_DOUBLE)) {
                pools.put(pos, cell.getDouble("poolEnd"));
            }
            if (cell.contains("hideout", Tag.TAG_COMPOUND)) {
                hideouts.put(pos, decodeHideout(cell.getCompound("hideout")));
            }
            if (cell.getBoolean("spillway")) {
                spillways.add(pos);
            }
        }
        return new Geometry(elevations, flows, paths, tags, pools, hideouts, spillways);
    }

    private static CompoundTag encodeHideout(WaterfallHideout hideout) {
        CompoundTag tag = new CompoundTag();
        SplineEncoding.putVectors(tag, "entranceAndInward", hideout.entrance(), hideout.inward());
        tag.putDouble("curtainDepth", hideout.curtainDepth());
        tag.putInt("floor", hideout.floor());
        return tag;
    }

    private static WaterfallHideout decodeHideout(CompoundTag tag) {
        Vec3[] vectors = SplineEncoding.vectors(tag, "entranceAndInward");
        return new WaterfallHideout(vectors[0], vectors[1], tag.getDouble("curtainDepth"), tag.getInt("floor"));
    }
}
