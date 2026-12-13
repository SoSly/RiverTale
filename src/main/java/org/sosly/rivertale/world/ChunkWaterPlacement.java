package org.sosly.rivertale.world;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.Arrays;
import java.util.BitSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import org.sosly.rivertale.terrain.CarveProposal.SurfaceFlow;
import org.sosly.rivertale.terrain.CarveProposal.WaterFill;

final class ChunkWaterPlacement {
    private final ChunkAccess chunk;
    private final WaterFill[] fills = new WaterFill[256];
    private final double[] influences = new double[256];
    private final int[] floors = new int[256];
    private final RiverCurrents.Builder currents = new RiverCurrents.Builder();
    private final SurfaceTapers.Builder tapers = new SurfaceTapers.Builder();
    private final RiverAudioData.Builder audio = new RiverAudioData.Builder();
    @Nullable
    private final SurfaceRiverChannels channels;
    private final BitSet tunnels = new BitSet();
    private final IntArrayList tunnelColumns = new IntArrayList();
    @Nullable
    private boolean[] flooded;

    ChunkWaterPlacement(ChunkAccess chunk) {
        this(chunk, null);
    }

    ChunkWaterPlacement(ChunkAccess chunk, @Nullable SurfaceRiverChannels channels) {
        this.chunk = chunk;
        this.channels = channels;
        Arrays.fill(floors, chunk.getMinBuildHeight() - 1);
    }

    void propose(int index, WaterFill fill, double influence) {
        WaterFill existing = fills[index];
        if (existing == null || preferred(fill, influence, existing, influences[index])) {
            fills[index] = fill;
            influences[index] = influence;
        }
    }

    void proposeBowl(int index, WaterFill fill, double influence) {
        if (floors[index] < fill.topY()) {
            propose(index, fill, influence);
        }
    }

    private boolean preferred(WaterFill candidate, double influence, WaterFill existing, double existingInfluence) {
        boolean still = candidate.current() == RiverCurrents.STILL;
        boolean existingStill = existing.current() == RiverCurrents.STILL;
        if (still != existingStill) {
            return still;
        }
        if (candidate.topY() != existing.topY()) {
            return candidate.topY() < existing.topY();
        }
        if (influence != existingInfluence) {
            return influence > existingInfluence;
        }
        if (candidate.surfaceLowering() != existing.surfaceLowering()) {
            return candidate.surfaceLowering() > existing.surfaceLowering();
        }
        return candidate.current() < existing.current();
    }

    void setFloor(int index, int y) {
        floors[index] = y;
    }

    void markTunnel(int index) {
        tunnels.set(index);
    }

    int[] tunnelColumns() {
        return tunnelColumns.toIntArray();
    }

    void setFloodFloors(boolean[] flooded) {
        this.flooded = flooded;
        for (int index = 0; index < flooded.length; index++) {
            if (flooded[index]) {
                floors[index] = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, index / 16, index % 16);
            }
        }
    }

    void fillBeds(@Nullable RiverBiomePainting painting, @Nullable RiverCarverProtection.Builder protection) {
        for (int index = 0; index < fills.length; index++) {
            WaterFill fill = fills[index];
            if (fill == null || floors[index] < chunk.getMinBuildHeight() || floors[index] >= fill.topY()) {
                continue;
            }
            int x = index / 16;
            int z = index % 16;
            int top = fill(x, z, floors[index] + 1, fill.topY(), fill);
            if (channels != null) {
                if (!tunnels.get(index) && !fill.lakeBowl() && (flooded == null || !flooded[index])) {
                    recordChannel(x, z, floors[index], fill.topY());
                }
                continue;
            }
            if (top <= floors[index]) {
                continue;
            }
            SurfaceFlow surfaceFlow = fill.surfaceFlow();
            if (surfaceFlow != null) {
                audio.addChannel(x, top, z, surfaceFlow.rate(), surfaceFlow.rapids());
            }
            if (tunnels.get(index) && !fill.lakeBowl() && (flooded == null || !flooded[index])) {
                tunnelColumns.add(index);
                tunnelColumns.add(floors[index]);
                tunnelColumns.add(top);
            }
            if (protection != null) {
                protection.addFloor(x, floors[index], z);
            }
            if (painting != null) {
                painting.paintWater(x, z, floors[index], top);
            }
            if (isFloodEdge(index, x, z)) {
                chunk.markPosForPostprocessing(chunk.getPos().getBlockAt(x, top, z));
            }
        }
    }

    private boolean isFloodEdge(int index, int x, int z) {
        return flooded != null && flooded[index] && (x == 0 || x == 15 || z == 0 || z == 15
            || !flooded[index - 16] || !flooded[index + 16] || !flooded[index - 1] || !flooded[index + 1]);
    }

    int fill(int x, int z, int from, int to, WaterFill fill) {
        int lowering = fill.surfaceLowering();
        int min = Math.max(from, chunk.getMinBuildHeight());
        int max = Math.min(to, chunk.getMaxBuildHeight() - 1);
        if (min > max) {
            return min - 1;
        }
        BlockState source = Blocks.WATER.defaultBlockState();
        BlockState surfaceWater = lowering > 0 ? TaperedWater.block(lowering) : source;
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        int top = min - 1;
        for (int y = min; y <= max; y++) {
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            if (!section.getBlockState(x, y & 15, z).isAir()) {
                continue;
            }
            BlockState water = y == to ? surfaceWater : source;
            section.setBlockState(x, y & 15, z, water, false);
            surface.update(x, y, z, water);
            if (channels == null) {
                double speed = fill.speed() == null ? Double.NaN : fill.speed().at(y, min, max);
                currents.add(x, y, z, fill.current(), speed);
                if (y == to && lowering > 0) {
                    tapers.add(x, y, z, lowering);
                }
            }
            top = y;
        }
        return top;
    }

    void recordChannel(int x, int z, int bed, int waterTop) {
        if (channels == null) {
            return;
        }
        int minY = chunk.getMinBuildHeight();
        int bottom = Math.max(bed + 1, minY);
        int top = Math.min(waterTop, chunk.getMaxBuildHeight() - 1);
        for (int y = top; y >= bottom; y--) {
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            if (section.getBlockState(x, y & 15, z).is(Blocks.WATER)) {
                channels.add(x, z, Math.max(bed, minY));
                return;
            }
        }
    }

    void addImpact(BlockPos impact) {
        audio.addImpact(impact);
    }

    RiverChunkData data() {
        return new RiverChunkData(currents.build(), tapers.build(), audio.build());
    }
}
