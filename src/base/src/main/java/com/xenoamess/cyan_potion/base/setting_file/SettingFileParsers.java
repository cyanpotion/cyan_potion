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

import com.xenoamess.commons.version.Version;
import com.xenoamess.x8l.X8lTree;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.HashMap;
import java.util.Map;

import static com.xenoamess.cyan_potion.base.setting_file.SettingFileParser_0_3_0.VERSION_0_3_0;

/**
 * <p>SettingFileParsers class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode
@ToString
public class SettingFileParsers {
    private static final Map<Version, AbstractSettingFileParser> SETTING_FILE_PARSER_MAP = new HashMap<>();

    static {
        SETTING_FILE_PARSER_MAP.put(VERSION_0_3_0, new SettingFileParser_0_3_0());
    }

    /**
     * <p>getParser.</p>
     *
     * @param versionString a {@link java.lang.String} object.
     * @return a {@link com.xenoamess.cyan_potion.base.setting_file.AbstractSettingFileParser} object.
     */
    @SuppressWarnings("unused")
    public static AbstractSettingFileParser getParser(String versionString) {
        return getParser(new Version(versionString));
    }

    /**
     * <p>getParser.</p>
     *
     * @param version a {@link com.xenoamess.commons.version.Version} object.
     * @return a {@link com.xenoamess.cyan_potion.base.setting_file.AbstractSettingFileParser} object.
     */
    public static AbstractSettingFileParser getParser(Version version) {
        return SETTING_FILE_PARSER_MAP.get(version);
    }

    /**
     * Reads an X8l tree into typed game settings for inspection.
     * The game manager applies the LWJGL debug options during startup.
     *
     * @param settingTree the settings tree to read
     * @return the parsed game settings
     */
    public static GameSettings parse(X8lTree settingTree) {
        return requireParser(settingTree).parse(settingTree);
    }

    /** Reads startup settings for the engine, allowing window sizing to use the native monitor. */
    public static GameSettings parseForWindowStartup(X8lTree settingTree) {
        return requireParser(settingTree).parseForWindowStartup(settingTree);
    }

    private static AbstractSettingFileParser requireParser(X8lTree settingTree) {
        Version version = getVersion(settingTree);
        AbstractSettingFileParser parser = getParser(version);
        if (parser == null) {
            throw new IllegalArgumentException("Unsupported settings format version " + version);
        }
        return parser;
    }

    /**
     * <p>getVersion.</p>
     *
     * @param settingTree a {@link com.xenoamess.x8l.X8lTree} object.
     * @return a {@link com.xenoamess.commons.version.Version} object.
     */
    public static Version getVersion(X8lTree settingTree) {
        var sections = settingTree.getRoot().getContentNodesFromChildrenThatNameIs("settingFile");
        if (sections.isEmpty()) {
            throw new IllegalArgumentException("Missing settingFile section");
        }
        String version = sections.get(0).getAttributes().get("settingFormatVersion");
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("Missing settingFormatVersion in settingFile");
        }
        return new Version(version);
    }
}
