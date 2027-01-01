package com.xenoamess.cyan_potion.i18n;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Reads local JSON packs. Each layer can override individual keys without copying whole files. */
public final class JsonPacks {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private JsonPacks() {
    }

    /** Pass a diagnostic sink to skip broken files on startup, or null to fail a reload atomically. */
    public static void read(Catalog.Builder target, Path root, boolean optional, Consumer<String> warnings)
            throws IOException {
        if (optional && Files.notExists(root)) return;
        if (!Files.isDirectory(root)) throw new IOException("Missing language pack directory: " + root);
        Path manifest = root.resolve("languages.json");
        if (!Files.notExists(manifest)) {
            try {
                readManifest(target, manifest);
            } catch (IOException | IllegalArgumentException failure) {
                if (!optional) throw new IOException("Invalid " + manifest, failure);
                report(manifest, failure, warnings);
            }
        }
        try (var directories = Files.list(root)) {
            for (Path dir : directories.filter(p -> Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList()) {
                String tag = dir.getFileName().toString();
                Map<String, Path> seen = new HashMap<>();
                try (var files = Files.walk(dir)) {
                    for (Path file : files.filter(p -> p.toString().endsWith(".json"))
                            .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList()) {
                        try {
                            JsonNode data = readObject(file);
                            for (var field : data.properties()) {
                                String key = field.getKey();
                                if (key.isBlank() || !field.getValue().isTextual()) {
                                    throw new IOException("Expected a nonempty key and string value for '" + key + "'");
                                }
                                if (seen.containsKey(key)) {
                                    throw new IOException("Duplicate key '" + key + "' also in " + seen.get(key));
                                }
                            }
                            for (var field : data.properties()) {
                                seen.put(field.getKey(), file);
                                target.put(tag, field.getKey(), field.getValue().textValue(), file.toString());
                            }
                        } catch (IOException | IllegalArgumentException failure) {
                            report(file, failure, warnings);
                        }
                    }
                }
            }
        }
    }

    private static void report(Path file, Exception failure, Consumer<String> warnings) throws IOException {
        String message = file + ": " + failure.getMessage();
        if (warnings == null) throw new IOException(message, failure);
        warnings.accept(message);
    }

    private static JsonNode readObject(Path file) throws IOException {
        try (var input = Files.newBufferedReader(file)) {
            JsonNode node = JSON.readTree(input);
            if (node == null || !node.isObject()) throw new IOException("Expected a JSON object");
            return node;
        }
    }

    private static void readManifest(Catalog.Builder target, Path manifest) throws IOException {
        JsonNode data = readObject(manifest);
        String defaultTag = string(data, "defaultLanguage");
        JsonNode languages = data.get("languages");
        if (languages == null || !languages.isObject()) throw new IOException("Expected a languages object");
        List<Consumer<Catalog.Builder>> changes = new ArrayList<>();
        for (var entry : languages.properties()) {
            JsonNode config = entry.getValue();
            if (!config.isObject()) throw new IOException("Invalid settings for " + entry.getKey());
            List<String> fallback = new ArrayList<>();
            if (config.has("fallback")) {
                if (!config.get("fallback").isArray()) throw new IOException("Expected a fallback array");
                for (JsonNode tag : config.get("fallback")) {
                    if (!tag.isTextual() || tag.textValue().isBlank()) throw new IOException("Invalid fallback");
                    fallback.add(tag.textValue());
                }
            }
            if (config.has("wordWrap") && !config.get("wordWrap").isBoolean()) {
                throw new IOException("Expected a boolean wordWrap");
            }
            String name = string(config, "name");
            String font = string(config, "font");
            changes.add(builder -> builder.language(entry.getKey(), name, config.has("fallback") ? fallback : null,
                    font, config.has("wordWrap") ? config.get("wordWrap").booleanValue() : null));
        }
        target.applyManifest(defaultTag, staged -> changes.forEach(change -> change.accept(staged)));
    }

    private static String string(JsonNode node, String key) throws IOException {
        if (!node.has(key)) return null;
        if (!node.get(key).isTextual()) throw new IOException("Expected string for " + key);
        return node.get(key).textValue();
    }
}
