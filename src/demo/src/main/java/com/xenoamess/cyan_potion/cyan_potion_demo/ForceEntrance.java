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

package com.xenoamess.cyan_potion.cyan_potion_demo;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.setting_file.SettingsFiles;
import com.xenoamess.cyan_potion.base.io.AtomicFile;
import com.xenoamess.x8l.X8lTree;
import com.xenoamess.x8l.dealers.JsonDealer;
import com.xenoamess.x8l.dealers.LanguageDealer;
import com.xenoamess.x8l.dealers.XmlDealer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Map;

/**
 * <p>ForceEntrance class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
public class ForceEntrance {
    private static final String SETTINGS_BASE = "settings/RpgModuleDemoSettings";

    /**
     * <p>main.</p>
     *
     * @param args an array of {@link java.lang.String} objects.
     */
    public static void main(String[] args) {
        Map<String, String> argsMap = GameManager.generateArgsMap(args);
        argsMap.computeIfAbsent("SettingFilePath", key -> SettingsFiles.defaultPath(SETTINGS_BASE));
        System.out.println(argsMap);
        new GameManager(argsMap).startup();
    }

    /**
     * Exports legacy X8L as .legacy.json and .xml without replacing the active JSON settings.
     *
     * @throws UncheckedIOException if the settings cannot be read or exported
     */
    public static void generateJsonAndXml() {
        try {
            Path json = exportTarget(".legacy.json");
            Path xml = exportTarget(".xml");
            X8lTree x8lTree = X8lTree.load(Path.of(SETTINGS_BASE + ".x8l"));
            x8lTree.trimForce();
            byte[] jsonBytes = encode(x8lTree, JsonDealer.INSTANCE);
            byte[] xmlBytes = encode(x8lTree, XmlDealer.INSTANCE);
            AtomicFile.replace(json, output -> output.write(jsonBytes));
            AtomicFile.replace(xml, output -> output.write(xmlBytes));
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot export RPG demo settings from " + SETTINGS_BASE + ".x8l", failure);
        }
    }

    private static Path exportTarget(String extension) throws IOException {
        Path target = Path.of(SETTINGS_BASE + extension);
        if (Files.notExists(target, LinkOption.NOFOLLOW_LINKS)) {
            return target;
        }
        Path existing = target.toRealPath();
        if (!Files.isRegularFile(existing)) {
            throw new IOException("Settings export target must be a regular file: " + target);
        }
        return existing;
    }

    private static byte[] encode(X8lTree tree, LanguageDealer format) throws IOException {
        tree.setLanguageDealer(format);
        var output = new ByteArrayOutputStream();
        X8lTree.save(output, tree);
        return output.toByteArray();
    }
}
