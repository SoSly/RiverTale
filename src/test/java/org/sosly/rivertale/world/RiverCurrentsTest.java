package org.sosly.rivertale.world;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RiverCurrentsTest {
    @Test
    void velocityRoundTripsAlongsideDirectionTapersAndLegacyWater() {
        BlockPos slow = new BlockPos(3, -5, 2);
        BlockPos fast = new BlockPos(3, 5, 2);
        BlockPos still = new BlockPos(4, 5, 2);
        BlockPos legacy = new BlockPos(5, 5, 2);
        Vec3 east = new Vec3(1, 0, 0);
        int heading = RiverCurrents.heading(east);
        var builder = new RiverCurrents.Builder();
        builder.add(fast.getX(), fast.getY(), fast.getZ(), heading, 0.08);
        builder.add(slow.getX(), slow.getY(), slow.getZ(), heading, 0.02);
        builder.add(still.getX(), still.getY(), still.getZ(), RiverCurrents.STILL);
        builder.add(legacy.getX(), legacy.getY(), legacy.getZ(), heading);
        builder.lowerSurface(fast.getX(), fast.getY(), fast.getZ(), 4);
        CompoundTag saved = new CompoundTag();
        builder.build().write(saved);
        RiverCurrents currents = RiverCurrents.read(saved);

        assertEquals(east, currents.at(slow));
        assertEquals(0.02, currents.velocityAt(slow).x, 1e-8);
        assertEquals(0.08, currents.velocityAt(fast).x, 1e-8);
        assertEquals(Vec3.ZERO, currents.velocityAt(still));
        assertEquals(east, currents.at(legacy));
        assertNull(currents.velocityAt(legacy));
        assertNull(currents.velocityAt(legacy.above()));
        assertEquals(1, saved.getIntArray("rivertale:surface_tapers").length);

        saved.remove("rivertale:current_speeds");
        RiverCurrents old = RiverCurrents.read(saved);
        assertEquals(east, old.at(fast));
        assertNull(old.velocityAt(fast));
    }
}
