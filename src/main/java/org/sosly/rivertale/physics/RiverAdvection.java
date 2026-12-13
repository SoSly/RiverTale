package org.sosly.rivertale.physics;

import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.world.RiverChunkData;
import org.sosly.rivertale.world.RiverChunkStorage;

public final class RiverAdvection {
    private static final double FLOATING_CONTACT = 0.125;

    private RiverAdvection() {}

    public static boolean carries(Entity entity) {
        if (entity.noPhysics || entity.isPassenger()) {
            return false;
        }
        if (entity instanceof Player player) {
            return !player.getAbilities().flying;
        }
        return entity instanceof ItemEntity || entity instanceof Boat;
    }

    @Nullable
    public static Vec3 velocity(BlockGetter world, BlockPos pos, FluidState fluid) {
        if (!isWater(fluid)) {
            return null;
        }
        RiverChunkData water = RiverChunkStorage.waterAt(world, pos);
        return fluid.isSource() || water.tapers().matches(pos, fluid) ? water.currents().velocityAt(pos) : null;
    }

    public static Vec3 drift(Entity entity) {
        AABB bounds = entity.getBoundingBox().deflate(0.001);
        if (entity instanceof Boat || entity instanceof ItemEntity) {
            bounds = bounds.expandTowards(0, -FLOATING_CONTACT, 0);
        }
        return average(bounds, pos -> contact(entity.level(), pos));
    }

    private static boolean isWater(FluidState fluid) {
        return fluid.getType() == Fluids.WATER || fluid.getType() == Fluids.FLOWING_WATER;
    }

    @Nullable
    private static Contact contact(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return null;
        }
        FluidState fluid = level.getFluidState(pos);
        if (!isWater(fluid)) {
            return null;
        }
        double surface = pos.getY() + fluid.getHeight(level, pos);
        Vec3 speed = velocity(level, pos, fluid);
        return new Contact(surface, speed == null ? Vec3.ZERO : speed);
    }

    static Vec3 average(AABB bounds, Function<BlockPos, Contact> contacts) {
        double total = 0;
        double dx = 0;
        double dy = 0;
        double dz = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = Mth.floor(bounds.minX); x < Mth.ceil(bounds.maxX); x++) {
            double width = overlap(bounds.minX, bounds.maxX, x, x + 1);
            for (int z = Mth.floor(bounds.minZ); z < Mth.ceil(bounds.maxZ); z++) {
                double breadth = overlap(bounds.minZ, bounds.maxZ, z, z + 1);
                for (int y = Mth.floor(bounds.minY); y < Mth.ceil(bounds.maxY); y++) {
                    Contact water = contacts.apply(pos.set(x, y, z));
                    if (water == null) {
                        continue;
                    }
                    double wet = width * breadth * overlap(bounds.minY, bounds.maxY, y, water.surface());
                    dx += wet * water.velocity().x;
                    dy += wet * water.velocity().y;
                    dz += wet * water.velocity().z;
                    total += wet;
                }
            }
        }
        return total > 0 ? new Vec3(dx / total, dy / total, dz / total) : Vec3.ZERO;
    }

    private static double overlap(double from, double to, double low, double high) {
        return Math.max(0, Math.min(to, high) - Math.max(from, low));
    }

    record Contact(double surface, Vec3 velocity) {}
}
