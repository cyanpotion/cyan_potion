package com.xenoamess.cyan_potion.base.setting_file;

import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.x8l.X8lTree;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class DefaultFontSettingsTest {
    @Test
    void defaultFontUsesTheConfiguredResourceDirectory() {
        GameSettings settings = readCommonSettings("defaultResourcesFolderPath=custom-assets/");
        ResourceInfo<?> font = ResourceInfo.of(settings.getDefaultFontResourceJsonString());

        assertNotNull(font);
        assertEquals(Font.class, font.getResourceClass());
        assertEquals(Font.STRING_TTF_FILE, font.getType());
        assertEquals("custom-assets/www/fonts/SourceHanSans-Normal.ttc", font.getFileString());
    }

    @Test
    void derivesPathsFromAResourceDirectoryWithoutATrailingSeparator() {
        GameSettings settings = readCommonSettings("defaultResourcesFolderPath=custom-assets");
        assertEquals("custom-assets/", settings.getDefaultResourcesFolderPath());
        assertEquals("custom-assets/i18n/languages.json", settings.getTextFilePath());
        assertEquals("custom-assets/shaders/", settings.getShaderFolderPath());
        assertEquals("custom-assets/www/icon/icon.png", settings.getIconFilePath());
        assertEquals("custom-assets/www/fonts/SourceHanSans-Normal.ttc",
                ResourceInfo.of(settings.getDefaultFontResourceJsonString()).getFileString());
    }

    @Test
    void retainsTheSpellingOfFileUriAndDriveRelativeResourceRoots() {
        GameSettings uriSettings = readCommonSettings("defaultResourcesFolderPath=file:///assets%%20and%%25");
        assertEquals("file:///assets%20and%25/", uriSettings.getDefaultResourcesFolderPath());
        assertEquals("file:///assets%20and%25/i18n/languages.json", uriSettings.getTextFilePath());

        GameSettings driveSettings = readCommonSettings("defaultResourcesFolderPath=C:");
        assertEquals("C:", driveSettings.getDefaultResourcesFolderPath());
        assertEquals("C:i18n/languages.json", driveSettings.getTextFilePath());

        GameSettings windowsSettings = readCommonSettings("defaultResourcesFolderPath=C:\\assets\\");
        assertEquals("C:\\assets\\", windowsSettings.getDefaultResourcesFolderPath());
        assertEquals("C:\\assets\\i18n/languages.json", windowsSettings.getTextFilePath());
    }

    @Test
    void usesWorkingDirectoryPathsForAnEmptyResourceRoot() {
        GameSettings settings = readCommonSettings("defaultResourcesFolderPath");
        assertEquals("", settings.getDefaultResourcesFolderPath());
        assertEquals("i18n/languages.json", settings.getTextFilePath());
    }

    @Test
    void preservesExplicitResourcePaths() {
        String descriptor = "[\"com.xenoamess.cyan_potion.base.visual.Font\",\"ttfFile\",\"fonts/custom.ttc\"]";

        GameSettings settings = readCommonSettings("defaultResourcesFolderPath=custom-assets "
                + "textFilePath=local/text.x8l shaderFolderPath=local/shaders/ iconFilePath=local/icon.png "
                + "defaultFontResourceURI=" + descriptor);
        assertEquals("local/text.x8l", settings.getTextFilePath());
        assertEquals("local/shaders/", settings.getShaderFolderPath());
        assertEquals("local/icon.png", settings.getIconFilePath());
        assertEquals(descriptor, settings.getDefaultFontResourceJsonString());
    }

    @Test
    void readsTheOptionalCatalogName() {
        GameSettings settings = readCommonSettings("defaultFontName=source-han-serif");
        assertEquals("source-han-serif", settings.getDefaultFontName());
    }

    private static GameSettings readCommonSettings(String attributes) {
        X8lTree tree = X8lTree.load("<settingFile settingFormatVersion=0.3.0><commonSettings " + attributes + ">>>");
        GameSettings settings = new GameSettings(tree);
        SettingFileParser_0_3_0 parser = new SettingFileParser_0_3_0();
        parser.readCommonSettings(settings, tree);
        parser.readOthers(settings, tree);
        return settings;
    }
}
