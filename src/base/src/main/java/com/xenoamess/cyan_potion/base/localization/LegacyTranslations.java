package com.xenoamess.cyan_potion.base.localization;

import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.i18n.Catalog;
import com.xenoamess.x8l.ContentNode;
import com.xenoamess.x8l.TextNode;
import com.xenoamess.x8l.X8lTree;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.TreeMap;

/** Imports the legacy merge and split layouts, including numeric keys and Steam names. */
public final class LegacyTranslations {
    private LegacyTranslations() {
    }

    static void read(Catalog.Builder builder, String source) throws IOException {
        var tree = X8lTree.load(ResourceManager.resolveFile(source));
        var roots = tree.getRoot().getContentNodesFromChildren();
        if (roots.size() != 1) throw new IOException("Expected one merge or split root in " + source);
        ContentNode root = roots.get(0);
        boolean split = "split".equals(root.getName());
        String language = root.getAttributes().get("language");
        if (split ? language == null || language.isBlank() : !"merge".equals(root.getName())) {
            throw new IOException("Expected merge or split with language in " + source);
        }
        for (var key : root.getContentNodesFromChildren()) {
            for (var value : split ? List.of(key) : key.getContentNodesFromChildren()) {
                String tag = GameLanguages.tag(split ? language : value.getName());
                var text = new StringBuilder();
                for (var child : value.getChildren()) {
                    if (child instanceof TextNode node) text.append(node.getTextContent());
                }
                // Generated X8L templates contain empty slots for every untranslated language.
                if (text.isEmpty()) continue;
                builder.put(tag, key.getName(), text.toString(), source);
                if ("en".equals(tag)) builder.defaultLanguage("en");
            }
        }
    }

    /** Exports to a new directory. Never overwrites the input or an existing translation. */
    public static void main(String[] args) throws IOException {
        if (args.length != 2) throw new IllegalArgumentException("Usage: LegacyTranslations input.x8l new-directory");
        var builder = new Catalog.Builder();
        read(builder, args[0]);
        Catalog catalog = builder.build();
        var json = DataCenter.getObjectMapper().writerWithDefaultPrettyPrinter();
        Path root = Files.createDirectory(Path.of(args[1]));
        var manifest = new LinkedHashMap<String, Object>();
        manifest.put("defaultLanguage", catalog.defaultLanguage());
        manifest.put("languages", catalog.languages());
        for (String tag : catalog.languages().keySet()) {
            Path dir = Files.createDirectory(root.resolve(tag));
            var values = new TreeMap<String, String>();
            catalog.entries(tag).forEach((key, value) -> values.put(key, value.text()));
            Files.writeString(dir.resolve("text.json"), json.writeValueAsString(values), StandardOpenOption.CREATE_NEW);
        }
        Files.writeString(root.resolve("languages.json"), json.writeValueAsString(manifest), StandardOpenOption.CREATE_NEW);
    }
}
