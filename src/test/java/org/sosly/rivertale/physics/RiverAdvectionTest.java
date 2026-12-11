package org.sosly.rivertale.physics;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RiverAdvectionTest {
    @Test
    void passiveDriftPreservesPhysicalSpeedAndBlendsAcrossAChunkEdge() {
        AABB crossing = new AABB(15.5, 80, 0, 16.5, 81, 1);
        Vec3 water = RiverAdvection.average(crossing, pos -> new RiverAdvection.Contact(81,
            new Vec3(pos.getX() < 16 ? 0.04 : 0.06, 0, 0)));
        assertEquals(0.05, water.x, 1e-9);
        Vec3 paddling = new Vec3(0.1, 0, 0.1);
        Vec3 movement = paddling.add(water);
        assertEquals(0.15, movement.x, 1e-9);
        assertEquals(paddling.z, movement.z);
    }

    @Test
    void dryAndStillWaterDoNotMoveAnEntity() {
        AABB above = new AABB(0, 81.01, 0, 1, 82, 1);
        assertEquals(Vec3.ZERO, RiverAdvection.average(above, pos -> new RiverAdvection.Contact(81, new Vec3(0.05, 0, 0))));
        AABB within = above.move(0, -1, 0);
        assertEquals(Vec3.ZERO, RiverAdvection.average(within, pos -> new RiverAdvection.Contact(81, Vec3.ZERO)));
        assertEquals(Vec3.ZERO, RiverAdvection.average(within, pos -> null));
    }
}
