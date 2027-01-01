package com.xenoamess.cyan_potion.base.setting_file;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.io.VfsInputStreams;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.x8l.ContentNode;
import com.xenoamess.x8l.TextNode;
import com.xenoamess.x8l.X8lTree;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** File selection and decoding shared by the engine and all launchers. */
public final class SettingsFiles {
    private SettingsFiles() {
    }

    /** Takes the path without an extension. Never hides an invalid or inaccessible JSON file. */
    public static String defaultPath(String base) {
        String json = base + ".json";
        String legacy = base + ".x8l";
        return Files.notExists(Path.of(json)) && Files.isRegularFile(Path.of(legacy)) ? legacy : json;
    }

    /** Decode native JSON into the common settings tree so patches and versioned parsers work identically. */
    public static X8lTree load(String path) throws IOException {
        var file = ResourceManager.resolveFile(path);
        if (file == null) throw new IOException("Cannot resolve " + path);
        if (!path.toLowerCase(Locale.ROOT).endsWith(".json")) return X8lTree.load(file);
        JsonNode data;
        try (var input = VfsInputStreams.open(file)) {
            data = DataCenter.getObjectMapper().reader()
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(input);
        }
        if (data == null || !data.isObject()) throw new IOException("Expected JSON settings object");
        if (data.has("settingFile")) {
            data = data.get("settingFile");
            // Older exports encode X8L attributes and text nodes inside JSON.
            if (data.has("_attributes")) return X8lTree.load(file);
        }
        if (!data.path("settingFormatVersion").isTextual()) throw new IOException("Missing settingFormatVersion");
        X8lTree tree = new X8lTree();
        ContentNode root = new ContentNode(tree.getRoot());
        root.addAttribute("settingFile");
        root.addAttribute("settingFormatVersion", data.get("settingFormatVersion").textValue());
        for (var field : data.properties()) {
            String name = field.getKey();
            JsonNode value = field.getValue();
            switch (name) {
                case "settingFormatVersion" -> { }
                case "debug" -> new ContentNode(root).addAttribute(name, scalar(name, value));
                case "codePlugins" -> plugins(child(root, name), value);
                case "keymap" -> keymap(child(root, name), value);
                case "commonSettings", "specialSettings", "views" -> attributes(child(root, name), value);
                default -> throw new IOException("Unknown settings section: " + name);
            }
        }
        return tree;
    }

    private static ContentNode child(ContentNode parent, String name) {
        ContentNode child = new ContentNode(parent);
        child.addAttribute(name);
        return child;
    }

    private static String scalar(String name, JsonNode value) throws IOException {
        if (!value.isTextual() && !value.isBoolean() && !value.isNumber()) {
            throw new IOException("Expected string, boolean or number for " + name);
        }
        return value.asText();
    }

    private static void attributes(ContentNode section, JsonNode data) throws IOException {
        if (!data.isObject()) throw new IOException("Expected object for " + section.getName());
        for (var field : data.properties()) {
            String key = field.getKey();
            JsonNode value = field.getValue();
            if ("defaultFontResourceURI".equals(key) && value.isArray()) {
                section.addAttribute(key, value.toString());
            } else if ("modI18nPaths".equals(key) && value.isArray()) {
                var paths = new java.util.StringJoiner(";");
                for (JsonNode entry : value) {
                    if (!entry.isTextual() || entry.textValue().contains(";")) throw new IOException("Invalid mod path");
                    paths.add(entry.textValue());
                }
                section.addAttribute(key, paths.toString());
            } else {
                section.addAttribute(key, scalar(key, value));
            }
        }
    }

    private static void plugins(ContentNode section, JsonNode data) throws IOException {
        if (!data.isArray()) throw new IOException("Expected codePlugins array");
        for (JsonNode plugin : data) {
            if (!plugin.isObject() || plugin.size() != 1) throw new IOException("Expected one plugin per entry");
            var field = plugin.properties().iterator().next();
            if (!field.getValue().isTextual()) throw new IOException("Expected a plugin descriptor");
            new TextNode(child(section, field.getKey()), field.getValue().textValue());
        }
    }

    private static void keymap(ContentNode section, JsonNode data) throws IOException {
        if (!data.isObject()) throw new IOException("Expected keymap object");
        section.addAttribute("using", data.has("using") ? scalar("using", data.get("using")) : "true");
        for (var field : data.properties()) {
            if (field.getKey().equals("using")) continue;
            if (!field.getValue().isTextual()) throw new IOException("Invalid mapping for " + field.getKey());
            new TextNode(child(section, field.getKey()), field.getValue().textValue());
        }
    }
}
