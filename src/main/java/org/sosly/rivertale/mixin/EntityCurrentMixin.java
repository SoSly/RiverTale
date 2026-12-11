package org.sosly.rivertale.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.physics.RiverAdvection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Entity.class)
public abstract class EntityCurrentMixin {
    @Unique
    private long rivertaleLastDrift = Long.MIN_VALUE;

    @Redirect(method = "updateFluidHeightAndDoFluidPushing()V", remap = false,
        at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/level/material/FluidState;"
            + "getFlow(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 rivertaleSkipVanillaPush(FluidState fluid, BlockGetter world, BlockPos pos) {
        Entity entity = (Entity) (Object) this;
        if (RiverAdvection.carries(entity) && RiverAdvection.velocity(world, pos, fluid) != null) {
            return Vec3.ZERO;
        }
        return fluid.getFlow(world, pos);
    }

    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Vec3 rivertaleMoveWithWater(Vec3 movement, MoverType type, Vec3 original) {
        Entity entity = (Entity) (Object) this;
        if (type != MoverType.SELF || !RiverAdvection.carries(entity)) {
            return movement;
        }
        long tick = entity.level().getGameTime();
        if (rivertaleLastDrift == tick) {
            return movement;
        }
        Vec3 water = RiverAdvection.drift(entity);
        if (water.lengthSqr() == 0) {
            return movement;
        }
        rivertaleLastDrift = tick;
        return movement.add(water);
    }
}
