package com.xenoamess.cyan_potion.i18n;

import com.ibm.icu.text.MessageFormat;
import com.ibm.icu.text.MessagePattern;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** One instance per game. Readers use a consistent snapshot even while a new pack is loading. */
public final class I18n {
    private static final System.Logger LOG = System.getLogger(I18n.class.getName());

    @FunctionalInterface
    public interface Loader {
        Catalog load(boolean reloading) throws IOException;
    }

    private record State(Catalog catalog, String language, List<String> order, boolean showKeys, long revision,
                         Set<String> missing) {
        State(Catalog catalog, String language, boolean showKeys, long revision) {
            this(catalog, language, catalog.lookupOrder(language), showKeys, revision, ConcurrentHashMap.newKeySet());
        }

        Catalog.Translation resolve(String key) {
            for (String tag : order) {
                Catalog.Translation value = catalog.entries(tag).get(key);
                if (value != null) return value;
            }
            return null;
        }

        String display(String key, String text) {
            if (text == null) {
                if (missing.add(key)) LOG.log(System.Logger.Level.WARNING, "Missing translation: {0} / {1}", language, key);
                return "[" + key + "]";
            }
            return showKeys ? text + " [" + key + "]" : text;
        }
    }

    private final Loader loader;
    private volatile State state;

    public I18n(Loader loader, String... preferences) throws IOException {
        this.loader = loader;
        Catalog catalog = loader.load(false);
        String language = catalog.defaultLanguage();
        for (String preference : preferences) {
            String match = catalog.match(preference);
            if (match != null) {
                language = match;
                break;
            }
        }
        state = new State(catalog, language, false, 0);
    }

    /** Also useful for embedded games and tests that supply translations in memory. */
    public I18n(Catalog catalog) {
        loader = reloading -> catalog;
        state = new State(catalog, catalog.defaultLanguage(), false, 0);
    }

    public Catalog catalog() {
        return state.catalog;
    }

    public String language() {
        return state.language;
    }

    public Catalog.Language settings() {
        State current = state;
        return current.catalog.languages().get(current.language);
    }

    public List<String> lookupOrder() {
        return state.order;
    }

    public long revision() {
        return state.revision;
    }

    public Set<String> missing() {
        return Set.copyOf(state.missing);
    }

    public boolean showKeys() {
        return state.showKeys;
    }

    public synchronized void setShowKeys(boolean show) {
        State old = state;
        if (old.showKeys != show) state = new State(old.catalog, old.language, show, old.revision + 1);
    }

    public synchronized boolean setLanguage(String language) {
        State old = state;
        String match = old.catalog.match(language);
        if (match == null) return false;
        if (!match.equals(old.language)) state = new State(old.catalog, match, old.showKeys, old.revision + 1);
        return true;
    }

    /** Parsing failures leave all active translations and the revision untouched. */
    public synchronized void reload() throws IOException {
        State old = state;
        Catalog next = loader.load(true);
        String selected = next.match(old.language);
        state = new State(next, selected == null ? next.defaultLanguage() : selected, old.showKeys, old.revision + 1);
    }

    /** Returns the winning file, language and unformatted value, or null for a missing key. */
    public Catalog.Translation resolve(String key) {
        return state.resolve(key);
    }

    public String get(String key) {
        State current = state;
        Catalog.Translation value = current.resolve(key);
        return current.display(key, value == null ? null : value.text());
    }

    /** ICU named arguments, including plural and select. Plain get() never interprets braces. */
    public String format(String key, Map<String, ?> arguments) {
        State current = state;
        for (String tag : current.order) {
            Catalog.Translation value = current.catalog.entries(tag).get(key);
            if (value == null) continue;
            try {
                MessageFormat format = new MessageFormat(value.text(), Locale.forLanguageTag(tag));
                return current.display(key, format.format(arguments));
            } catch (IllegalArgumentException | IndexOutOfBoundsException failure) {
                if (current.missing.add(tag + "/" + key)) {
                    LOG.log(System.Logger.Level.WARNING, "Invalid message " + key + " in " + value.source(), failure);
                }
            }
        }
        return current.display(key, null);
    }

    public String format(String key, Object... pairs) {
        if (pairs.length % 2 != 0) throw new IllegalArgumentException("Expected name/value pairs");
        Map<String, Object> arguments = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            if (!(pairs[i] instanceof String name) || arguments.containsKey(name)) {
                throw new IllegalArgumentException("Invalid or duplicate argument name: " + pairs[i]);
            }
            arguments.put(name, pairs[i + 1]);
        }
        return format(key, arguments);
    }

    /** Reports untranslated keys and malformed or inconsistent ICU arguments before fallback. */
    public List<String> audit() {
        Catalog catalog = state.catalog;
        List<String> issues = new ArrayList<>();
        Map<String, Set<String>> expected = new LinkedHashMap<>();
        catalog.entries(catalog.defaultLanguage()).forEach((key, value) ->
                expected.put(key, arguments(key, value, issues)));
        for (String tag : catalog.languages().keySet()) {
            if (tag.equals(catalog.defaultLanguage())) continue;
            Map<String, Catalog.Translation> entries = catalog.entries(tag);
            expected.forEach((key, names) -> {
                if (!entries.containsKey(key)) issues.add(tag + ": missing " + key);
            });
            entries.forEach((key, translation) -> {
                Set<String> names = arguments(key, translation, issues);
                if (expected.containsKey(key) && !Objects.equals(names, expected.get(key))) {
                    issues.add(translation.source() + ": " + key + " arguments " + names + ", expected " + expected.get(key));
                }
            });
        }
        return List.copyOf(issues);
    }

    private static Set<String> arguments(String key, Catalog.Translation translation, List<String> issues) {
        Set<String> names = new HashSet<>();
        try {
            MessagePattern pattern = new MessagePattern(translation.text());
            for (int i = 0; i < pattern.countParts(); i++) {
                MessagePattern.Part part = pattern.getPart(i);
                if (part.getType() == MessagePattern.Part.Type.ARG_NAME
                        || part.getType() == MessagePattern.Part.Type.ARG_NUMBER) {
                    names.add(pattern.getSubstring(part));
                }
            }
        } catch (IllegalArgumentException | IndexOutOfBoundsException failure) {
            issues.add(translation.source() + ": " + key + " " + failure.getMessage());
        }
        return names;
    }
}
