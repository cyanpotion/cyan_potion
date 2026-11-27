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

package com.xenoamess.cyan_potion.demo;

import com.xenoamess.cyan_potion.base.GameManager;

import java.nio.file.Path;
import java.util.Map;

/** Starts the Z-axis layering example in an engine window. */
public final class ZAxisExample {
    private static final String SETTINGS = "settings/ZAxisExampleSettings.x8l";
    private static final String SESSION = "src/demo/target/z-axis-automation-session.json";

    private ZAxisExample() {
    }

    public static void main(String[] args) {
        Map<String, String> settings = GameManager.generateArgsMap(args);
        settings.putIfAbsent("SettingFilePath", SETTINGS);
        sessionFile(settings);
        new GameManager(settings).startup();
    }

    static Path sessionFile(Map<String, String> settings) {
        String path = settings.getOrDefault("SessionFile", SESSION);
        if (path.isBlank()) {
            throw new IllegalArgumentException("SessionFile must contain a path");
        }
        return Path.of(path);
    }
}
