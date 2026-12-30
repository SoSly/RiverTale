package org.sosly.rivertale.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.physics.RiverAdvection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Entity.class)
public abstract class FluidPushMixin {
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
}
