package org.sosly.rivertale.world;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.river.Flowline.Lake;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.terrain.CarveProposal;

public final class LakeFloodplain {
    public static final int SEARCH_REACH = 128;
    private static final int[][] SIDES = {{-1, 0}, {0, -1}, {0, 1}, {1, 0}};
    private static final Comparator<CellPos> CELL_ORDER = Comparator.comparingInt(CellPos::x).thenComparingInt(CellPos::z);
    private static final Comparator<Column> COLUMN_ORDER = Comparator.comparingInt(Column::level)
        .thenComparingInt(Column::x).thenComparingInt(Column::z);

    private final Lake lake;
    private final Map<CellPos, CellData> members;
    private final Function<ChunkPos, int[]> ground;
    private final long seed;
    private final Map<ChunkPos, int[]> floors = new HashMap<>();
    private final Long2IntOpenHashMap levels = new Long2IntOpenHashMap();
    private final PriorityQueue<Column> front = new PriorityQueue<>(COLUMN_ORDER);

    private LakeFloodplain(Lake lake, Map<CellPos, CellData> members, Function<ChunkPos, int[]> ground, long seed) {
        this.lake = lake;
        this.members = members;
        this.ground = ground;
        this.seed = seed;
        levels.defaultReturnValue(Integer.MAX_VALUE);
    }

    public static Result plan(Lake lake, Map<CellPos, CellData> members, Function<ChunkPos, int[]> ground,
                              long seed, int preferredY, int seaY, Predicate<BlockPos> ocean, Runnable checkCancelled) {
        LakeFloodplain flood = new LakeFloodplain(lake, members, ground, seed);
        return flood.resolve(preferredY, seaY, ocean, checkCancelled);
    }

    private Result resolve(int preferredY, int seaY, Predicate<BlockPos> ocean, Runnable checkCancelled) {
        CellPos start = members.keySet().stream().min(Comparator.comparingInt((CellPos pos) ->
            floor(pos.getMiddleBlockX(), pos.getMiddleBlockZ())).thenComparing(CELL_ORDER)).orElseThrow();
        int x = start.getMiddleBlockX();
        int z = start.getMiddleBlockZ();
        visit(x, z, floor(x, z) + 1, preferredY);
        int surface = preferredY;
        int count = 0;
        Map<ChunkPos, BitSet> flooded = new HashMap<>();
        while (!front.isEmpty()) {
            if ((count++ & 255) == 0) {
                checkCancelled.run();
            }
            Column column = front.remove();
            if (column.level() > surface) {
                break;
            }
            if (column.level() != levels.get(ChunkPos.asLong(column.x(), column.z()))) {
                continue;
            }
            if (reach(column.x(), column.z()) > SEARCH_REACH || (floor(column.x(), column.z()) < seaY
                && ocean.test(new BlockPos(column.x(), 0, column.z())))) {
                surface = Math.min(surface, Math.max(seaY, column.level() - 1));
                continue;
            }
            ChunkPos chunk = new ChunkPos(column.x() >> 4, column.z() >> 4);
            flooded.computeIfAbsent(chunk, ignored -> new BitSet(256)).set(index(column.x(), column.z()));
            for (int[] side : SIDES) {
                int nextX = column.x() + side[0];
                int nextZ = column.z() + side[1];
                visit(nextX, nextZ, Math.max(column.level(), floor(nextX, nextZ) + 1), surface);
            }
        }
        Map<RegionPos, Map<ChunkPos, BitSet>> owned = new HashMap<>();
        for (Map.Entry<ChunkPos, BitSet> entry : flooded.entrySet()) {
            ChunkPos chunk = entry.getKey();
            BitSet columns = entry.getValue();
            for (int i = columns.nextSetBit(0); i >= 0; i = columns.nextSetBit(i + 1)) {
                long pos = ChunkPos.asLong(chunk.getMinBlockX() + i / 16, chunk.getMinBlockZ() + i % 16);
                if (levels.get(pos) > surface) {
                    columns.clear(i);
                }
            }
            if (!columns.isEmpty()) {
                RegionPos owner = closest(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ()).getRegion();
                owned.computeIfAbsent(owner, ignored -> new HashMap<>()).put(chunk, columns);
            }
        }
        return new Result(surface, owned);
    }

    private void visit(int x, int z, int level, int limit) {
        long key = ChunkPos.asLong(x, z);
        if (level <= limit && level < levels.get(key)) {
            levels.put(key, level);
            front.add(new Column(x, z, level));
        }
    }

    private int reach(int x, int z) {
        return distance(closest(x, z), x, z);
    }

    private CellPos closest(int x, int z) {
        CellPos closest = null;
        int reach = Integer.MAX_VALUE;
        for (CellPos member : members.keySet()) {
            int distance = distance(member, x, z);
            if (distance < reach || (distance == reach && CELL_ORDER.compare(member, closest) < 0)) {
                reach = distance;
                closest = member;
            }
        }
        return closest;
    }

    private static int distance(CellPos member, int x, int z) {
        int dx = Math.max(member.getMinBlockX() - x, x - member.getMaxBlockX() + 1);
        int dz = Math.max(member.getMinBlockZ() - z, z - member.getMaxBlockZ() + 1);
        return Math.max(0, Math.max(dx, dz));
    }

    private int floor(int x, int z) {
        ChunkPos chunk = new ChunkPos(x >> 4, z >> 4);
        return floors.computeIfAbsent(chunk, this::terrain)[index(x, z)];
    }

    public static int[] sample(ChunkPos chunk, ToIntFunction<BlockPos> height) {
        int[] result = new int[256];
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                result[x * 16 + z] = height.applyAsInt(new BlockPos(chunk.getMinBlockX() + x, 0, chunk.getMinBlockZ() + z));
            }
        }
        return result;
    }

    private int[] terrain(ChunkPos chunk) {
        int[] terrain = ground.apply(chunk).clone();
        double[] beds = new double[256];
        double[] weights = new double[256];
        int[] banks = terrain.clone();
        members.forEach((pos, member) -> {
            for (var cut : LakeCarver.carve(pos, member, members, List.of(lake), chunk, seed, Integer.MAX_VALUE, false)) {
                int index = index(cut.x(), cut.z());
                if (cut.bank() != null) {
                    banks[index] = Math.min(banks[index], (int) Math.round(cut.bank().targetY(terrain[index])));
                } else {
                    double weight = Math.pow(cut.influence(), 3);
                    beds[index] += cut.bedY() * weight;
                    weights[index] += weight;
                }
            }
        });
        for (int i = 0; i < terrain.length; i++) {
            terrain[i] = weights[i] == 0 ? banks[i] : Math.min(terrain[i], (int) Math.round(beds[i] / weights[i]));
        }
        return terrain;
    }

    private static int index(int x, int z) {
        return (x & 15) * 16 + (z & 15);
    }

    private record Column(int x, int z, int level) {}

    public record Result(int surfaceY, Map<RegionPos, Map<ChunkPos, BitSet>> byRegion) {}

    public record Fill(int surfaceY, BitSet columns) {
        public Fill {
            columns = (BitSet) columns.clone();
        }

        @Override
        public BitSet columns() {
            return (BitSet) columns.clone();
        }

        public boolean covers(BlockPos point) {
            return point.getY() <= surfaceY && columns.get(index(point.getX(), point.getZ()));
        }

        public void propose(ChunkPos chunk, List<CarveProposal> proposals) {
            for (int i = columns.nextSetBit(0); i >= 0; i = columns.nextSetBit(i + 1)) {
                proposals.add(CarveProposal.flood(chunk.getMinBlockX() + i / 16, chunk.getMinBlockZ() + i % 16,
                    surfaceY, RiverCurrents.STILL));
            }
        }
    }
}
