package org.sosly.rivertale.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.toml.TomlWriter;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;

public final class ConfigSchema {
    private final CommentedConfig defaults = CommentedConfig.inMemory();
    private UnmodifiableConfig data = defaults;
    private String section = "";
    private String comment;

    public void setConfig(CommentedConfig values) {
        data = values == null ? defaults : values;
    }

    void open(Path path) throws IOException {
        if (Files.notExists(path)) {
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path)) {
                new TomlWriter().write(defaults, writer);
            }
        }
        try (Reader reader = Files.newBufferedReader(path)) {
            setConfig(new TomlParser().parse(reader));
        }
    }

    ConfigSchema comment(String... lines) {
        comment = String.join("\n", lines);
        return this;
    }

    void push(String name) {
        defaults.set(name, CommentedConfig.inMemory());
        defaults.setComment(name, comment);
        section = name + ".";
    }

    void pop() {
        section = "";
    }

    Value<Integer> defineInRange(String name, int initial, int min, int max) {
        return define(name, initial, raw -> raw instanceof Integer || raw instanceof Long
            ? Math.clamp(((Number) raw).longValue(), min, max) : null);
    }

    Value<Double> defineInRange(String name, double initial, double min, double max) {
        return define(name, initial, raw -> raw instanceof Number number && Double.isFinite(number.doubleValue())
            ? Math.clamp(number.doubleValue(), min, max) : null);
    }

    Value<Boolean> define(String name, boolean initial) {
        return define(name, initial, raw -> raw instanceof Boolean value ? value : null);
    }

    private <T> Value<T> define(String name, T initial, Function<Object, T> parse) {
        String key = section + name;
        defaults.set(key, initial);
        defaults.setComment(key, comment);
        return new Value<>(this, key, initial, parse);
    }

    public record Value<T>(ConfigSchema schema, String key, T initial, Function<Object, T> parse) {
        public T get() {
            T value = parse.apply(schema.data.getOrElse(key, initial));
            return value == null ? initial : value;
        }

        T read(UnmodifiableConfig source) {
            Object raw = source.getOrElse(key, initial);
            T value = parse.apply(raw);
            if (value == null || value instanceof Number number && number.doubleValue() != ((Number) raw).doubleValue()) {
                throw new IllegalArgumentException("Invalid value for " + key);
            }
            return value;
        }
    }
}
