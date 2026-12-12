package org.sosly.rivertale.world;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.sosly.rivertale.terrain.CarveProposal;

final class SurfaceRiverChannels {
    private static final SurfaceRiverChannels EMPTY = new SurfaceRiverChannels();

    private final BitSet channels = new BitSet(256);
    private final int[] beds = new int[256];

    static SurfaceRiverChannels sample(ChunkPos pos, BitSet footprint, List<CarveProposal> proposals,
                                       Supplier<ProtoChunk> scratch, Function<BlockPos, NoiseColumn> noise, BlockState ground) {
        BitSet wet = new BitSet(256);
        for (CarveProposal proposal : proposals) {
            int index = index(pos, proposal);
            if (index >= 0 && footprint.get(index) && channelWater(proposal)) {
                wet.set(index);
            }
        }
        if (wet.isEmpty()) {
            return EMPTY;
        }

        List<CarveProposal> local = new ArrayList<>();
        for (CarveProposal proposal : proposals) {
            int index = index(pos, proposal);
            if (index >= 0 && wet.get(index)) {
                local.add(proposal);
            }
        }
        ProtoChunk chunk = scratch.get();
        for (int index = wet.nextSetBit(0); index >= 0; index = wet.nextSetBit(index + 1)) {
            seedColumn(chunk, pos.getBlockAt(index / 16, 0, index % 16), noise);
        }
        SurfaceRiverChannels result = new SurfaceRiverChannels();
        ChunkCarving.previewSurfaceChannels(chunk, local, ground, result);
        return result;
    }

    private static boolean channelWater(CarveProposal proposal) {
        return proposal.influence() > 0 && proposal.water() != null && !proposal.water().lakeBowl()
            && (proposal.face() != null || Double.isFinite(proposal.bedY()));
    }

    private static int index(ChunkPos pos, CarveProposal proposal) {
        int x = proposal.x() - pos.getMinBlockX();
        int z = proposal.z() - pos.getMinBlockZ();
        return x >= 0 && x < 16 && z >= 0 && z < 16 ? x * 16 + z : -1;
    }

    private static void seedColumn(ProtoChunk chunk, BlockPos column, Function<BlockPos, NoiseColumn> noise) {
        NoiseColumn base = noise.apply(column);
        if (base == null) {
            return;
        }
        BlockPos.MutableBlockPos block = column.mutable();
        for (int y = chunk.getMinBuildHeight(); y < chunk.getMaxBuildHeight(); y++) {
            BlockState state = base.getBlock(y);
            if (state != null && !state.isAir()) {
                chunk.setBlockState(block.setY(y), state, false);
            }
        }
    }

    void add(int x, int z, int bed) {
        int index = x * 16 + z;
        beds[index] = channels.get(index) ? Math.min(beds[index], bed) : bed;
        channels.set(index);
    }

    boolean overlaps(ChunkPos pos, BoundingBox box, int top) {
        for (int index = channels.nextSetBit(0); index >= 0; index = channels.nextSetBit(index + 1)) {
            int x = pos.getBlockX(index / 16);
            int z = pos.getBlockZ(index % 16);
            if (top >= beds[index] && box.intersects(x, z, x, z)) {
                return true;
            }
        }
        return false;
    }
}
