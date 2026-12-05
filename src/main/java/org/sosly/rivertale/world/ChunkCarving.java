package org.sosly.rivertale.world;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import org.sosly.rivertale.terrain.CarveProposal;

final class ChunkCarving {
    private static final int MAX_SEAL_DEPTH = 8;

    private ChunkCarving() {}

    static void apply(ChunkAccess chunk, ChunkPos pos, List<CarveProposal> proposals, BlockState ground) {
        double[][] weightedHeights = new double[16][16];
        double[][] weights = new double[16][16];
        double[] ceilings = null;
        double[] banks = null;
        List<CarveProposal> faces = new ArrayList<>();
        for (CarveProposal proposal : proposals) {
            int x = proposal.x() - pos.getMinBlockX();
            int z = proposal.z() - pos.getMinBlockZ();
            if (x < 0 || x >= 16 || z < 0 || z >= 16 || proposal.influence() <= 0) {
                continue;
            }
            if (proposal.face() != null) {
                faces.add(proposal);
                continue;
            }
            int index = x * 16 + z;
            if (proposal.bank() != null) {
                int original = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                double target = proposal.bank().targetY(original);
                if (Math.round(target) < original) {
                    if (banks == null) {
                        banks = emptyTargets();
                    }
                    banks[index] = Math.min(banks[index], target);
                }
                continue;
            }
            if (proposal.bedCeiling()) {
                if (ceilings == null) {
                    ceilings = emptyTargets();
                }
                ceilings[index] = Math.min(ceilings[index], proposal.bedY());
                continue;
            }
            double influence = proposal.influence();
            double weight = influence * influence * influence;
            weightedHeights[x][z] += proposal.bedY() * weight;
            weights[x][z] += weight;
        }
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                double bed = weights[x][z] > 0 ? weightedHeights[x][z] / weights[x][z] : Double.POSITIVE_INFINITY;
                if (ceilings != null) {
                    bed = Math.min(bed, ceilings[x * 16 + z]);
                }
                if (Double.isFinite(bed)) {
                    carveBed(chunk, x, z, (int) Math.round(bed), ground);
                } else if (banks != null && Double.isFinite(banks[x * 16 + z])) {
                    cutColumn(chunk, x, z, (int) Math.round(banks[x * 16 + z]));
                }
            }
        }
        for (CarveProposal proposal : faces) {
            CarveProposal.FaceCut face = proposal.face();
            int x = proposal.x() - pos.getMinBlockX();
            int z = proposal.z() - pos.getMinBlockZ();
            clear(chunk, x, z, face.minY(), face.maxY());
        }
    }

    private static double[] emptyTargets() {
        double[] heights = new double[256];
        Arrays.fill(heights, Double.POSITIVE_INFINITY);
        return heights;
    }

    private static void carveBed(ChunkAccess chunk, int x, int z, int bedY, BlockState ground) {
        int originalGround = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
        cutColumn(chunk, x, z, bedY);
        if (bedY <= originalGround && bedY >= chunk.getMinBuildHeight()) {
            sealBed(chunk, x, z, bedY, ground);
        }
    }

    private static void sealBed(ChunkAccess chunk, int x, int z, int bedY, BlockState ground) {
        int bottom = Math.max(chunk.getMinBuildHeight(), bedY - MAX_SEAL_DEPTH + 1);
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        Heightmap floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        for (int y = bedY; y >= bottom; y--) {
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            BlockState state = section.getBlockState(x, y & 15, z);
            if (!state.isAir() && state.getFluidState().isEmpty()) {
                return;
            }
            section.setBlockState(x, y & 15, z, ground, false);
            surface.update(x, y, z, ground);
            floor.update(x, y, z, ground);
        }
    }

    private static void cutColumn(ChunkAccess chunk, int x, int z, int bedY) {
        int surfaceY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        clear(chunk, x, z, bedY + 1, surfaceY);
    }

    private static void clear(ChunkAccess chunk, int x, int z, int minY, int maxY) {
        int startY = Math.max(minY, chunk.getMinBuildHeight());
        int endY = Math.min(maxY, chunk.getMaxBuildHeight() - 1);
        if (endY < startY) {
            return;
        }
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        Heightmap floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int y = startY; y <= endY; y++) {
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            if (section.getBlockState(x, y & 15, z).isAir()) {
                continue;
            }
            // Noise generation already owns the section locks.
            section.setBlockState(x, y & 15, z, air, false);
            surface.update(x, y, z, air);
            floor.update(x, y, z, air);
        }
    }
}
