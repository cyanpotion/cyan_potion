package com.xenoamess.cyan_potion.base.visual;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.xenoamess.cyan_potion.base.DataCenter;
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
    /** A stable identifier, display name, font filename, alternative names, and optional specimen text. */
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
    private final Map<String, Entry> byName;

    /** Reads the UTF-8 catalog.json beside the font files. Font data is loaded separately. */
    public FontLibrary(ResourceManager resources, String directory) {
        this.resources = Objects.requireNonNull(resources);
        this.directory = directory.endsWith("/") ? directory : directory + "/";
        entries = readCatalog();
        Map<String, Entry> names = new LinkedHashMap<>();
        for (Entry entry : entries) {
            addName(names, entry.id(), entry);
            addName(names, entry.name(), entry);
            for (String alias : entry.aliases()) {
                addName(names, alias, entry);
            }
        }
        byName = Map.copyOf(names);
    }

    private List<Entry> readCatalog() {
        String path = directory + "catalog.json";
        FileObject file = ResourceManager.resolveFile(path);
        if (file == null) {
            throw new IllegalStateException("Cannot resolve font catalog " + path);
        }
        try (InputStream input = file.getContent().getInputStream()) {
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

    private static void addName(Map<String, Entry> names, String name, Entry entry) {
        if (name.isBlank()) {
            throw new IllegalArgumentException("Blank alias for font " + entry.id());
        }
        Entry previous = names.putIfAbsent(normalize(name), entry);
        if (previous != null && previous != entry) {
            throw new IllegalArgumentException("Ambiguous font name: " + name);
        }
    }

    private static String normalize(String name) {
        return Objects.requireNonNull(name, "font name").strip().toLowerCase(Locale.ROOT);
    }

    /** Lists the fonts in catalog order without loading their atlases. */
    public List<Entry> entries() {
        return entries;
    }

    /** Resolves the stable ID, display name, or an alias without preparing its atlas. */
    public Font resolve(String name) {
        Entry entry = byName.get(normalize(name));
        if (entry == null) {
            throw new IllegalArgumentException("Unknown font: " + name);
        }
        Font font = resources.fetchResource(Font.class, Font.STRING_TTF_FILE, directory + entry.file());
        if (font == null) {
            throw new IllegalStateException("Cannot resolve font " + entry.id() + " in " + directory);
        }
        return font;
    }

    /** Loads the specified font for layout and rendering. The game's default font is unchanged. */
    public Font load(String name) {
        Font font = resolve(name);
        if (!font.load()) {
            throw new IllegalStateException("Cannot load font " + name + " in " + directory);
        }
        return font;
    }
}
