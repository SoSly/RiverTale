package org.sosly.rivertale.mixin;

import net.minecraft.world.level.chunk.ChunkAccess;
import org.sosly.rivertale.world.RiverCurrentStorage;
import org.sosly.rivertale.world.RiverCurrents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ChunkAccess.class)
public abstract class ChunkCurrentMixin implements RiverCurrentStorage {
    @Unique
    private volatile RiverCurrents rivertaleCurrents = RiverCurrents.EMPTY;

    @Override
    public RiverCurrents rivertaleGetCurrents() {
        return rivertaleCurrents;
    }

    @Override
    public void rivertaleSetCurrents(RiverCurrents currents) {
        rivertaleCurrents = currents;
    }
}
