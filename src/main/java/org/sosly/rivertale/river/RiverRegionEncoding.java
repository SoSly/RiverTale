package org.sosly.rivertale.river;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.core.Boundary;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.region.Region;
import org.sosly.rivertale.region.RegionType;
import org.sosly.rivertale.river.Flowline.Lake;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.terrain.LakeFloodplain.Fill;

final class RiverRegionEncoding {
    private static final int VERSION = 1;

    private RiverRegionEncoding() {}

    static CompoundTag encode(RiverRegion snapshot) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", VERSION);
        tag.putLong("region", snapshot.region().pos().toLong());
        tag.putString("type", snapshot.region().type().name());
        tag.put("boundaries", list(snapshot.region().boundaries(), Boundary::encode));
        tag.put("cells", list(snapshot.cells().values(), RiverRegionEncoding::encodeCellData));
        tag.put("flowlines", list(snapshot.flowlines(), RiverRegionEncoding::encodeFlowline));
        tag.put("watersheds", list(snapshot.watersheds(), WatershedEncoding::encode));
        tag.put("lakes", list(snapshot.lakes(), RiverRegionEncoding::encodeLake));
        tag.put("lakeWaterlines", encodeHeights(snapshot.lakeWaterlines()));
        tag.put("lakeFills", list(snapshot.lakeFills().entrySet(), RiverRegionEncoding::encodeFloodChunk));
        return tag;
    }

    static RiverRegion decode(RegionPos pos, CompoundTag tag) {
        if (tag.getInt("version") != VERSION) {
            throw new IllegalArgumentException("Unsupported river region version: " + tag.getInt("version"));
        }
        if (!tag.contains("region", Tag.TAG_LONG) || tag.getLong("region") != pos.toLong()) {
            throw new IllegalArgumentException("Unexpected river region position");
        }
        Region region = new Region(pos, RegionType.valueOf(tag.getString("type")), list(tag, "boundaries", Boundary::decode));
        Map<CellPos, CellData> cells = new HashMap<>();
        for (CellData cell : list(tag, "cells", RiverRegionEncoding::decodeCellData)) {
            cells.put(cell.cell().pos(), cell);
        }
        List<Flowline> flowlines = list(tag, "flowlines", RiverRegionEncoding::decodeFlowline);
        List<Watershed> watersheds = list(tag, "watersheds", WatershedEncoding::decode);
        List<Lake> lakes = list(tag, "lakes", RiverRegionEncoding::decodeLake);
        return new RiverRegion(region, cells, flowlines, watersheds, lakes, decodeHeights(tag, "lakeWaterlines"), decodeFloodChunks(tag));
    }

    private static CompoundTag encodeCellData(CellData data) {
        CompoundTag tag = encodeCell(data.cell());
        tag.putInt("height", data.height());
        return tag;
    }

    private static CellData decodeCellData(CompoundTag tag) {
        return new CellData(decodeCell(tag), tag.getInt("height"));
    }

    static CompoundTag encodeCell(Cell cell) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("pos", cell.pos().toLong());
        tag.putLongArray("samples", cell.samplePositions().stream().mapToLong(ChunkPos::toLong).toArray());
        tag.put("directions", enumNames(cell.flowDirections()));
        tag.putString("feature", cell.feature().name());
        cell.cellY().ifPresent(value -> tag.putInt("elevation", value));
        tag.putInt("overFill", cell.overFill());
        tag.put("tags", enumNames(cell.tags()));
        return tag;
    }

    static Cell decodeCell(CompoundTag tag) {
        CellPos pos = new CellPos(tag.getLong("pos"));
        Set<ChunkPos> samples = Arrays.stream(tag.getLongArray("samples")).mapToObj(ChunkPos::new).collect(Collectors.toUnmodifiableSet());
        List<FlowDirection> directions = enumNames(tag, "directions", FlowDirection::valueOf);
        Feature feature = Feature.valueOf(tag.getString("feature"));
        OptionalInt elevation = tag.contains("elevation", Tag.TAG_INT) ? OptionalInt.of(tag.getInt("elevation")) : OptionalInt.empty();
        return new Cell(pos, samples, directions, feature, elevation, tag.getInt("overFill"), Set.copyOf(enumNames(tag, "tags", CellTag::valueOf)));
    }

    private static CompoundTag encodeFlowline(Flowline line) {
        CompoundTag tag = new CompoundTag();
        tag.putLongArray("cells", line.cells().stream().mapToLong(CellPos::toLong).toArray());
        if (line.terminus() != null) {
            tag.putLong("terminus", line.terminus().toLong());
        }
        tag.putBoolean("valid", line.isValid());
        tag.put("lakes", list(line.lakes(), RiverRegionEncoding::encodeLake));
        return tag;
    }

    private static Flowline decodeFlowline(CompoundTag tag) {
        List<CellPos> cells = Arrays.stream(tag.getLongArray("cells")).mapToObj(CellPos::new).toList();
        CellPos terminus = tag.contains("terminus", Tag.TAG_LONG) ? new CellPos(tag.getLong("terminus")) : null;
        return new Flowline(cells, terminus, tag.getBoolean("valid"), list(tag, "lakes", RiverRegionEncoding::decodeLake));
    }

    private static CompoundTag encodeLake(Lake lake) {
        CompoundTag tag = new CompoundTag();
        tag.putString("feature", lake.feature().name());
        tag.put("depths", encodeHeights(lake.depths()));
        tag.putBoolean("forcedOutlet", lake.forcedOutlet());
        return tag;
    }

    private static Lake decodeLake(CompoundTag tag) {
        return new Lake(Feature.valueOf(tag.getString("feature")), decodeHeights(tag, "depths"), tag.getBoolean("forcedOutlet"));
    }

    private static ListTag encodeHeights(Map<CellPos, Integer> heights) {
        return list(heights.entrySet(), entry -> {
            CompoundTag tag = new CompoundTag();
            tag.putLong("pos", entry.getKey().toLong());
            tag.putInt("height", entry.getValue());
            return tag;
        });
    }

    private static Map<CellPos, Integer> decodeHeights(CompoundTag tag, String key) {
        Map<CellPos, Integer> heights = new HashMap<>();
        for (CompoundTag entry : list(tag, key, Function.identity())) {
            heights.put(new CellPos(entry.getLong("pos")), entry.getInt("height"));
        }
        return heights;
    }

    private static CompoundTag encodeFloodChunk(Map.Entry<ChunkPos, List<Fill>> chunk) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("chunk", chunk.getKey().toLong());
        tag.put("fills", list(chunk.getValue(), fill -> {
            CompoundTag entry = new CompoundTag();
            entry.putInt("surfaceY", fill.surfaceY());
            entry.putLongArray("columns", fill.columns().toLongArray());
            return entry;
        }));
        return tag;
    }

    private static Map<ChunkPos, List<Fill>> decodeFloodChunks(CompoundTag tag) {
        Map<ChunkPos, List<Fill>> chunks = new HashMap<>();
        for (CompoundTag chunk : list(tag, "lakeFills", Function.identity())) {
            List<Fill> fills = list(chunk, "fills", fill -> new Fill(fill.getInt("surfaceY"), BitSet.valueOf(fill.getLongArray("columns"))));
            chunks.put(new ChunkPos(chunk.getLong("chunk")), fills);
        }
        return chunks;
    }

    static <T> ListTag list(Collection<T> values, Function<T, CompoundTag> encode) {
        ListTag tags = new ListTag();
        values.forEach(value -> tags.add(encode.apply(value)));
        return tags;
    }

    static <T> List<T> list(CompoundTag parent, String key, Function<CompoundTag, T> decode) {
        if (!(parent.get(key) instanceof ListTag tags) || (!tags.isEmpty() && tags.getElementType() != Tag.TAG_COMPOUND)) {
            throw new IllegalArgumentException("Invalid river region list: " + key);
        }
        List<T> values = new ArrayList<>(tags.size());
        for (int i = 0; i < tags.size(); i++) {
            values.add(decode.apply(tags.getCompound(i)));
        }
        return List.copyOf(values);
    }

    static ListTag enumNames(Collection<? extends Enum<?>> values) {
        ListTag tags = new ListTag();
        values.forEach(value -> tags.add(StringTag.valueOf(value.name())));
        return tags;
    }

    static <T> List<T> enumNames(CompoundTag parent, String key, Function<String, T> decode) {
        ListTag tags = parent.getList(key, Tag.TAG_STRING);
        List<T> values = new ArrayList<>(tags.size());
        for (int i = 0; i < tags.size(); i++) {
            values.add(decode.apply(tags.getString(i)));
        }
        return List.copyOf(values);
    }
}
