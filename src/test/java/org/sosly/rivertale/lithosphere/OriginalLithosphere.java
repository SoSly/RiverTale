package org.sosly.rivertale.lithosphere;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.DensityFunction;

/** Rebind the pack's original inputs for same-seed A/B checks; do not copy the pack into the test fixtures. */
final class OriginalLithosphere {
    private final ServerLevel level;
    private final Map<String, JsonElement> inputs = new HashMap<>();

    OriginalLithosphere(ServerLevel level) {
        this.level = level;
    }

    DensityFunction field(String name) throws IOException {
        JsonElement field = original("lithosphere:" + name);
        DensityFunction function = DensityFunction.DIRECT_CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, level.registryAccess()), field)
            .result().orElseThrow();
        return function.mapAll(LithosphereTerrain.seed(level.getChunkSource().randomState()));
    }

    private JsonElement original(String id) throws IOException {
        JsonElement cached = inputs.get(id);
        if (cached != null) {
            return cached;
        }
        ResourceLocation key = ResourceLocation.parse(id);
        ResourceLocation file = key.withPath("worldgen/density_function/" + key.getPath() + ".json");
        try (Reader reader = level.getServer().getResourceManager().getResourceOrThrow(file).openAsReader()) {
            JsonElement graph = JsonParser.parseReader(reader);
            expand(graph);
            inputs.put(id, graph);
            return graph;
        }
    }

    private void expand(JsonElement element) throws IOException {
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                expand(child);
            }
        } else if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            for (var entry : object.entrySet()) {
                JsonElement value = entry.getValue();
                if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() && value.getAsString().startsWith("lithosphere:")
                    && !entry.getKey().equals("noise")) {
                    entry.setValue(original(value.getAsString()));
                } else {
                    expand(value);
                }
            }
        }
    }
}
