package org.sosly.rivertale.lithosphere;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.sosly.rivertale.RiverTale;

/** Fills the channel within the pack's valley, without replacing the surrounding relief or its river mask. */
public final class SurfaceChannels {
    private static final ResourceLocation NATIVE = ResourceLocation.fromNamespaceAndPath("lithosphere", "topography_rivers");
    private static final ResourceLocation FILLED = ResourceLocation.fromNamespaceAndPath(RiverTale.MOD_ID, "lithosphere/topography_rivers");
    private static final String VALLEYS = "lithosphere:river_valleys";
    private static final List<String> BANK_INPUTS = List.of("river_mask", "river_roughness", "river_valley_c", "river_valley_u",
        "river_valley_g", "river_valleys");
    private static final double BANK_DISTANCE = 0.1; // Where Lithosphere 1.8.2's river_mask first reaches its off-river value.

    private SurfaceChannels() {}

    private static ResourceLocation file(String name) {
        return ResourceLocation.fromNamespaceAndPath("lithosphere", "worldgen/density_function/" + name + ".json");
    }

    public static Map<ResourceLocation, Resource> addFilledChannels(Map<ResourceLocation, Resource> resources) {
        Resource terrain = resources.get(NATIVE.withPath(path -> "worldgen/density_function/" + path + ".json"));
        if (terrain == null || !resources.containsKey(file("swamp_placement")) || !resources.containsKey(file("roughness"))) {
            return resources;
        }
        try {
            JsonElement root = read(terrain);
            JsonObject cap = valleyMinimum(root);
            if (cap == null) {
                RiverTale.LOGGER.warn("Unrecognized Lithosphere topography; leaving native channels alone");
                return resources;
            }
            Map<String, JsonElement> bank = new HashMap<>();
            for (String name : BANK_INPUTS) {
                Resource input = resources.get(file(name));
                if (input == null) {
                    RiverTale.LOGGER.warn("Missing Lithosphere bank input {}; leaving native channels alone", name);
                    return resources;
                }
                bank.put("lithosphere:" + name, atBank(read(input), bank));
            }
            String operand = isValleys(cap.get("argument1")) ? "argument1" : "argument2";
            cap.add(operand, filledValley(bank.get(VALLEYS)));
            byte[] bytes = root.toString().getBytes(StandardCharsets.UTF_8);
            Map<ResourceLocation, Resource> edited = new LinkedHashMap<>(resources);
            ResourceLocation location = FILLED.withPath(path -> "worldgen/density_function/" + path + ".json");
            edited.put(location, new Resource(terrain.source(), () -> new ByteArrayInputStream(bytes), terrain::metadata));
            return edited;
        } catch (IOException | JsonParseException failure) {
            RiverTale.LOGGER.warn("Could not read Lithosphere valley profiles; deferring to the registry loader", failure);
            return resources;
        }
    }

    public static NoiseGeneratorSettings fillNativeChannels(ServerLevel level, NoiseGeneratorSettings settings) {
        ChannelFill fill = channelFill(level);
        if (fill == null) {
            return settings;
        }

        var router = settings.noiseRouter().mapAll(fill);
        return new NoiseGeneratorSettings(settings.noiseSettings(), settings.defaultBlock(), settings.defaultFluid(), router,
            settings.surfaceRule(), settings.spawnTarget(), settings.seaLevel(), settings.disableMobGeneration(),
            settings.aquifersEnabled(), settings.oreVeinsEnabled(), settings.useLegacyRandomSource());
    }

    static DensityFunction fillNativeChannels(ServerLevel level, DensityFunction function) {
        ChannelFill fill = channelFill(level);
        return fill == null ? function : function.mapAll(fill);
    }

    @Nullable
    private static ChannelFill channelFill(ServerLevel level) {
        var functions = level.registryAccess().registryOrThrow(Registries.DENSITY_FUNCTION);
        return functions.getOptional(FILLED).map(ChannelFill::new).orElse(null);
    }

    public record ChannelFill(DensityFunction filled) implements DensityFunction.Visitor {
        public boolean replaces(Holder<DensityFunction> reference) {
            return reference.is(NATIVE);
        }

        @Override
        public DensityFunction apply(DensityFunction function) {
            return function;
        }
    }

    private static JsonElement read(Resource resource) throws IOException {
        try (Reader reader = resource.openAsReader()) {
            return JsonParser.parseReader(reader);
        }
    }

    @Nullable
    private static JsonObject valleyMinimum(JsonElement element) {
        if (!(element instanceof JsonObject node)) {
            return null;
        }
        return switch (type(node)) {
            case "flat_cache", "cache_2d" -> valleyMinimum(node.get("argument"));
            case "min" -> isValleys(node.get("argument1")) || isValleys(node.get("argument2")) ? node : null;
            default -> null;
        };
    }

    private static boolean isValleys(JsonElement value) {
        return new JsonPrimitive(VALLEYS).equals(value);
    }

    private static String type(JsonObject node) {
        return node.get("type") instanceof JsonPrimitive id ? id.getAsString().replaceFirst("^minecraft:", "") : "";
    }

    private static JsonElement atBank(JsonElement element, Map<String, JsonElement> inputs) {
        if (element instanceof JsonArray array) {
            JsonArray copy = new JsonArray();
            array.forEach(child -> copy.add(atBank(child, inputs)));
            return copy;
        }
        if (!(element instanceof JsonObject node)) {
            return element instanceof JsonPrimitive p && p.isString() ? inputs.getOrDefault(p.getAsString(), element) : element;
        }
        if (type(node).equals("noise") && new JsonPrimitive("lithosphere:rivers").equals(node.get("noise"))
            && new JsonPrimitive(0.7).equals(node.get("xz_scale")) && new JsonPrimitive(0).equals(node.get("y_scale"))) {
            return new JsonPrimitive(BANK_DISTANCE);
        }
        JsonObject copy = new JsonObject();
        node.entrySet().forEach(entry -> copy.add(entry.getKey(), entry.getKey().equals("noise") ? entry.getValue() : atBank(entry.getValue(), inputs)));
        return copy;
    }

    private static JsonElement filledValley(JsonElement bank) {
        JsonPrimitive valley = new JsonPrimitive(VALLEYS);
        JsonElement floor = op("add", new JsonPrimitive(-0.49), op("add", scaled(0.25, new JsonPrimitive("lithosphere:roughness")),
            scaled(0.09, new JsonPrimitive("lithosphere:swamp_placement"))));
        JsonElement lowBank = op("add", scaled(0.25, valley), scaled(0.75, floor));
        return op("max", valley, op("max", bank, lowBank));
    }

    private static JsonElement scaled(double coefficient, JsonElement field) {
        return op("mul", new JsonPrimitive(coefficient), field);
    }

    private static JsonObject op(String type, JsonElement first, JsonElement second) {
        JsonObject result = new JsonObject();
        result.addProperty("type", type);
        result.add("argument1", first);
        result.add("argument2", second);
        return result;
    }
}
