package org.sosly.rivertale.world;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import java.util.Arrays;
import net.minecraft.core.BlockPos;

final class ChunkWaterPositions {
    private ChunkWaterPositions() {}

    static int key(int x, int y, int z) {
        return (y << 8) | ((x & 15) << 4) | (z & 15);
    }

    static int indexOf(BlockPos pos, int[] entries, int valueBits) {
        int key = key(pos.getX(), pos.getY(), pos.getZ()) << valueBits;
        int found = Arrays.binarySearch(entries, key);
        int index = found < 0 ? ~found : found;
        return index < entries.length && (entries[index] >> valueBits) == (key >> valueBits) ? index : -1;
    }

    static int[] pack(Int2IntMap values, int valueBits) {
        int[] entries = new int[values.size()];
        int i = 0;
        for (Int2IntMap.Entry entry : values.int2IntEntrySet()) {
            entries[i++] = (entry.getIntKey() << valueBits) | entry.getIntValue();
        }
        Arrays.sort(entries);
        return entries;
    }
}
