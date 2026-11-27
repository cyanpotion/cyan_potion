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

package com.xenoamess.cyan_potion.base;

/**
 * Command-line entry point for starting an engine game with {@link GameManager}.
 *
 * @author XenoAmess
 * @version 0.162.3
 */
public class GameEntrance {
    /**
     * Starts a game on the calling thread using the supplied options.
     * Pass {@code SettingFilePath} as a single {@code key=value} argument to select its configuration.
     * From the repository root, {@code SettingFilePath=settings/ChessSettings.x8l} starts the chess example
     * when its module and runtime dependencies are on the classpath.
     * Without a path, the engine looks for a game-supplied {@code settings/DefaultSettings.x8l}.
     *
     * @param args game options in {@code key=value} form
     */
    public static void main(String[] args) {
        GameManager gameManager = new GameManager(args);
        gameManager.startup();
    }
}
