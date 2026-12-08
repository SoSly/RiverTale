package org.sosly.rivertale.world;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.BitSet;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/** Immutable NOISE-stage terrain and tunnel water geometry. Surface, carvers, and banks can then run in any neighbor order. */
public final class CaveBankTerrain {
    static final int COLUMNS = 256;
    private static final int AIR = 0;
    private static final int ROCK = 1;
    private static final int OTHER = 2;
    private static final String TERRAIN_TAG = "rivertale:cave_bank_terrain";
    private static final String TUNNELS_TAG = "rivertale:cave_bank_tunnels";
    private static final String RESERVED_TAG = "rivertale:cave_bank_reserved";

    private final int minY;
    private final int maxY;
    private final int[] runs;
    private final int[] tunnels;
    private final BitSet reserved;

    private CaveBankTerrain(int minY, int maxY, int[] runs, int[] tunnels, BitSet reserved) {
        this.minY = minY;
        this.maxY = maxY;
        this.runs = runs;
        this.tunnels = tunnels;
        this.reserved = reserved;
    }

    static void captureIfSupported(ChunkAccess chunk, @Nullable int[] tunnels, BitSet reserved) {
        if (chunk instanceof Storage storage) {
            storage.rivertaleSetCaveBankTerrain(capture(chunk, tunnels, reserved));
        }
    }

    private static CaveBankTerrain capture(ChunkAccess chunk, @Nullable int[] tunnels, BitSet reserved) {
        LevelChunkSection[] sections = chunk.getSections();
        int[] sectionTypes = new int[sections.length];
        for (int i = 0; i < sections.length; i++) {
            sectionTypes[i] = uniformType(sections[i]);
        }
        IntArrayList runs = new IntArrayList();
        runs.size(COLUMNS + 1);
        for (int column = 0; column < COLUMNS; column++) {
            runs.set(column, runs.size());
            int previous = -1;
            for (int section = 0; section < sections.length; section++) {
                int baseY = chunk.getSectionYFromSectionIndex(section) << 4;
                int uniform = sectionTypes[section];
                if (uniform >= 0) {
                    previous = append(runs, previous, baseY, uniform);
                    continue;
                }
                for (int y = 0; y < 16; y++) {
                    int type = type(sections[section].getBlockState(column / 16, y, column % 16));
                    previous = append(runs, previous, baseY + y, type);
                }
            }
        }
        runs.set(COLUMNS, runs.size());
        return new CaveBankTerrain(chunk.getMinBuildHeight(), chunk.getMaxBuildHeight(), runs.toIntArray(),
            tunnels == null ? new int[0] : tunnels, reserved);
    }

    private static int uniformType(LevelChunkSection section) {
        if (section.hasOnlyAir()) {
            return AIR;
        }
        if (!section.maybeHas(state -> type(state) != ROCK)) {
            return ROCK;
        }
        return -1;
    }

    private static int append(IntArrayList runs, int previous, int y, int type) {
        if (type != previous) {
            runs.add((y << 2) | type);
        }
        return type;
    }

    private static int type(BlockState state) {
        if (Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(state) && state.getFluidState().isEmpty()) {
            return ROCK;
        }
        return state.isAir() ? AIR : OTHER;
    }

    private int typeAt(int x, int y, int z) {
        if (y < minY || y >= maxY) {
            return OTHER;
        }
        int column = column(x, z);
        int run = runs[column + 1] - 1;
        while (runs[run] >> 2 > y) {
            run--;
        }
        return runs[run] & 3;
    }

    boolean air(int x, int y, int z) {
        return typeAt(x, y, z) == AIR;
    }

    boolean rock(int x, int y, int z) {
        return typeAt(x, y, z) == ROCK;
    }

    boolean reserved(int x, int z) {
        return reserved.get(column(x, z));
    }

    boolean tunnel(int x, int z) {
        int column = column(x, z);
        int low = 0;
        int high = tunnelCount() - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int candidate = tunnelColumn(mid);
            if (candidate == column) {
                return true;
            }
            if (candidate < column) {
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        return false;
    }

    int tunnelCount() {
        return tunnels.length / 3;
    }

    int tunnelColumn(int i) {
        return tunnels[3 * i];
    }

    int tunnelBed(int i) {
        return tunnels[3 * i + 1];
    }

    int tunnelWater(int i) {
        return tunnels[3 * i + 2];
    }

    private static int column(int x, int z) {
        return (x & 15) * 16 + (z & 15);
    }

    @Nullable
    public static CaveBankTerrain get(ChunkAccess chunk) {
        if (chunk instanceof ImposterProtoChunk proxy) {
            chunk = proxy.getWrapped();
        }
        return chunk instanceof Storage storage ? storage.rivertaleGetCaveBankTerrain() : null;
    }

    public static void set(ChunkAccess chunk, @Nullable CaveBankTerrain terrain) {
        if (chunk instanceof Storage storage) {
            storage.rivertaleSetCaveBankTerrain(terrain);
        }
    }

    public static void load(ChunkAccess chunk, CompoundTag tag) {
        if (tag.contains(TERRAIN_TAG)) {
            set(chunk, new CaveBankTerrain(chunk.getMinBuildHeight(), chunk.getMaxBuildHeight(), tag.getIntArray(TERRAIN_TAG),
                tag.getIntArray(TUNNELS_TAG), BitSet.valueOf(tag.getLongArray(RESERVED_TAG))));
        }
    }

    public void write(CompoundTag tag) {
        tag.putIntArray(TERRAIN_TAG, runs);
        if (tunnels.length > 0) {
            tag.putIntArray(TUNNELS_TAG, tunnels);
        }
        if (!reserved.isEmpty()) {
            tag.putLongArray(RESERVED_TAG, reserved.toLongArray());
        }
    }

    public interface Storage {
        @Nullable
        CaveBankTerrain rivertaleGetCaveBankTerrain();

        void rivertaleSetCaveBankTerrain(@Nullable CaveBankTerrain terrain);
    }
}
