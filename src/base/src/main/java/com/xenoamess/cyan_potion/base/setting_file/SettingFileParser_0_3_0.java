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

import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.GameManagerConfig;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.commons.version.Version;
import com.xenoamess.commonx.java.lang.IllegalArgumentExceptionUtilsx;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.plugins.CodePluginPosition;
import com.xenoamess.x8l.AbstractTreeNode;
import com.xenoamess.x8l.ContentNode;
import com.xenoamess.x8l.TextNode;
import com.xenoamess.x8l.X8lTree;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.apache.commons.lang3.tuple.Pair;

import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;

import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_AUTO_SHOW_GAME_WINDOW_AFTER_INIT;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_DEFAULT_FONT_NAME;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_DEFAULT_FONT_RESOURCE_URI;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_DEFAULT_RESOURCES_FOLDER_PATH;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_FULL_SCREEN;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_GAME_NAME;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_GAME_VERSION;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_GAME_WINDOW_CLASS_NAME;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_ICON_FILE_PATH;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_LANGUAGE;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_LOGIC_WINDOW_HEIGHT;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_LOGIC_WINDOW_WIDTH;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_LOGO_CLASS_NAME;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_MAX_FPS;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_NO_CONSOLE_THREAD;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_REAL_WINDOW_HEIGHT;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_REAL_WINDOW_WIDTH;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_RUN_WITH_STEAM;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_SHADER_FOLDER_PATH;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_STEAM_APPID;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_STEAM_RUN_CALL_BACKS_TIME;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_TEXT_FILE_PATH;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_TITLE_CLASS_NAME;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_TITLE_TEXT_ID;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.STRING_WORLD_CLASS_NAME;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.getBoolean;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.getInteger;
import static com.xenoamess.cyan_potion.base.GameManagerConfig.getString;

/**
 * <p>SettingFIleParser_0_3_0 class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class SettingFileParser_0_3_0 extends AbstractSettingFileParser {
    /**
     * Constant <code>version_0_3_0</code>
     */
    public static final Version VERSION_0_3_0 = new Version("0.3.0");

    /**
     * <p>Constructor for SettingFIleParser_0_3_0.</p>
     */
    protected SettingFileParser_0_3_0() {
        super(VERSION_0_3_0);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public GameSettings parse(X8lTree settingTree) {
        return parse(settingTree, false);
    }

    @Override
    GameSettings parseForWindowStartup(X8lTree settingTree) {
        return parse(settingTree, true);
    }

    private GameSettings parse(X8lTree settingTree, boolean windowStartup) {
        IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(settingTree);
        GameSettings gameSettings = new GameSettings(settingTree);

        readCommonSettings(gameSettings, settingTree);
        readKeymap(gameSettings, settingTree);
        readOthers(gameSettings, settingTree);
        readClassNames(gameSettings, settingTree);
        if (windowStartup && GameWindow.class.getName().equals(gameSettings.getGameWindowClassName())) {
            gameSettings.setFitWindowToMonitorOnStartup(true);
        }
        readViews(gameSettings, settingTree);
        readSteamSettings(gameSettings, settingTree);
        return gameSettings;
    }

    /**
     * Applies the debug value from the settings to the process-wide LWJGL options.
     *
     * @param gameSettings the settings to apply
     */
    public void setLwjglDebug(GameSettings gameSettings) {
        GameManagerConfig.applyLwjglDebug(gameSettings.isDebug());
    }

    /**
     * <p>readCommonSettings.</p>
     *
     * @param gameSettings a {@link com.xenoamess.cyan_potion.base.setting_file.GameSettings} object.
     * @param settingTree  a {@link com.xenoamess.x8l.X8lTree} object.
     */
    protected void readCommonSettings(GameSettings gameSettings, X8lTree settingTree) {
        IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(settingTree);
        ContentNode baseNode = settingTree.getRoot().getContentNodesFromChildrenThatNameIs("settingFile").get(0);
        for (ContentNode contentNode : baseNode.getContentNodesFromChildrenThatNameIs("commonSettings")
        ) {
            gameSettings.getCommonSettings().putAll(contentNode.getAttributes());
        }

        for (ContentNode contentNode : baseNode.getContentNodesFromChildrenThatNameIs("specialSettings")) {
            gameSettings.getSpecialSettings().putAll(contentNode.getAttributes());
        }
        for (ContentNode contentNode : baseNode.getContentNodesFromChildrenThatNameIs("views")) {
            gameSettings.getViews().putAll(contentNode.getAttributes());
        }
        for (ContentNode pluginNode : baseNode.getContentNodesFromChildrenThatNameIs("codePlugins")) {
            for (ContentNode simplePluginNode : pluginNode.getContentNodesFromChildren()) {
                gameSettings.getCodePluginManagerSettings().add(
                        Pair.of(
                                CodePluginPosition.valueOf(simplePluginNode.getName()),
                                simplePluginNode.getTextNodesFromChildren(1).get(0).getTextContent()
                        )
                );
            }
        }

        String resourcesDirectory = getString(gameSettings.getCommonSettings(), STRING_DEFAULT_RESOURCES_FOLDER_PATH,
                "resources/");
        if (!resourcesDirectory.isEmpty() && !resourcesDirectory.endsWith("/") && !resourcesDirectory.endsWith("\\")
                && !resourcesDirectory.matches("[A-Za-z]:")) {
            resourcesDirectory += "/";
        }
        gameSettings.setDefaultResourcesFolderPath(resourcesDirectory);
        gameSettings.setTitleTextID(getString(gameSettings.getCommonSettings(),
                STRING_TITLE_TEXT_ID, ""));
        gameSettings.setGameName(getString(gameSettings.getCommonSettings(),
                STRING_GAME_NAME, ResourceManager.resolveFile(System.getProperty("user.dir")).getName().getBaseName()));
        gameSettings.setGameVersion(getString(gameSettings.getCommonSettings(),
                STRING_GAME_VERSION, "1.0"));
        gameSettings.setTextFilePath(getString(gameSettings.getCommonSettings(),
                STRING_TEXT_FILE_PATH, gameSettings.getDefaultResourcesFolderPath() + "i18n/languages.json"));
        gameSettings.setShaderFolderPath(getString(gameSettings.getCommonSettings(),
                STRING_SHADER_FOLDER_PATH, gameSettings.getDefaultResourcesFolderPath() + "shaders/"));
        gameSettings.setIconFilePath(getString(gameSettings.getCommonSettings(),
                STRING_ICON_FILE_PATH, gameSettings.getDefaultResourcesFolderPath() + "www/icon/icon.png"));
        gameSettings.setMaxFPS(getInteger(gameSettings.getCommonSettings(),
                STRING_MAX_FPS, -1));
        gameSettings.setLogicFPS(getInteger(gameSettings.getCommonSettings(), "logicFPS", 0));
        gameSettings.setVSync(getBoolean(gameSettings.getCommonSettings(), "vSync", true));
        gameSettings.setPauseWhenHidden(getBoolean(gameSettings.getCommonSettings(), "pauseWhenHidden"));
    }


    /**
     * <p>readKeymap.</p>
     *
     * @param gameSettings a {@link com.xenoamess.cyan_potion.base.setting_file.GameSettings} object.
     * @param settingTree  a {@link com.xenoamess.x8l.X8lTree} object.
     */
    protected void readKeymap(GameSettings gameSettings, X8lTree settingTree) {
        IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(settingTree);
        ContentNode baseNode = settingTree.getRoot().getContentNodesFromChildrenThatNameIs("settingFile").get(0);
        for (ContentNode contentNode : baseNode.getContentNodesFromChildrenThatNameIs("keymap")) {
            if (getBoolean(contentNode.getAttributes(), "using")) {
                for (AbstractTreeNode au2 : contentNode.getChildren()) {
                    if (au2 instanceof ContentNode) {
                        ContentNode contentNode2 = (ContentNode) au2;
                        if (!contentNode2.getAttributes().isEmpty() && !contentNode2.getChildren().isEmpty()) {
                            String rawInput = contentNode2.getName();
                            String myInput = null;
                            for (AbstractTreeNode au3 : contentNode2.getChildren()) {
                                if (au3 instanceof TextNode) {
                                    myInput = ((TextNode) au3).getTextContent();
                                    break;
                                }
                            }
                            gameSettings.getKeymapSettings().add(Pair.of(rawInput, myInput));
                        }
                    }
                }
            }
        }

        for (ContentNode contentNode : baseNode.getContentNodesFromChildrenThatNameIs("debug")) {
            boolean debug = getBoolean(contentNode.getAttributes(), "debug");
            gameSettings.setDebug(debug);
        }
    }

    /**
     * <p>readKeymap.</p>
     *
     * @param gameSettings a {@link com.xenoamess.cyan_potion.base.setting_file.GameSettings} object.
     * @param settingTree  a {@link com.xenoamess.x8l.X8lTree} object.
     */
    protected void readOthers(GameSettings gameSettings, X8lTree settingTree) {
        IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(settingTree);
        gameSettings.setNoConsoleThread(
                getBoolean(gameSettings.getSpecialSettings(), STRING_NO_CONSOLE_THREAD)
        );
        String fontResource = getString(gameSettings.getCommonSettings(), STRING_DEFAULT_FONT_RESOURCE_URI);
        if (fontResource == null) {
            fontResource = DataCenter.getObjectMapper().createArrayNode()
                    .add(Font.class.getName())
                    .add(Font.STRING_TTF_FILE)
                    .add(gameSettings.getDefaultResourcesFolderPath() + "www/fonts/SourceHanSans-Normal.ttc")
                    .toString();
        }
        gameSettings.setDefaultFontResourceJsonString(fontResource);
        gameSettings.setDefaultFontName(getString(gameSettings.getCommonSettings(), STRING_DEFAULT_FONT_NAME));
        gameSettings.setSettingLanguage(
                getString(
                        gameSettings.getCommonSettings(),
                        STRING_LANGUAGE,
                        ""
                )
        );

    }

    private void readViews(GameSettings gameSettings, X8lTree settingTree) {
        IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(settingTree);
        var views = gameSettings.getViews();
        int logicWidth = positiveDimension(getString(views, STRING_LOGIC_WINDOW_WIDTH, "1280"),
                STRING_LOGIC_WINDOW_WIDTH);
        int logicHeight = positiveDimension(getString(views, STRING_LOGIC_WINDOW_HEIGHT, "1024"),
                STRING_LOGIC_WINDOW_HEIGHT);
        gameSettings.setLogicWindowWidth(logicWidth);
        gameSettings.setLogicWindowHeight(logicHeight);

        String requestedWidth = getString(views, STRING_REAL_WINDOW_WIDTH);
        String requestedHeight = getString(views, STRING_REAL_WINDOW_HEIGHT);
        int realWidth = requestedWidth == null ? logicWidth : positiveDimension(requestedWidth, STRING_REAL_WINDOW_WIDTH);
        int realHeight = requestedHeight == null ? logicHeight : positiveDimension(requestedHeight, STRING_REAL_WINDOW_HEIGHT);
        if (requestedWidth == null && requestedHeight != null) {
            realWidth = scaledDimension(realHeight, logicWidth, logicHeight);
        }
        if (requestedHeight == null && requestedWidth != null) {
            realHeight = scaledDimension(realWidth, logicHeight, logicWidth);
        }
        gameSettings.setRealWindowWidth(realWidth);
        gameSettings.setRealWindowHeight(realHeight);
        if (!gameSettings.isFitWindowToMonitorOnStartup() && !GraphicsEnvironment.isHeadless()) {
            var screen = Toolkit.getDefaultToolkit().getScreenSize();
            gameSettings.fitRealWindowToDisplay(screen.width, screen.height);
        }
        gameSettings.setFullScreen(
                getBoolean(
                        gameSettings.getViews(), STRING_FULL_SCREEN
                )
        );

        gameSettings.setAutoShowGameWindowAfterInit(
                getBoolean(
                        gameSettings.getSpecialSettings(),
                        STRING_AUTO_SHOW_GAME_WINDOW_AFTER_INIT, true
                )
        );
    }

    private static int positiveDimension(String value, String setting) {
        int dimension = Integer.parseInt(value);
        if (dimension <= 0) {
            throw new IllegalArgumentException(setting + " must be positive");
        }
        return dimension;
    }

    private static int scaledDimension(int dimension, int numerator, int denominator) {
        return Math.toIntExact(Math.max(1, (long) dimension * numerator / denominator));
    }

    private void readSteamSettings(GameSettings gameSettings, X8lTree settingTree) {
        IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(settingTree);
        gameSettings.setRunWithSteam(
                getBoolean(
                        gameSettings.getCommonSettings(),
                        STRING_RUN_WITH_STEAM,
                        true
                )
        );

        gameSettings.setSteamRunCallbacksNanoLong(
                Long.parseLong(
                        getString(
                                gameSettings.getCommonSettings(),
                                STRING_STEAM_RUN_CALL_BACKS_TIME,
                                "10000000000"
                        )
                )
        );

        gameSettings.setSteam_appid(
                getString(
                        gameSettings.getCommonSettings(),
                        STRING_STEAM_APPID
                )
        );
    }

    private void readClassNames(GameSettings gameSettings, X8lTree settingTree) {
        IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(settingTree);
        gameSettings.setGameWindowClassName(
                getString(
                        gameSettings.getCommonSettings(),
                        STRING_GAME_WINDOW_CLASS_NAME,
                        "com.xenoamess.cyan_potion.base.GameWindow"
                )
        );

        gameSettings.setLogoClassName(
                getString(
                        gameSettings.getCommonSettings(),
                        STRING_LOGO_CLASS_NAME,
                        "com.xenoamess.cyan_potion.base.game_window_components.Logo"
                )
        );

        gameSettings.setTitleClassName(
                getString(
                        gameSettings.getCommonSettings(),
                        STRING_TITLE_CLASS_NAME,
                        "com.xenoamess.cyan_potion.base.game_window_components.TitleExample"
                )
        );

        gameSettings.setWorldClassName(
                getString(
                        gameSettings.getCommonSettings(),
                        STRING_WORLD_CLASS_NAME,
                        "com.xenoamess.cyan_potion.rpg_module.world.World"
                )
        );
    }
}
