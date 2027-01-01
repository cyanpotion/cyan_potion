package com.xenoamess.cyan_potion.demo;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.setting_file.SettingsFiles;

import java.nio.file.Path;
import java.util.Map;

/** Opens the bundled font specimen gallery in a native engine window. */
public final class FontLibraryDemo {
    private FontLibraryDemo() {
    }

    public static void main(String[] args) {
        Map<String, String> settings = GameManager.generateArgsMap(args);
        settings.computeIfAbsent("SettingFilePath", key -> SettingsFiles.defaultPath("settings/FontLibraryDemoSettings"));
        DemoSessionFile.validate(sessionFile(settings));
        new GameManager(settings).startup();
    }

    static Path sessionFile(Map<String, String> settings) {
        return DemoSessionFile.parse(settings.getOrDefault("SessionFile",
                "src/demo/target/font-library-automation-session.json"));
    }
}
