package org.sosly.rivertale.world;

import net.minecraft.core.BlockPos;

public interface RiverCurrentView {
    RiverCurrents rivertaleWaterAt(BlockPos pos);
}
