package org.sosly.rivertale.world;

import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

final class TaperedWater {
    private static final int SOURCE_AMOUNT = 8;
    private static final int MAX_LOWERING = 8;
    private static final int MAX_FLOW_LEVEL = 4;

    private TaperedWater() {}

    static BlockState block(int lowering) {
        return Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, flowLevel(lowering));
    }

    static boolean matches(FluidState fluid, int lowering) {
        return lowering > 0 && lowering <= MAX_LOWERING && fluid.getType() == Fluids.FLOWING_WATER
            && !fluid.getValue(FlowingFluid.FALLING) && fluid.getAmount() == SOURCE_AMOUNT - flowLevel(lowering);
    }

    private static int flowLevel(int lowering) {
        return Mth.clamp(Math.round(lowering * 9 / 16.0F), 0, MAX_FLOW_LEVEL);
    }
}
