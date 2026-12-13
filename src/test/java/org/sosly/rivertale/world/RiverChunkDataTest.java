package org.sosly.rivertale.world;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiverChunkDataTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void readsAndRewritesTheFlatLegacyPayload() {
        ChunkPos chunk = new ChunkPos(-2, 3);
        BlockPos current = chunk.getBlockAt(3, -5, 2);
        BlockPos taper = chunk.getBlockAt(5, 5, 4);
        BlockPos impact = chunk.getBlockAt(15, -42, 4);
        CompoundTag legacy = new CompoundTag();
        legacy.putIntArray("rivertale:currents", new int[]{(((-5 << 8) | 0x32) << 7) | 1});
        legacy.putIntArray("rivertale:current_speeds", new int[]{Float.floatToIntBits(0.25f)});
        legacy.putIntArray("rivertale:surface_tapers", new int[]{(((5 << 8) | 0x54) << 4) | 8});
        legacy.putIntArray("rivertale:sound_sources", new int[]{(((-42 << 8) | 0xf4) << 10) | 0x200});
        legacy.putIntArray("WORLD_SURFACE", new int[]{1, 2, 3});

        RiverChunkData data = RiverChunkData.read(legacy);
        assertEquals(new Vec3(0.25, 0, 0), data.currents().velocityAt(current));
        assertNull(data.currents().velocityAt(taper));
        assertTrue(data.tapers().matches(taper, Fluids.FLOWING_WATER.getFlowing(4, false)));
        assertFalse(data.tapers().matches(current, Fluids.FLOWING_WATER.getFlowing(4, false)));
        assertEquals(Map.of(impact, new Sample(RiverAudioData.Kind.WATERFALL, 0)), samples(data, chunk));

        CompoundTag rewritten = new CompoundTag();
        rewritten.putIntArray("WORLD_SURFACE", new int[]{1, 2, 3});
        data.write(rewritten);
        assertEquals(legacy, rewritten);
    }

    @Test
    void roundTripsAudioSamplesWithoutCurrentOrTaperEntries() {
        ChunkPos chunk = new ChunkPos(-2, 3);
        BlockPos stream = chunk.getBlockAt(0, -24, 10);
        BlockPos rapid = chunk.getBlockAt(2, 7, 2);
        BlockPos impact = chunk.getBlockAt(15, -42, 4);
        var builder = new RiverAudioData.Builder();
        builder.addChannel(stream.getX(), stream.getY(), stream.getZ(), 0.25, false);
        builder.addChannel(rapid.getX(), rapid.getY(), rapid.getZ(), 1.5, true);
        builder.addImpact(impact);
        CompoundTag saved = new CompoundTag();
        new RiverChunkData(RiverCurrents.EMPTY, SurfaceTapers.EMPTY, builder.build()).write(saved);

        assertEquals(1, saved.size());
        assertArrayEquals(new int[]{(((-24 << 8) | 0x0a) << 10) | 16, (((7 << 8) | 0x22) << 10) | 0x160,
            (((-42 << 8) | 0xf4) << 10) | 0x200}, saved.getIntArray("rivertale:sound_sources"));
        RiverChunkData loaded = RiverChunkData.read(saved);
        assertEquals(Map.of(stream, new Sample(RiverAudioData.Kind.CHANNEL, 0.25),
            rapid, new Sample(RiverAudioData.Kind.RAPIDS, 1.5), impact, new Sample(RiverAudioData.Kind.WATERFALL, 0)), samples(loaded, chunk));
        assertSame(RiverCurrents.EMPTY, loaded.currents());
        assertSame(SurfaceTapers.EMPTY, loaded.tapers());
    }

    @Test
    void roundTripsNewTapersWithoutCurrentOrAudioEntries() {
        BlockPos taper = new BlockPos(-27, 5, 52);
        SurfaceTapers.Builder builder = new SurfaceTapers.Builder();
        builder.add(taper.getX(), taper.getY(), taper.getZ(), 8);
        CompoundTag saved = new CompoundTag();
        new RiverChunkData(RiverCurrents.EMPTY, builder.build(), RiverAudioData.EMPTY).write(saved);

        assertEquals(1, saved.size());
        assertArrayEquals(new int[]{(((5 << 8) | 0x54) << 4) | 8}, saved.getIntArray("rivertale:surface_tapers"));
        RiverChunkData loaded = RiverChunkData.read(saved);
        assertTrue(loaded.tapers().matches(taper, Fluids.FLOWING_WATER.getFlowing(4, false)));
        assertSame(RiverCurrents.EMPTY, loaded.currents());
        assertSame(RiverAudioData.EMPTY, loaded.audio());
    }

    private static Map<BlockPos, Sample> samples(RiverChunkData data, ChunkPos chunk) {
        Map<BlockPos, Sample> samples = new HashMap<>();
        data.audio().forEach(chunk, (x, y, z, kind, flow) -> samples.put(new BlockPos(x, y, z), new Sample(kind, flow)));
        return samples;
    }

    private record Sample(RiverAudioData.Kind kind, double flow) {}
}
