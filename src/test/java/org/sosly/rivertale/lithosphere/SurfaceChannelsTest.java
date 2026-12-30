package org.sosly.rivertale.lithosphere;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class SurfaceChannelsTest {
    @Test
    void doesNotAddFilledChannelsWithoutLithosphereResources() {
        Map<ResourceLocation, Resource> vanilla = Map.of(file("minecraft", "river_mask"), resource("0"));
        assertSame(vanilla, SurfaceChannels.addFilledChannels(vanilla));
    }

    @Test
    void keepsCacheMarkersAndOriginalLandBranchWithoutEditingThePackOrTouchingCaves() throws IOException {
        ResourceLocation terrain = file("lithosphere", "topography_rivers");
        ResourceLocation mask = file("lithosphere", "river_mask");
        ResourceLocation cave = file("lithosphere", "caves/underground_rivers");
        ResourceLocation lake = file("lithosphere", "lakes_depth");
        Resource original = resource("""
            {"type":"minecraft:flat_cache","argument":{"type":"cache_2d","argument":{"type":"min",
             "argument1":"lithosphere:river_valleys","argument2":"lithosphere:test_land"}}}
            """);
        Map<ResourceLocation, Resource> inputs = new HashMap<>(Map.of(terrain, original, mask, resource("0.125"), cave, resource("2"), lake, resource("3")));
        for (String name : new String[]{"swamp_placement", "roughness", "river_valley_g", "river_valley_u", "river_roughness"}) {
            inputs.put(file("lithosphere", name), resource("0"));
        }
        inputs.put(file("lithosphere", "river_valleys"), resource("\"lithosphere:river_valley_c\""));
        inputs.put(file("lithosphere", "river_valley_c"), resource("""
            {"type":"noise","noise":"lithosphere:rivers","xz_scale":0.7,"y_scale":0}
            """));
        Map<ResourceLocation, Resource> result = SurfaceChannels.addFilledChannels(inputs);
        assertNotSame(inputs, result);
        assertEquals(inputs.size() + 1, result.size());
        assertSame(original, result.get(terrain));
        assertSame(inputs.get(cave), result.get(cave));
        assertSame(inputs.get(lake), result.get(lake));
        assertSame(inputs.get(mask), result.get(mask));
        var wrapper = read(result.get(file("rivertale", "lithosphere/topography_rivers"))).getAsJsonObject();
        assertEquals("minecraft:flat_cache", wrapper.get("type").getAsString());
        var cache = wrapper.getAsJsonObject("argument");
        assertEquals("cache_2d", cache.get("type").getAsString());
        var cap = cache.getAsJsonObject("argument");
        assertEquals("min", cap.get("type").getAsString());
        assertEquals("lithosphere:test_land", cap.get("argument2").getAsString());
        var fill = cap.getAsJsonObject("argument1");
        assertEquals("max", fill.get("type").getAsString());
        assertEquals("lithosphere:river_valleys", fill.get("argument1").getAsString());
        assertEquals(0.1, fill.getAsJsonObject("argument2").get("argument1").getAsDouble());
    }

    private static JsonElement read(Resource resource) throws IOException {
        try (Reader reader = resource.openAsReader()) {
            return JsonParser.parseReader(reader);
        }
    }

    private static ResourceLocation file(String ns, String name) {
        return ResourceLocation.fromNamespaceAndPath(ns, "worldgen/density_function/" + name + ".json");
    }

    private static Resource resource(String input) {
        return new Resource(null, () -> new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
    }
}
