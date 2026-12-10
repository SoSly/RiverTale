package org.sosly.rivertale.lithosphere;

import java.util.Optional;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import org.sosly.rivertale.core.Boundary;

final class LithosphereShore {
    private final int sea;

    LithosphereShore(int sea) {
        this.sea = sea;
    }

    Optional<BlockPos> find(Boundary shore, IntBinaryOperator estimate) {
        BlockPos from = shore.land().getMiddleBlockPosition(sea);
        // The middle chunk's sample is among those that actually qualified the water cell.
        BlockPos to = new ChunkPos(shore.water().getMiddleBlockPosition(sea)).getMiddleBlockPosition(sea);
        int steps = Math.max(1, Math.max(Math.abs(from.getX() - to.getX()), Math.abs(from.getZ() - to.getZ())) / 4);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            int x = Mth.floor(Mth.lerp(t, from.getX(), to.getX()));
            int z = Mth.floor(Mth.lerp(t, from.getZ(), to.getZ()));
            if (estimate.applyAsInt(x, z) < sea - 1) {
                return Optional.of(new BlockPos(x, sea - 1, z));
            }
        }
        return Optional.empty();
    }
}
