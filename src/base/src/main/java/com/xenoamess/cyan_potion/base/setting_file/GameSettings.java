/*
 * MIT License
 *
 * Copyright (c) 2020 XenoAmess
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.xenoamess.cyan_potion.base.setting_file;

import com.xenoamess.cyan_potion.base.plugins.CodePluginPosition;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.multi_language.MultiLanguageStructure;
import com.xenoamess.x8l.X8lTree;
import lombok.Data;
import org.apache.commons.lang3.tuple.Pair;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Engine settings parsed from an X8l tree.
 * The configured resource directory provides the prefix for default resource paths.
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@Data
public class GameSettings {

    private final X8lTree settingTree;

    /**
     * <p>Constructor for GameSettings.</p>
     *
     * @param settingTree a {@link com.xenoamess.x8l.X8lTree} object.
     */
    public GameSettings(X8lTree settingTree) {
        this.settingTree = settingTree;
    }


    //----------

    private final Map<String, String> commonSettings = new ConcurrentHashMap<>();
    private final Map<String, String> specialSettings = new ConcurrentHashMap<>();
    private final Map<String, String> views = new ConcurrentHashMap<>();
    private final List<Pair<String, String>> keymapSettings = new ArrayList<>();
    private final List<Pair<CodePluginPosition, String>> codePluginManagerSettings = new ArrayList<>();

    //commonSettings----------

    /**
     * ID of title text of game window.
     * get title text with it from MultiLanguageStructure.
     *
     * @see MultiLanguageStructure#getText(String)
     * @see MultiLanguageStructure#getText(String, String)
     */
    private String titleTextID;

    /**
     * Name of the game.
     * notice that this name is used on save file path(and maybe other similar places),
     * and shall not be translated
     * (for different language version of the game can share save folders)
     */
    private String gameName;

    /**
     * version of the game.
     * this is used to determine save file version.
     */
    private String gameVersion;

    private String defaultResourcesFolderPath;

    /**
     * path of text file
     */
    private String textFilePath;

    /**
     * path of text file
     */
    private String shaderFolderPath;

    /**
     * path of icon file
     */
    private String iconFilePath;

    /**
     * steam app id
     */
    private String steam_appid;

    /**
     * to detect whether now is under debug mode.
     */
    private boolean debug;

    /**
     * JSON font resource descriptor from {@code commonSettings.defaultFontResourceURI}.
     * The array starts with the {@link Font} class name, the loader name, and the file path.
     * Relative paths resolve from the game's working directory.
     *
     * @see Font#PUT_FONT_LOADER_TTF_FILE
     */
    private String defaultFontResourceJsonString;

    /** Optional font catalog name, used in preference to the resource descriptor when provided. */
    private String defaultFontName;

    /**
     * language string loaded from setting file
     */
    private String settingLanguage;

    /**
     * if run With Steam
     */
    private boolean runWithSteam;

    private long steamRunCallbacksNanoLong;

    private int maxFPS;

    /** Fixed logic updates per second. Zero uses the legacy cadence implied by maxFPS. */
    private int logicFPS;

    /** Lets native presentation synchronize with the display. */
    private boolean vSync = true;

    /** Whether gameplay simulation pauses while the native framebuffer is unavailable. */
    private boolean pauseWhenHidden;

    //specialSettings----------

    /**
     * if true then don't start console thread.
     */
    private boolean noConsoleThread;

    //views----------

    private int logicWindowWidth;
    private int logicWindowHeight;
    private int realWindowWidth;
    private int realWindowHeight;
    private boolean fitWindowToMonitorOnStartup;

    private boolean fullScreen;
    private boolean autoShowGameWindowAfterInit;

    //class names----------

    private String gameWindowClassName;
    private String logoClassName;
    private String titleClassName;
    private String worldClassName;

    /** Shrinks the requested client dimensions to fit the display, preserving their aspect ratio. */
    public void fitRealWindowToDisplay(int displayWidth, int displayHeight) {
        double scale = Math.min(1, Math.min((double) displayWidth / realWindowWidth,
                (double) displayHeight / realWindowHeight));
        realWindowWidth = Math.max(1, (int) (realWindowWidth * scale));
        realWindowHeight = Math.max(1, (int) (realWindowHeight * scale));
    }
}
