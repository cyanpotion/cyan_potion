package com.xenoamess.cyan_potion.base.setting_file;

import com.xenoamess.x8l.X8lTree;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void startupKeepsRequestedSizeUntilTheStandardWindowHasAMonitor() {
        var settings = SettingFileParsers.parseForWindowStartup(views("realWindowWidth=6400"));
        assertTrue(settings.isFitWindowToMonitorOnStartup());
        assertEquals(6400, settings.getRealWindowWidth());
        assertEquals(4000, settings.getRealWindowHeight());

        assertFalse(parseViews("realWindowWidth=320").isFitWindowToMonitorOnStartup());
        var custom = SettingFileParsers.parseForWindowStartup(X8lTree.load("<settingFile settingFormatVersion=0.3.0>"
                + "<commonSettings gameWindowClassName=example.CustomWindow>><views realWindowWidth=320>>>"));
        assertFalse(custom.isFitWindowToMonitorOnStartup());
    }

    private static GameSettings parseViews(String sizes) {
        return new SettingFileParser_0_3_0().parse(views(sizes));
    }

    private static X8lTree views(String sizes) {
        return X8lTree.load("<settingFile settingFormatVersion=0.3.0>"
                + "<views logicWindowWidth=1280 logicWindowHeight=800 " + sizes + ">>>");
    }
}
