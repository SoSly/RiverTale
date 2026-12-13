package org.sosly.rivertale.world;

import com.mojang.serialization.Dynamic;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.WorldData;
import org.sosly.rivertale.config.GridSettings;

public interface RiverWorldGrid {
    String TAG = "rivertale_grid";

    void rivertaleOpen(GridSettings configured);

    @Nullable
    GridSettings rivertaleGrid();

    @Nullable
    static GridSettings get(WorldData data) {
        return data instanceof RiverWorldGrid world ? world.rivertaleGrid() : null;
    }

    static boolean activates(ServerLevel level) {
        return level.dimension().equals(Level.OVERWORLD) && get(level.getServer().getWorldData()) != null;
    }

    @Nullable
    static GridSettings read(Dynamic<?> data) {
        var tag = data.get(TAG);
        if (tag.result().isEmpty()) {
            return null;
        }
        return new GridSettings(tag.get("cellSize").asInt(0), tag.get("regionSize").asInt(0));
    }

    static void write(CompoundTag data, GridSettings grid) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("cellSize", grid.cellSize());
        tag.putInt("regionSize", grid.regionSize());
        data.put(TAG, tag);
    }
}
