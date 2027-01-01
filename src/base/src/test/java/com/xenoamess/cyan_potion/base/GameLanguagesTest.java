package com.xenoamess.cyan_potion.base;

import com.xenoamess.cyan_potion.base.console.ConsoleEvent;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.TextBox;
import com.xenoamess.cyan_potion.base.localization.GameLanguages;
import com.xenoamess.cyan_potion.base.localization.LegacyTranslations;
import com.xenoamess.cyan_potion.base.localization.TranslationWatcher;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class GameLanguagesTest {
    @TempDir Path root;

    private Path write(String relative, String value) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, value);
    }

    private GameSettings settings(Path pack) {
        var settings = new GameSettings(null);
        settings.setDefaultResourcesFolderPath(root.toUri().toString());
        settings.setTextFilePath(pack.toUri().toString());
        settings.getCommonSettings().put("userI18nPath", root.resolve("user").toString());
        settings.setTitleTextID("title");
        settings.setSettingLanguage("english");
        return settings;
    }

    @Test
    void bindingsFollowSwitchesAndReloadsWithoutMutatingLiteralLabels() throws Exception {
        Path pack = write("pack/languages.json", """
                {"defaultLanguage":"en","languages":{"en":{},"zh-CN":{}}}
                """);
        write("pack/en/ui.json", """
                {"title":"Title","welcome":"Hello {name}"}
                """);
        write("pack/zh-CN/ui.json", """
                {"title":"标题","welcome":"你好，{name}"}
                """);
        write("mod/zh-CN/ui.json", "{\"title\":\"模组\"}");
        write("localized/en/images/title.png", "fixture");
        var settings = settings(pack);
        settings.getCommonSettings().put("modI18nPaths", root.resolve("mod").toString());
        assertEquals("en", GameLanguages.open(settings, null, "schinese", Locale.CHINA).language());
        assertEquals("zh-CN", GameLanguages.open(settings, "auto", "schinese", Locale.US).language());
        assertEquals("zh-CN", GameLanguages.open(settings, "auto", null, Locale.CHINA).language());
        try (var manager = new GameManager()) {
            manager.getDataCenter().setGameSettings(settings);
            GameWindow window = new GameWindow(manager);
            TextBox box = new TextBox(window);
            box.setTextKey("welcome", "name", "Sam");
            manager.loadText();
            assertEquals("Title", window.translatedTitle());
            assertEquals("Hello Sam", box.getContentString());
            new ConsoleEvent("i18n.language zh-CN").apply(manager);
            assertEquals("en", manager.getI18n().language());
            settings.setDebug(true);
            new ConsoleEvent("i18n.language zh-CN").apply(manager);
            assertEquals("模组", window.translatedTitle());
            assertEquals("你好，Sam", box.getContentString());
            assertFalse(box.isWordWrap());
            assertTrue(manager.getResourceManager().localizedPath("images/title.png").endsWith("localized/en/images/title.png"));
            assertEquals(root.toUri() + "voice.ogg", manager.getResourceManager().localizedPath("voice.ogg"));
            Path user = write("user/zh-CN/ui.json", "{\"title\":\"自定义\",\"welcome\":\"欢迎 {name}\"}");
            assertTrue(manager.reloadTranslations());
            assertEquals("自定义", window.translatedTitle());
            assertEquals("欢迎 Sam", box.getContentString());
            Files.writeString(user, "{");
            assertFalse(manager.reloadTranslations());
            assertEquals("欢迎 Sam", box.getContentString());
            box.setContentString("literal");
            new ConsoleEvent("i18n.showKeys").apply(manager);
            assertEquals("自定义 [title]", window.translatedTitle());
            assertEquals("literal", box.getContentString());
        }
    }

    @Test
    void watcherTracksNewNestedOverridesAndKeepsTheLastValidSnapshot() throws Exception {
        write("pack/en/ui.json", "{\"title\":\"Game\"}");
        var settings = settings(root.resolve("pack"));
        var texts = GameLanguages.open(settings, "en", null, Locale.US);
        var watcher = new TranslationWatcher(settings, texts);
        watcher.run();
        assertEquals(0, texts.revision());
        Path file = write("user/en/nested/one.json", "{\"title\":\"Mine\"}");
        watcher.run();
        assertEquals("Mine", texts.get("title"));
        Files.writeString(file, "{");
        watcher.run();
        watcher.run();
        assertEquals(1, texts.revision());
        assertEquals("Mine", texts.get("title"));
        Files.writeString(file, "{\"title\":\"Restored\"}");
        watcher.run();
        assertEquals("Restored", texts.get("title"));
        Files.delete(file);
        watcher.run();
        assertEquals("Game", texts.get("title"));
    }

    @Test
    void importsLegacySlotsAndConvertsToIndependentJsonWithoutOverwriting() throws Exception {
        Path original = write("game text.x8l", """
                <merge version=1.1>
                    <0><schinese>中文><english>English>>
                    <1><schinese>><english>Fallback>>
                >
                """);
        var settings = settings(original);
        var legacy = GameLanguages.open(settings, "schinese", "english", Locale.US);
        assertEquals("中文", legacy.get("0"));
        assertEquals("Fallback", legacy.get("1"));
        Path out = root.resolve("converted");
        String[] args = {original.toString(), out.toString()};
        LegacyTranslations.main(args);
        assertThrows(IOException.class, () -> LegacyTranslations.main(args));
        var converted = GameLanguages.open(settings(out), "zh-CN", null, Locale.US);
        assertEquals(legacy.get("0"), converted.get("0"));
        assertEquals(legacy.get("1"), converted.get("1"));
        Path split = write("single.x8l", "<split language=koreana><ui.ok>확인>>");
        var single = GameLanguages.open(settings(split), "auto", null, Locale.US);
        assertEquals("ko", single.language());
        assertEquals("확인", single.get("ui.ok"));
    }
}
