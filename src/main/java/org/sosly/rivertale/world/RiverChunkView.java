package org.sosly.rivertale.world;

import net.minecraft.core.BlockPos;

public interface RiverChunkView {
    RiverChunkData rivertaleWaterAt(BlockPos pos);
}
