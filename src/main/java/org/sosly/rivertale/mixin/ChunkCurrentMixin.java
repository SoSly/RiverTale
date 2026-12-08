package org.sosly.rivertale.mixin;

import javax.annotation.Nullable;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.sosly.rivertale.world.CaveBankTerrain;
import org.sosly.rivertale.world.RiverCurrentStorage;
import org.sosly.rivertale.world.RiverCurrents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ChunkAccess.class)
public abstract class ChunkCurrentMixin implements RiverCurrentStorage, CaveBankTerrain.Storage {
    @Unique
    @Nullable
    private volatile CaveBankTerrain rivertaleCaveBankTerrain;

    @Override
    @Nullable
    public CaveBankTerrain rivertaleGetCaveBankTerrain() {
        return rivertaleCaveBankTerrain;
    }

    @Override
    public void rivertaleSetCaveBankTerrain(@Nullable CaveBankTerrain terrain) {
        rivertaleCaveBankTerrain = terrain;
    }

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
