package org.sosly.rivertale.lithosphere;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.sosly.rivertale.RiverTale;

/** Edits only Lithosphere's surface channel inputs, before the density registry resolves references. */
public final class SurfaceChannels {
    private static final ResourceLocation TERRAIN = file("topography_rivers");
    private static final ResourceLocation MASK = file("river_mask");
    private static final JsonPrimitive VALLEYS = new JsonPrimitive("lithosphere:river_valleys");

    private SurfaceChannels() {}

    private static ResourceLocation file(String name) {
        return new ResourceLocation("lithosphere", "worldgen/density_function/" + name + ".json");
    }

    public static Map<ResourceLocation, Resource> suppress(Map<ResourceLocation, Resource> resources) {
        Resource terrain = resources.get(TERRAIN);
        if (terrain == null || !resources.containsKey(MASK)) {
            return resources;
        }
        try (Reader reader = terrain.openAsReader()) {
            JsonElement land = removeValleyCap(JsonParser.parseReader(reader));
            if (land == null) {
                RiverTale.LOGGER.warn("Unrecognized Lithosphere topography in {}; leaving native channels alone", terrain.sourcePackId());
                return resources;
            }
            Map<ResourceLocation, Resource> edited = new LinkedHashMap<>(resources);
            edited.put(TERRAIN, replace(terrain, land));
            edited.put(MASK, replace(resources.get(MASK), new JsonPrimitive(1)));
            return edited;
        } catch (IOException | JsonParseException failure) {
            RiverTale.LOGGER.warn("Could not read {}; deferring to the registry loader", TERRAIN, failure);
            return resources;
        }
    }

    private static Resource replace(Resource original, JsonElement value) {
        byte[] bytes = value.toString().getBytes(StandardCharsets.UTF_8);
        return new Resource(original.source(), () -> new ByteArrayInputStream(bytes), original::metadata);
    }

    @Nullable
    private static JsonElement removeValleyCap(@Nullable JsonElement element) {
        if (element == null || !element.isJsonObject()) {
            return null;
        }
        JsonObject node = element.getAsJsonObject();
        if (!(node.get("type") instanceof JsonPrimitive id) || !id.isString()) {
            return null;
        }
        String type = id.getAsString();
        if (type.startsWith("minecraft:")) {
            type = type.substring("minecraft:".length());
        }
        if (type.equals("cache_2d") || type.equals("flat_cache")) {
            JsonElement land = removeValleyCap(node.get("argument"));
            if (land == null) {
                return null;
            }
            node.add("argument", land);
            return node;
        }
        if (type.equals("min") && VALLEYS.equals(node.get("argument1"))) {
            return node.get("argument2");
        }
        return type.equals("min") && VALLEYS.equals(node.get("argument2")) ? node.get("argument1") : null;
    }
}
