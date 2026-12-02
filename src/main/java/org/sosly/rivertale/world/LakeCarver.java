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
import org.sosly.rivertale.terrain.CarveProposal;

final class LakeCarver {
    private static final int SHORE_SCALE = 8;

    private LakeCarver() {}

    static List<CarveProposal> carve(CellPos pos, CellData lake, Map<CellPos, CellData> cells,
                                    List<Lake> lakes, ChunkPos chunk, long seed) {
        int extra = CommonConfig.get().maxLakeCells();
        int size = CommonConfig.get().cellBlocks();
        int radius = size / SHORE_SCALE;
        if (extra == 0 || chunk.getMinBlockX() >= pos.getMaxBlockX() + radius
            || chunk.getMaxBlockX() < pos.getMinBlockX() - radius || chunk.getMinBlockZ() >= pos.getMaxBlockZ()
            || chunk.getMaxBlockZ() < pos.getMinBlockZ()) {
            return List.of();
        }

        double surface = surface(lake);
        double center = lake.cell().overFill() + (double) extra;
        List<Lake> footprints = lakes.stream().filter(plan -> contains(plan, lake)).toList();
        SplittableRandom random = new SplittableRandom(seed ^ pos.toLong());
        double[] xMeander = {random.nextDouble(radius), random.nextDouble(radius)};
        double[] zMeander = {random.nextDouble(radius), random.nextDouble(radius)};
        List<CarveProposal> proposals = new ArrayList<>();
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
                carveQuadrant(quadrant, bank, chunk, surface, xMeander[(dx + 1) / 2], zMeander[(dz + 1) / 2], proposals);
                // Only the flank across the X edge emits into the dry corner, so the cut is never counted twice.
                if (!isLake(xCell) && diagonal > 0) {
                    carveDryCorner(quadrant, bank, chunk, surface, proposals);
                }
            }
        }
        return proposals;
    }

    private static void carveQuadrant(Quadrant q, Bank bank, ChunkPos chunk, double surface,
                                     double xMeander, double zMeander, List<CarveProposal> proposals) {
        int startX = q.dx() < 0 ? q.edgeX() : q.cx();
        int startZ = q.dz() < 0 ? q.edgeZ() : q.cz();
        for (int x = Math.max(chunk.getMinBlockX(), startX); x < Math.min(chunk.getMaxBlockX() + 1, startX + q.half()); x++) {
            double a = Math.abs(x + 0.5 - q.cx());
            double zExtent = q.half() - (bank.zNeighbor() == 0 ? inset(a, q, zMeander) : 0);
            for (int z = Math.max(chunk.getMinBlockZ(), startZ); z < Math.min(chunk.getMaxBlockZ() + 1, startZ + q.half()); z++) {
                double b = Math.abs(z + 0.5 - q.cz());
                double xExtent = q.half() - (bank.xNeighbor() == 0 ? inset(b, q, xMeander) : 0);
                double cut = bank.round() ? q.roundedDepth(x, z, bank.corner()) : 0;
                if (a < xExtent && b < zExtent) {
                    double u = a / xExtent;
                    double v = b / zExtent;
                    double fade = q.cornerFade(xExtent - a, zExtent - b);
                    cut = Math.max(cut, bank.depthAt(u * u, v * v, fade));
                }
                addCut(proposals, x, z, surface, cut);
            }
        }
    }

    private static void carveDryCorner(Quadrant q, Bank bank, ChunkPos chunk, double surface, List<CarveProposal> proposals) {
        int startX = q.dx() < 0 ? q.edgeX() - q.radius() : q.edgeX();
        int startZ = q.dz() < 0 ? q.edgeZ() : q.edgeZ() - q.radius();
        double corner = bank.corner();
        for (int x = Math.max(chunk.getMinBlockX(), startX); x < Math.min(chunk.getMaxBlockX() + 1, startX + q.radius()); x++) {
            for (int z = Math.max(chunk.getMinBlockZ(), startZ); z < Math.min(chunk.getMaxBlockZ() + 1, startZ + q.radius()); z++) {
                addCut(proposals, x, z, surface, q.roundedDepth(x, z, corner));
            }
        }
    }

    private static double inset(double along, Quadrant q, double amount) {
        double t = Mth.clamp(along / (q.half() - q.radius()), 0, 1);
        double envelope = 1 - t * t;
        return amount * envelope * envelope;
    }

    private static void addCut(List<CarveProposal> proposals, int x, int z, double surface, double cut) {
        if (cut > 0) {
            proposals.add(new CarveProposal(x, z, surface - cut, Math.min(1, cut)));
        }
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
