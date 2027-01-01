package com.xenoamess.cyan_potion.base.localization;

import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.i18n.Catalog;
import com.xenoamess.cyan_potion.i18n.I18n;
import com.xenoamess.cyan_potion.i18n.JsonPacks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Consumer;

/** Platform aliases and the game's ordered sources, kept out of the standalone i18n module. */
public final class GameLanguages {
    private static final Logger LOG = LoggerFactory.getLogger(GameLanguages.class);

    private GameLanguages() {
    }

    public static I18n open(GameSettings settings, String preference, String steam, Locale system) throws IOException {
        String requested = preference == null || preference.isBlank() ? settings.getSettingLanguage() : preference;
        String explicit = "auto".equalsIgnoreCase(requested) ? null : tag(requested);
        return new I18n(reloading -> load(settings, reloading ? null : LOG::warn),
                explicit, tag(steam), system.toLanguageTag());
    }

    private static Catalog load(GameSettings settings, Consumer<String> warnings) throws IOException {
        var builder = new Catalog.Builder();
        var options = settings.getCommonSettings();
        String engine = options.get("engineI18nPath");
        if (engine != null && !engine.isBlank()) JsonPacks.read(builder, path(engine), true, warnings);
        String source = settings.getTextFilePath();
        String resources = settings.getDefaultResourcesFolderPath();
        if (!options.containsKey("textFilePath") && source.equals(resources + "i18n/languages.json")
                && Files.notExists(path(source)) && Files.isRegularFile(path(resources + "text/text.x8l"))) {
            source = resources + "text/text.x8l";
        }
        if (source.toLowerCase(Locale.ROOT).endsWith(".x8l")) {
            LegacyTranslations.read(builder, source);
        } else {
            Path root = path(source).toAbsolutePath();
            if (root.getFileName().toString().equals("languages.json")) {
                if (!Files.isRegularFile(root)) throw new IOException("Missing language manifest " + root);
                root = root.getParent();
            }
            JsonPacks.read(builder, root, false, warnings);
        }
        for (String mod : options.getOrDefault("modI18nPaths", "").split(";")) {
            if (!mod.isBlank()) JsonPacks.read(builder, path(mod.strip()), true, warnings);
        }
        String user = options.getOrDefault("userI18nPath", "user/i18n");
        if (!user.isBlank()) JsonPacks.read(builder, path(user), true, warnings);
        return builder.build();
    }

    private static Path path(String source) {
        return source.startsWith("file:") ? Path.of(URI.create(source)) : Path.of(source);
    }

    static String tag(String value) {
        if (value == null) return null;
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "arabic" -> "ar";
            case "bulgarian" -> "bg";
            case "schinese" -> "zh-CN";
            case "tchinese" -> "zh-TW";
            case "czech" -> "cs";
            case "danish" -> "da";
            case "dutch" -> "nl";
            case "english" -> "en";
            case "finnish" -> "fi";
            case "french" -> "fr";
            case "german" -> "de";
            case "greek" -> "el";
            case "hungarian" -> "hu";
            case "indonesian" -> "id";
            case "italian" -> "it";
            case "japanese" -> "ja";
            case "koreana" -> "ko";
            case "norwegian" -> "no";
            case "polish" -> "pl";
            case "portuguese" -> "pt-PT";
            case "brazilian" -> "pt-BR";
            case "romanian" -> "ro";
            case "russian" -> "ru";
            case "spanish" -> "es";
            case "latam" -> "es-419";
            case "swedish" -> "sv";
            case "thai" -> "th";
            case "turkish" -> "tr";
            case "ukrainian" -> "uk";
            case "vietnamese" -> "vi";
            default -> value.replace('_', '-');
        };
    }
}
