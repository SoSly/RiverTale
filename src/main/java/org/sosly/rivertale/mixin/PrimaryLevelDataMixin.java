package org.sosly.rivertale.mixin;

import com.mojang.datafixers.DataFixer;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.Lifecycle;
import javax.annotation.Nullable;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.LevelVersion;
import net.minecraft.world.level.storage.PrimaryLevelData;
import org.sosly.rivertale.config.GridSettings;
import org.sosly.rivertale.world.RiverWorldGrid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PrimaryLevelData.class)
public abstract class PrimaryLevelDataMixin implements RiverWorldGrid {
    @Unique
    private boolean rivertaleLoaded;
    @Unique
    @Nullable
    private GridSettings rivertaleGrid;

    @Inject(method = "parse", at = @At("RETURN"))
    private static void rivertaleReadGrid(Dynamic<?> data, DataFixer fixer, int version, @Nullable CompoundTag player,
                                          LevelSettings settings, LevelVersion levelVersion,
                                          PrimaryLevelData.SpecialWorldProperty worldProperty, WorldOptions options,
                                          Lifecycle lifecycle, CallbackInfoReturnable<PrimaryLevelData> callback) {
        PrimaryLevelDataMixin world = (PrimaryLevelDataMixin) (Object) callback.getReturnValue();
        world.rivertaleLoaded = true;
        world.rivertaleGrid = RiverWorldGrid.read(data);
    }

    @Inject(method = "createTag", at = @At("RETURN"))
    private void rivertaleWriteGrid(RegistryAccess registries, @Nullable CompoundTag player,
                                     CallbackInfoReturnable<CompoundTag> callback) {
        if (rivertaleGrid != null) {
            RiverWorldGrid.write(callback.getReturnValue(), rivertaleGrid);
        }
    }

    @Override
    public void rivertaleOpen(GridSettings configured) {
        if (!rivertaleLoaded && rivertaleGrid == null) {
            rivertaleGrid = configured;
        }
    }

    @Override
    @Nullable
    public GridSettings rivertaleGrid() {
        return rivertaleGrid;
    }
}
