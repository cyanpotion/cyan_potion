package com.xenoamess.cyan_potion.demo.physics;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.setting_file.SettingsFiles;
import com.xenoamess.cyan_potion.demo.DemoSessionFile;

import java.nio.file.Path;
import java.util.Map;

/** Starts the standalone physics demo in a native engine window. */
public final class PhysicsDemo {
    private static final String SETTINGS = "settings/PhysicsDemoSettings";
    private static final String SESSION = "src/demo/target/physics-automation-session.json";

    private PhysicsDemo() {
    }

    /**
     * @param args engine settings and optional `SessionFile=path` argument
     */
    public static void main(String[] args) {
        Map<String, String> settings = GameManager.generateArgsMap(args);
        settings.computeIfAbsent("SettingFilePath", key -> SettingsFiles.defaultPath(SETTINGS));
        DemoSessionFile.validate(sessionFile(settings));
        new GameManager(settings).startup();
    }

    static Path sessionFile(Map<String, String> settings) {
        return DemoSessionFile.parse(settings.getOrDefault("SessionFile", SESSION));
    }
}
