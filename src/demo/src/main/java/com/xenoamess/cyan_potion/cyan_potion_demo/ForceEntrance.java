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
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.x8l.X8lTree;
import com.xenoamess.x8l.dealers.JsonDealer;
import com.xenoamess.x8l.dealers.XmlDealer;

import java.io.IOException;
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
        argsMap.putIfAbsent("SettingFilePath", SETTINGS_BASE + ".x8l");
        System.out.println(argsMap);
        GameManager gameManager = new GameManager(argsMap);
        gameManager.getDataCenter().setPatchSettingsTree(
                X8lTree.load("<debug>>"));
        gameManager.startup();
    }

    /**
     * Exports the default X8L demo settings as JSON and XML.
     */
    public static void generateJsonAndXml() {
        try {
            X8lTree x8lTree = X8lTree.load(ResourceManager.resolveFile(SETTINGS_BASE + ".x8l"));
            x8lTree.trimForce();
            x8lTree.setLanguageDealer(JsonDealer.INSTANCE);
            X8lTree.save(ResourceManager.resolveFile(SETTINGS_BASE + ".json"), x8lTree);
            x8lTree.setLanguageDealer(XmlDealer.INSTANCE);
            X8lTree.save(ResourceManager.resolveFile(SETTINGS_BASE + ".xml"), x8lTree);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
