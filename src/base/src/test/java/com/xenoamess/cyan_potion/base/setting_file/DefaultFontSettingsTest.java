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
    void preservesAnExplicitFontDescriptor() {
        String descriptor = "[\"com.xenoamess.cyan_potion.base.visual.Font\",\"ttfFile\",\"fonts/custom.ttc\"]";

        assertEquals(descriptor, readCommonSettings("defaultFontResourceURI=" + descriptor)
                .getDefaultFontResourceJsonString());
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
