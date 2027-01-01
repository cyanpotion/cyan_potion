package com.xenoamess.cyan_potion.i18n;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Immutable translations for all languages. A builder accepts sources from lowest to highest priority. */
public final class Catalog {
    public record Language(String name, List<String> fallback, String font, boolean wordWrap) {
        public Language {
            fallback = List.copyOf(fallback);
        }
    }

    public record Translation(String language, String text, String source) {
    }

    private final Map<String, Language> languages;
    private final Map<String, Map<String, Translation>> entries;
    private final String defaultLanguage;

    private Catalog(Builder builder) {
        languages = Collections.unmodifiableMap(new LinkedHashMap<>(builder.languages));
        if (languages.isEmpty()) {
            throw new IllegalArgumentException("No languages registered");
        }
        defaultLanguage = builder.defaultLanguage == null ? languages.keySet().iterator().next() : builder.defaultLanguage;
        if (!languages.containsKey(defaultLanguage)) {
            throw new IllegalArgumentException("Unknown defaultLanguage: " + defaultLanguage);
        }
        entries = new LinkedHashMap<>();
        builder.entries.forEach((tag, values) -> entries.put(tag, Map.copyOf(values)));
    }

    /** Keeps custom language IDs and matches standard tags irrespective of case. */
    public String match(String requested) {
        if (requested == null || requested.isBlank()) return null;
        String tag = requested.replace('_', '-');
        while (!tag.isEmpty()) {
            for (String known : languages.keySet()) {
                if (known.equalsIgnoreCase(tag)) return known;
            }
            int separator = tag.lastIndexOf('-');
            if (separator < 0) break;
            tag = tag.substring(0, separator);
        }
        // A system locale such as "fr" may have just one regional pack, e.g. fr-FR.
        if (tag.length() < 2) return null;
        String prefix = tag.toLowerCase(Locale.ROOT) + "-";
        String candidate = null;
        for (String known : languages.keySet()) {
            if (known.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                if (candidate != null) return null;
                candidate = known;
            }
        }
        return candidate;
    }

    /** Expands configured chains in order, visiting each language once even in a cycle. */
    public List<String> lookupOrder(String language) {
        Set<String> visited = new LinkedHashSet<>();
        ArrayDeque<String> pending = new ArrayDeque<>();
        pending.add(language);
        pending.add(defaultLanguage);
        while (!pending.isEmpty()) {
            String tag = match(pending.removeFirst());
            if (tag == null || !visited.add(tag)) continue;
            List<String> fallbacks = languages.get(tag).fallback();
            for (int index = fallbacks.size() - 1; index >= 0; index--) {
                pending.addFirst(fallbacks.get(index));
            }
        }
        return List.copyOf(visited);
    }

    public Map<String, Language> languages() {
        return languages;
    }

    public String defaultLanguage() {
        return defaultLanguage;
    }

    public Map<String, Translation> entries(String language) {
        return entries.getOrDefault(language, Map.of());
    }

    public static final class Builder {
        private final Map<String, Language> languages = new LinkedHashMap<>();
        private final Map<String, Map<String, Translation>> entries = new LinkedHashMap<>();
        private String defaultLanguage;

        public Builder defaultLanguage(String tag) {
            defaultLanguage = tag;
            return this;
        }

        /** Stage manifest changes separately so that one invalid entry cannot partially update a layer. */
        void applyManifest(String defaultTag, java.util.function.Consumer<Builder> changes) {
            Builder staged = new Builder();
            staged.languages.putAll(languages);
            changes.accept(staged);
            if (defaultTag != null) {
                if (!staged.languages.containsKey(defaultTag)) {
                    throw new IllegalArgumentException("Unknown defaultLanguage: " + defaultTag);
                }
                defaultLanguage = defaultTag;
            }
            languages.putAll(staged.languages);
        }

        /** Null metadata inherits lower layers. Empty fallback lists explicitly clear inherited fallbacks. */
        public Builder language(String tag, String name, List<String> fallback, String font, Boolean wordWrap) {
            if (!tag.matches("[a-zA-Z0-9]+(-[a-zA-Z0-9]+)*")) {
                throw new IllegalArgumentException("Invalid language ID: " + tag);
            }
            if (!languages.containsKey(tag) && languages.keySet().stream().anyMatch(tag::equalsIgnoreCase)) {
                throw new IllegalArgumentException("Inconsistent language ID casing: " + tag);
            }
            Language previous = languages.get(tag);
            if (previous == null) {
                boolean wrap = !Set.of("ja", "zh", "ko").contains(Locale.forLanguageTag(tag).getLanguage());
                previous = new Language(tag, List.of(), "", wrap);
            }
            languages.put(tag, new Language(name == null ? previous.name : name,
                    fallback == null ? previous.fallback : fallback,
                    font == null ? previous.font : font, wordWrap == null ? previous.wordWrap : wordWrap));
            return this;
        }

        public Builder put(String language, String key, String text, String source) {
            if (!languages.containsKey(language)) language(language, null, null, null, null);
            if (key.isBlank()) throw new IllegalArgumentException("Empty translation key in " + source);
            entries.computeIfAbsent(language, ignored -> new LinkedHashMap<>())
                    .put(key, new Translation(language, Objects.requireNonNull(text), source));
            return this;
        }

        public Catalog build() {
            return new Catalog(this);
        }
    }
}
