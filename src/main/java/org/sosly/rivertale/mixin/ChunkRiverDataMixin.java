package org.sosly.rivertale.mixin;

import javax.annotation.Nullable;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.sosly.rivertale.world.CaveBankTerrain;
import org.sosly.rivertale.world.LushCaveFootprint;
import org.sosly.rivertale.world.RiverChunkData;
import org.sosly.rivertale.world.RiverChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ChunkAccess.class)
public abstract class ChunkRiverDataMixin implements RiverChunkStorage, CaveBankTerrain.Storage, LushCaveFootprint.Storage {
    @Unique
    @Nullable
    private volatile LushCaveFootprint rivertaleLushCave;

    @Override
    @Nullable
    public LushCaveFootprint rivertaleGetLushCave() {
        return rivertaleLushCave;
    }

    @Override
    public void rivertaleSetLushCave(@Nullable LushCaveFootprint cave) {
        rivertaleLushCave = cave;
    }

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
    private volatile RiverChunkData rivertaleRiverData = RiverChunkData.EMPTY;

    @Override
    public RiverChunkData rivertaleGetRiverData() {
        return rivertaleRiverData;
    }

    @Override
    public void rivertaleSetRiverData(RiverChunkData data) {
        rivertaleRiverData = data;
    }
}
