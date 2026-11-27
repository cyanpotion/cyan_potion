package com.xenoamess.cyan_potion.demo.physics;

import com.xenoamess.cyan_potion.base.GameManager;

import java.nio.file.Path;
import java.util.Map;

/** Starts the standalone physics demo in a native engine window. */
public final class PhysicsDemo {
    private static final String SETTINGS = "settings/PhysicsDemoSettings.x8l";
    private static final String SESSION = "src/demo/target/physics-automation-session.json";

    private PhysicsDemo() {
    }

    /**
     * @param args engine settings and optional `SessionFile=path` argument
     */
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
