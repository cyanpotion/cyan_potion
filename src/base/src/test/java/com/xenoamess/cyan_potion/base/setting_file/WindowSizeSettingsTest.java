package com.xenoamess.cyan_potion.base.setting_file;

import com.xenoamess.x8l.X8lTree;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WindowSizeSettingsTest {
    @Test
    void keepsBothSpecifiedWindowDimensions() {
        GameSettings settings = parseViews("realWindowWidth=320 realWindowHeight=225");
        assertEquals(1280, settings.getLogicWindowWidth());
        assertEquals(800, settings.getLogicWindowHeight());
        assertEquals(320, settings.getRealWindowWidth());
        assertEquals(225, settings.getRealWindowHeight());
    }

    @Test
    void infersAnUnspecifiedSideFromTheLogicalAspectRatio() {
        GameSettings widthOnly = parseViews("realWindowWidth=320");
        assertEquals(320, widthOnly.getRealWindowWidth());
        assertEquals(200, widthOnly.getRealWindowHeight());

        GameSettings heightOnly = parseViews("realWindowHeight=160");
        assertEquals(256, heightOnly.getRealWindowWidth());
        assertEquals(160, heightOnly.getRealWindowHeight());
    }

    @Test
    void rejectsNonpositiveWindowDimensions() {
        assertThrows(IllegalArgumentException.class, () -> parseViews("realWindowWidth=0"));
        assertThrows(IllegalArgumentException.class, () -> parseViews("realWindowHeight=-1"));
    }

    private static GameSettings parseViews(String sizes) {
        X8lTree settings = X8lTree.load("<settingFile settingFormatVersion=0.3.0>"
                + "<views logicWindowWidth=1280 logicWindowHeight=800 " + sizes + ">>>");
        return new SettingFileParser_0_3_0().parse(settings);
    }
}
