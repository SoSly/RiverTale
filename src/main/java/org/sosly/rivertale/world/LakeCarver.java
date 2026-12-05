package org.sosly.rivertale.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.Flowline.Lake;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.terrain.BankProfile;
import org.sosly.rivertale.terrain.CarveProposal;

final class LakeCarver {
    private static final int SHORE_SCALE = 8;

    private LakeCarver() {}

    static int searchReach(int cellSize) {
        return cellSize / SHORE_SCALE + BankProfile.BASIN_REACH;
    }

    static List<CarveProposal> carve(CellPos pos, CellData lake, Map<CellPos, CellData> cells,
                                    List<Lake> lakes, ChunkPos chunk, long seed) {
        return carve(pos, lake, cells, lakes, chunk, seed, Integer.MAX_VALUE);
    }

    static List<CarveProposal> carve(CellPos pos, CellData lake, Map<CellPos, CellData> cells,
                                    List<Lake> lakes, ChunkPos chunk, long seed, int inletCap) {
        return carve(pos, lake, cells, lakes, chunk, seed, inletCap, true);
    }

    static List<CarveProposal> carve(CellPos pos, CellData lake, Map<CellPos, CellData> cells,
                                     List<Lake> lakes, ChunkPos chunk, long seed, int inletCap, boolean fillBowl) {
        int extra = CommonConfig.get().maxLakeCells();
        int size = CommonConfig.get().cellBlocks();
        int radius = size / SHORE_SCALE;
        int reach = searchReach(size);
        if (extra == 0 || chunk.getMinBlockX() >= pos.getMaxBlockX() + reach
            || chunk.getMaxBlockX() < pos.getMinBlockX() - reach || chunk.getMinBlockZ() >= pos.getMaxBlockZ() + reach
            || chunk.getMaxBlockZ() < pos.getMinBlockZ() - reach) {
            return List.of();
        }

        double surface = surface(lake);
        double center = lake.cell().overFill() + (double) extra;
        List<Lake> footprints = lakes.stream().filter(plan -> contains(plan, lake)).toList();
        SplittableRandom random = new SplittableRandom(seed ^ pos.toLong());
        double[] xMeander = {random.nextDouble(radius), random.nextDouble(radius)};
        double[] zMeander = {random.nextDouble(radius), random.nextDouble(radius)};
        Footprint footprint = new Footprint(chunk);
        for (int dx : new int[]{-1, 1}) {
            for (int dz : new int[]{-1, 1}) {
                CellData xCell = cells.get(new CellPos(pos.x() + dx, pos.z()));
                CellData zCell = cells.get(new CellPos(pos.x(), pos.z() + dz));
                CellData diagonalCell = cells.get(new CellPos(pos.x() + dx, pos.z() + dz));
                double xNeighbor = depth(xCell, lake.feature(), surface, extra, footprints);
                double zNeighbor = depth(zCell, lake.feature(), surface, extra, footprints);
                double diagonal = depth(diagonalCell, lake.feature(), surface, extra, footprints);
                boolean round = diagonal > 0 && (!isLake(xCell) || !isLake(zCell))
                    || xNeighbor > 0 && zNeighbor > 0 && !isLake(diagonalCell);
                Bank bank = new Bank(center, xNeighbor, zNeighbor, diagonal, round);
                Quadrant quadrant = new Quadrant(pos.getMiddleBlockX(), pos.getMiddleBlockZ(), dx, dz, size / 2, radius);
                carveQuadrant(quadrant, bank, footprint, xMeander[(dx + 1) / 2], zMeander[(dz + 1) / 2]);
                // Only the flank across the X edge emits into the dry corner, so the cut is never counted twice.
                if (!isLake(xCell) && diagonal > 0) {
                    carveDryCorner(quadrant, bank, footprint);
                }
            }
        }
        int waterY = Math.min(inletCap, Mth.floor(RiverSpline.waterlineY(surface, RiverShaping.getSeaLevel())));
        return footprint.proposals(surface, waterY, fillBowl);
    }

    private static void carveQuadrant(Quadrant q, Bank bank, Footprint footprint, double xMeander, double zMeander) {
        int startX = q.dx() < 0 ? q.edgeX() : q.cx();
        int startZ = q.dz() < 0 ? q.edgeZ() : q.cz();
        for (int x = Math.max(footprint.minX, startX); x < Math.min(footprint.maxX(), startX + q.half()); x++) {
            double a = Math.abs(x + 0.5 - q.cx());
            double zExtent = q.half() - (bank.zNeighbor() == 0 ? inset(a, q, zMeander) : 0);
            for (int z = Math.max(footprint.minZ, startZ); z < Math.min(footprint.maxZ(), startZ + q.half()); z++) {
                double b = Math.abs(z + 0.5 - q.cz());
                double xExtent = q.half() - (bank.xNeighbor() == 0 ? inset(b, q, xMeander) : 0);
                double cut = bank.round() ? q.roundedDepth(x, z, bank.corner()) : 0;
                if (a < xExtent && b < zExtent) {
                    double u = a / xExtent;
                    double v = b / zExtent;
                    double fade = q.cornerFade(xExtent - a, zExtent - b);
                    cut = Math.max(cut, bank.depthAt(u * u, v * v, fade));
                }
                footprint.add(x, z, cut);
            }
        }
    }

    private static void carveDryCorner(Quadrant q, Bank bank, Footprint footprint) {
        int startX = q.dx() < 0 ? q.edgeX() - q.radius() : q.edgeX();
        int startZ = q.dz() < 0 ? q.edgeZ() : q.edgeZ() - q.radius();
        double corner = bank.corner();
        for (int x = Math.max(footprint.minX, startX); x < Math.min(footprint.maxX(), startX + q.radius()); x++) {
            for (int z = Math.max(footprint.minZ, startZ); z < Math.min(footprint.maxZ(), startZ + q.radius()); z++) {
                footprint.add(x, z, q.roundedDepth(x, z, corner));
            }
        }
    }

    private static double inset(double along, Quadrant q, double amount) {
        double t = Mth.clamp(along / (q.half() - q.radius()), 0, 1);
        double envelope = 1 - t * t;
        return amount * envelope * envelope;
    }

    private static boolean isLake(CellData cell) {
        return cell != null && (cell.feature() == Feature.KETTLE || cell.feature() == Feature.ENDORHEIC);
    }

    private static boolean contains(Lake plan, CellData member) {
        return plan.depths().getOrDefault(member.cell().pos(), -1) == member.cell().overFill();
    }

    private static double depth(CellData neighbor, Feature feature, double surface, int extra, List<Lake> footprints) {
        if (neighbor == null || neighbor.feature() != feature || surface(neighbor) != surface
            || footprints.stream().noneMatch(plan -> contains(plan, neighbor))) {
            return 0;
        }
        return neighbor.cell().overFill() + (double) extra;
    }

    private static double surface(CellData member) {
        return (double) member.height() + member.cell().overFill();
    }

    private static final class Footprint {
        private static final int PADDING = BankProfile.BASIN_REACH;
        private static final int WIDTH = 16 + 2 * PADDING;

        private final int minX;
        private final int minZ;
        private final double[][] depths = new double[WIDTH][WIDTH];
        private int wetColumns;

        private Footprint(ChunkPos chunk) {
            minX = chunk.getMinBlockX() - PADDING;
            minZ = chunk.getMinBlockZ() - PADDING;
        }

        private int maxX() {
            return minX + WIDTH;
        }

        private int maxZ() {
            return minZ + WIDTH;
        }

        private void add(int x, int z, double depth) {
            if (depth <= 0) {
                return;
            }
            int column = x - minX;
            int row = z - minZ;
            if (depths[row][column] == 0) {
                wetColumns++;
            }
            depths[row][column] = Math.max(depth, depths[row][column]);
        }

        private List<CarveProposal> proposals(double surface, int waterY, boolean fillBowl) {
            if (wetColumns == 0) {
                return List.of();
            }
            List<CarveProposal> proposals = new ArrayList<>();
            double[][] horizontal = null;
            for (int z = PADDING; z < WIDTH - PADDING; z++) {
                for (int x = PADDING; x < WIDTH - PADDING; x++) {
                    double depth = depths[z][x];
                    if (depth > 0) {
                        int worldX = minX + x;
                        int worldZ = minZ + z;
                        double influence = Math.min(1, depth);
                        proposals.add(fillBowl ? CarveProposal.wetBed(worldX, worldZ, surface - depth, influence, waterY, RiverCurrents.STILL)
                            : new CarveProposal(worldX, worldZ, surface - depth, influence));
                        continue;
                    }
                    if (horizontal == null) {
                        horizontal = horizontalDistances();
                    }
                    double distance = shoreDistance(horizontal, x, z);
                    if (distance < PADDING) {
                        proposals.add(CarveProposal.bank(minX + x, minZ + z, surface, distance, PADDING));
                    }
                }
            }
            return proposals;
        }

        private double[][] horizontalDistances() {
            double[][] horizontal = new double[WIDTH][WIDTH];
            for (int z = 0; z < WIDTH; z++) {
                int closest = -WIDTH;
                for (int x = 0; x < WIDTH; x++) {
                    if (depths[z][x] > 0) {
                        closest = x;
                    }
                    horizontal[z][x] = edgeDistance(x - closest);
                }
                closest = 2 * WIDTH;
                for (int x = WIDTH - 1; x >= 0; x--) {
                    if (depths[z][x] > 0) {
                        closest = x;
                    }
                    horizontal[z][x] = Math.min(horizontal[z][x], edgeDistance(closest - x));
                }
            }
            return horizontal;
        }

        private static double shoreDistance(double[][] horizontal, int x, int z) {
            double best = PADDING * PADDING;
            for (int row = z - PADDING; row <= z + PADDING; row++) {
                double dx = horizontal[row][x];
                double dz = edgeDistance(Math.abs(row - z));
                best = Math.min(best, dx * dx + dz * dz);
            }
            return Math.sqrt(best);
        }

        private static double edgeDistance(int blocks) {
            return Math.max(0, blocks - 0.5);
        }
    }

    private record Quadrant(int cx, int cz, int dx, int dz, int half, int radius) {
        int edgeX() {
            return cx + dx * half;
        }

        int edgeZ() {
            return cz + dz * half;
        }

        double cornerFade(double fromXEdge, double fromZEdge) {
            return Math.min(1, Math.min(fromXEdge, fromZEdge) / radius);
        }

        double roundedDepth(int x, int z, double depth) {
            double a = radius - Math.abs(x + 0.5 - edgeX());
            double b = radius - Math.abs(z + 0.5 - edgeZ());
            if (a <= 0 || b <= 0) {
                return 0;
            }
            return depth * Math.max(0, (Math.hypot(a, b) / radius - 1) / (Math.sqrt(2) - 1));
        }
    }

    private record Bank(double center, double xNeighbor, double zNeighbor, double diagonal, boolean round) {
        double corner() {
            if (diagonal == 0 && (xNeighbor == 0 || zNeighbor == 0)) {
                return 0;
            }
            int members = 1 + (xNeighbor > 0 ? 1 : 0) + (zNeighbor > 0 ? 1 : 0) + (diagonal > 0 ? 1 : 0);
            return (center + xNeighbor + zNeighbor + diagonal) / members;
        }

        double depthAt(double u, double v, double fade) {
            if (xNeighbor == 0 && zNeighbor == 0 && diagonal == 0) {
                return center * Math.max(0, 1 - u - v);
            }
            double xEdge = xNeighbor == 0 ? 0 : (center + xNeighbor) / 2;
            double zEdge = zNeighbor == 0 ? 0 : (center + zNeighbor) / 2;
            return (1 - v) * ((1 - u) * center + u * xEdge) + v * ((1 - u) * zEdge + u * corner() * (round ? fade : 1));
        }
    }
}
