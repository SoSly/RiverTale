package org.sosly.rivertale.lithosphere;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class SurfaceChannelsTest {
    @Test
    void neverAddsMissingResourcesOrTouchesSameNamedFieldsFromOtherPacks() {
        Map<ResourceLocation, Resource> vanilla = Map.of(file("minecraft", "river_mask"), resource("0"));
        assertSame(vanilla, SurfaceChannels.suppress(vanilla));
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
        Map<ResourceLocation, Resource> inputs = Map.of(terrain, original, mask, resource("0.125"), cave, resource("2"), lake, resource("3"));
        Map<ResourceLocation, Resource> result = SurfaceChannels.suppress(inputs);
        assertNotSame(inputs, result);
        assertEquals(inputs.keySet(), result.keySet());
        assertSame(original, inputs.get(terrain));
        assertSame(inputs.get(cave), result.get(cave));
        assertSame(inputs.get(lake), result.get(lake));
        assertEquals(1, read(result.get(mask)).getAsInt());
        assertEquals(JsonParser.parseString("""
            {"type":"minecraft:flat_cache","argument":{"type":"cache_2d","argument":"lithosphere:test_land"}}
            """), read(result.get(terrain)));
    }

    private static JsonElement read(Resource resource) throws IOException {
        try (Reader reader = resource.openAsReader()) {
            return JsonParser.parseReader(reader);
        }
    }

    private static ResourceLocation file(String ns, String name) {
        return new ResourceLocation(ns, "worldgen/density_function/" + name + ".json");
    }

    private static Resource resource(String input) {
        return new Resource(null, () -> new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
    }
}
