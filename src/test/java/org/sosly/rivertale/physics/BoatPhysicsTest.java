package org.sosly.rivertale.physics;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BoatPhysicsTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void aBoatComingFromBelowFloatsTowardTheTaperWithoutBeingMarkedSubmerged() {
        Boat boat = mock(Boat.class);
        Level level = mock(Level.class);
        when(boat.getBoundingBox()).thenReturn(new AABB(0, 79.9, 0, 0.9, 80.46, 0.9));
        when(boat.level()).thenReturn(level);
        FluidState support = mock(FluidState.class);
        when(support.is(FluidTags.WATER)).thenReturn(true);
        when(support.isSource()).thenReturn(true);
        when(support.getHeight(eq(level), any(BlockPos.class))).thenReturn(1.0F);
        FluidState taper = mock(FluidState.class);
        when(taper.is(FluidTags.WATER)).thenReturn(true);
        when(taper.getHeight(eq(level), any(BlockPos.class))).thenReturn(Fluids.FLOWING_WATER.getFlowing(4, false).getOwnHeight());
        when(level.getFluidState(any(BlockPos.class))).thenAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            return switch (pos.getY()) {
                case 79 -> support;
                case 80 -> taper;
                default -> Fluids.EMPTY.defaultFluidState();
            };
        });

        BoatPhysics.WaterCheckResult water = BoatPhysics.checkInWater(boat);
        assertTrue(water.inWater());
        assertEquals(80 + 4.0 / 9, water.waterLevel(), 1e-5);
        assertNull(BoatPhysics.checkUnderwater(boat));

        when(level.getFluidState(new BlockPos(0, 80, 0))).thenReturn(support);
        assertEquals(Boat.Status.UNDER_WATER, BoatPhysics.checkUnderwater(boat));
    }
}
