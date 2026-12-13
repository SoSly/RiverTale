package org.sosly.rivertale.networking;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.config.GridSettings;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.river.RiverRegion;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.Watershed;

public final class WaterlinePreviewData {
    private static final int BITS = 21;
    private static final int SCALE = 256;
    private static final long SIGN = 1L << (BITS - 1);
    private static final long MASK = (1L << BITS) - 1;

    private WaterlinePreviewData() {}

    public static CompoundTag encode(RiverRegion data) {
        IntArrayList paths = new IntArrayList();
        LongArrayList points = new LongArrayList();
        List<CellPos> cells = data.region().cells();
        for (int i = 0; i < cells.size(); i++) {
            CellPos cell = cells.get(i);
            Watershed watershed = data.watershedAt(cell);
            if (watershed == null) {
                continue;
            }
            for (RiverSpline spline : watershed.waterlineSplines(cell)) {
                List<Vec3> preview = spline.previewPoints();
                paths.add(i);
                paths.add(preview.size());
                for (Vec3 point : preview) {
                    points.add(pack(point, cell));
                }
            }
        }
        CompoundTag result = new CompoundTag();
        result.putInt("cellBlocks", CommonConfig.get().cellBlocks());
        result.putIntArray("paths", paths.toIntArray());
        result.putLongArray("points", points.toLongArray());
        return result;
    }

    public static GridSettings grid(CompoundTag tag, int side) {
        int cellBlocks = tag.getInt("cellBlocks");
        if (cellBlocks % 16 != 0) {
            throw new IllegalArgumentException("Invalid waterline cell size");
        }
        return new GridSettings(cellBlocks / 16, side);
    }

    public static Map<CellPos, List<List<Vec3>>> decode(CompoundTag tag, RegionPos region, GridSettings grid) {
        int[] paths = tag.getIntArray("paths");
        long[] points = tag.getLongArray("points");
        if (paths.length == 0 && points.length == 0) {
            return Map.of();
        }
        if (paths.length % 2 != 0) {
            throw new IllegalArgumentException("Invalid waterline preview");
        }
        int side = grid.regionSize();
        int cellBlocks = grid.cellSize() * 16;
        Map<CellPos, List<List<Vec3>>> result = new LinkedHashMap<>();
        int offset = 0;
        for (int i = 0; i < paths.length; i += 2) {
            int index = paths[i];
            int count = paths[i + 1];
            if (index < 0 || index >= side * side || count < 2 || count > points.length - offset) {
                throw new IllegalArgumentException("Invalid waterline path");
            }
            CellPos cell = new CellPos(region.x() * side + index / side, region.z() * side + index % side);
            List<Vec3> path = new ArrayList<>(count);
            for (int j = 0; j < count; j++) {
                path.add(unpack(points[offset++], cell, cellBlocks));
            }
            result.computeIfAbsent(cell, key -> new ArrayList<>()).add(List.copyOf(path));
        }
        if (offset != points.length) {
            throw new IllegalArgumentException("Invalid waterline point count");
        }
        result.replaceAll((cell, reaches) -> List.copyOf(reaches));
        return Map.copyOf(result);
    }

    private static long pack(Vec3 point, CellPos cell) {
        return packCoordinate(point.x - cell.getMiddleBlockX()) | packCoordinate(point.y) << BITS
            | packCoordinate(point.z - cell.getMiddleBlockZ()) << (2 * BITS);
    }

    private static long packCoordinate(double value) {
        return Math.round(value * SCALE) & MASK;
    }

    private static Vec3 unpack(long point, CellPos cell, int cellBlocks) {
        double centerX = (double) cell.x() * cellBlocks + cellBlocks / 2;
        double centerZ = (double) cell.z() * cellBlocks + cellBlocks / 2;
        return new Vec3(centerX + unpackCoordinate(point), unpackCoordinate(point >>> BITS),
            centerZ + unpackCoordinate(point >>> (2 * BITS)));
    }

    private static double unpackCoordinate(long packed) {
        long coordinate = packed & MASK;
        return ((coordinate ^ SIGN) - SIGN) / (double) SCALE;
    }
}
