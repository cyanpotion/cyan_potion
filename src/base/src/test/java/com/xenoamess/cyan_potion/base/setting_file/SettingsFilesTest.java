package com.xenoamess.cyan_potion.base.setting_file;

import com.xenoamess.cyan_potion.base.localization.GameLanguages;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class SettingsFilesTest {
    @TempDir Path root;

    @Test
    void detectsLegacyExportsAndRejectsInvalidJsonWithoutFallingBack() throws Exception {
        String base = root.resolve("game").toString();
        Path legacy = Files.writeString(Path.of(base + ".x8l"), "<settingFile settingFormatVersion=0.3.0>>");
        assertEquals(legacy.toString(), SettingsFiles.defaultPath(base));
        Path json = Files.writeString(Path.of(base + ".json"), """
                {"settingFile":{"_attributes":{"settingFormatVersion":"0.3.0","settingFile":""},
                "commonSettings":{"_attributes":{"gameName":"Old","commonSettings":""}}}}
                """);
        assertEquals(json.toString(), SettingsFiles.defaultPath(base));
        assertEquals("Old", SettingFileParsers.parse(SettingsFiles.load(json.toString())).getGameName());
        for (String invalid : new String[]{"{", "{}", "{\"debug\":true,\"debug\":false}",
                "{\"settingFormatVersion\":\"0.3.0\",\"views\":[]}", "{\"settingFormatVersion\":\"0.3.0\"} {}"}) {
            Files.writeString(json, invalid);
            assertThrows(IOException.class, () -> SettingsFiles.load(SettingsFiles.defaultPath(base)));
        }
    }

    @Test
    void readsTheShippedJsonAndAllDemoTitles() throws Exception {
        Path repository = Path.of("../..").toAbsolutePath().normalize();
        for (String demo : new String[]{"RpgModuleDemo", "PhysicsDemo", "FontLibraryDemo", "ZAxisExample", "ModelRenderingDemo"}) {
            Path json = repository.resolve("settings/" + demo + "Settings.json");
            var settings = SettingFileParsers.parse(SettingsFiles.load(json.toUri().toString()));
            assertEquals("resources/i18n/languages.json", settings.getTextFilePath());
            assertTrue(settings.isDebug());
            assertEquals("auto", settings.getSettingLanguage());
            assertTrue(settings.getCodePluginManagerSettings().size() >= 3);
            if (demo.equals("RpgModuleDemo")) {
                assertEquals(6, settings.getCodePluginManagerSettings().size());
                assertEquals(24, settings.getKeymapSettings().size());
                assertEquals("resources/www/fonts/SourceHanSans-Normal.ttc",
                        ResourceInfo.of(settings.getDefaultFontResourceJsonString()).getFileString());
                assertEquals("480", settings.getSteam_appid());
            }
            settings.setTextFilePath(repository.resolve(settings.getTextFilePath()).toString());
            var texts = GameLanguages.open(settings, "en", null, Locale.US);
            String title = texts.get(settings.getTitleTextID());
            assertTrue(texts.setLanguage("zh-CN"));
            assertNotEquals(title, texts.get(settings.getTitleTextID()));
            assertTrue(texts.audit().isEmpty(), () -> texts.audit().toString());
        }
    }

    @Test
    void existingGamesCanKeepImplicitLegacyTextUntilAJsonPackIsAdded() throws Exception {
        Files.createDirectories(root.resolve("text"));
        Files.writeString(root.resolve("text/text.x8l"), "<merge><0><english>Legacy>>>");
        var file = Files.writeString(root.resolve("old.x8l"), "<settingFile settingFormatVersion=0.3.0>"
                + "<commonSettings defaultResourcesFolderPath=" + root.toUri() + ">>>");
        var settings = SettingFileParsers.parse(SettingsFiles.load(file.toString()));
        var texts = GameLanguages.open(settings, "en", null, Locale.US);
        assertEquals("Legacy", texts.get("0"));
        Files.createDirectories(root.resolve("i18n/en"));
        Files.writeString(root.resolve("i18n/languages.json"), "{\"languages\":{\"en\":{}}}");
        Files.writeString(root.resolve("i18n/en/ui.json"), "{\"0\":\"JSON\"}");
        texts.reload();
        assertEquals("JSON", texts.get("0"));
    }
}
