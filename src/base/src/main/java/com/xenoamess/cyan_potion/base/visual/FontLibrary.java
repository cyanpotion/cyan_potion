package com.xenoamess.cyan_potion.base.visual;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.io.VfsInputStreams;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import org.apache.commons.vfs2.FileObject;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** A directory of named fonts owned by one game's resource manager. */
public final class FontLibrary {
    /** A stable identifier, localized display name, ASCII filename and aliases, and optional specimen text. */
    public record Entry(String id, String name, String file, List<String> aliases, String sample) {
        public Entry {
            if (id == null || !id.matches("[a-z0-9]+(?:-[a-z0-9]+)*")
                    || name == null || name.isBlank()
                    || file == null || !file.matches("(?i)[a-z0-9][a-z0-9_.-]*\\.(ttf|otf|ttc|otc)")) {
                throw new IllegalArgumentException("Invalid font catalog entry: " + id);
            }
            aliases = aliases == null ? List.of() : List.copyOf(aliases);
        }
    }

    private final ResourceManager resources;
    private final String directory;
    private final List<Entry> entries;
    private final Map<String, Entry> byKey;

    /** Reads the UTF-8 catalog.json beside the font files. Font data is loaded separately. */
    public FontLibrary(ResourceManager resources, String directory) {
        this.resources = Objects.requireNonNull(resources);
        this.directory = directory.endsWith("/") ? directory : directory + "/";
        entries = readCatalog();
        Map<String, Entry> keys = new LinkedHashMap<>();
        for (Entry entry : entries) {
            addKey(keys, entry.id(), entry);
            for (String alias : entry.aliases()) {
                addKey(keys, alias, entry);
            }
        }
        byKey = Map.copyOf(keys);
    }

    private List<Entry> readCatalog() {
        String path = directory + "catalog.json";
        FileObject file = ResourceManager.resolveFile(path);
        if (file == null) {
            throw new IllegalStateException("Cannot resolve font catalog " + path);
        }
        try (InputStream input = VfsInputStreams.open(file)) {
            Entry[] list = DataCenter.getObjectMapper().readerFor(Entry[].class)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(input);
            if (list == null || list.length == 0) {
                throw new IllegalStateException("Empty font catalog " + path);
            }
            return List.of(list);
        } catch (IOException | NullPointerException failure) {
            throw new IllegalStateException("Cannot read font catalog " + path, failure);
        }
    }

    private static void addKey(Map<String, Entry> keys, String key, Entry entry) {
        Entry previous = keys.putIfAbsent(normalizeKey(key), entry);
        if (previous != null && previous != entry) {
            throw new IllegalArgumentException("Ambiguous font key: " + key);
        }
    }

    private static String normalizeKey(String key) {
        if (Objects.requireNonNull(key, "font key").isBlank()
                || !key.chars().allMatch(character -> character >= ' ' && character <= '~')) {
            throw new IllegalArgumentException("Font keys must be nonblank ASCII IDs or aliases");
        }
        return key.strip().toLowerCase(Locale.ROOT);
    }

    /** Lists the fonts in catalog order without loading their atlases. */
    public List<Entry> entries() {
        return entries;
    }

    /** Resolves a stable ASCII ID or explicit ASCII alias without preparing its atlas. */
    public Font resolve(String key) {
        Entry entry = byKey.get(normalizeKey(key));
        if (entry == null) {
            throw new IllegalArgumentException("Unknown font key: " + key);
        }
        Font font = resources.fetchResource(Font.class, Font.STRING_TTF_FILE, directory + entry.file());
        if (font == null) {
            throw new IllegalStateException("Cannot resolve font " + entry.id() + " in " + directory);
        }
        return font;
    }

    /** Loads the specified font for layout and rendering. The game's default font is unchanged. */
    public Font load(String key) {
        Font font = resolve(key);
        if (!font.load()) {
            throw new IllegalStateException("Cannot load font " + key + " in " + directory);
        }
        return font;
    }
}
