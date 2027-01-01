package com.xenoamess.cyan_potion.demo;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.setting_file.SettingsFiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Opens the bundled BaiQi and Delta runtime models in the native engine window. */
public final class ModelRenderingDemo {
    private ModelRenderingDemo() {
    }

    public static void main(String[] args) {
        Map<String, String> settings = GameManager.generateArgsMap(args);
        settings.computeIfAbsent("SettingFilePath", key -> SettingsFiles.defaultPath("settings/ModelRenderingDemoSettings"));
        String core = settings.getOrDefault("CubismCore", System.getenv("CUBISM_CORE_LIBRARY"));
        if (core != null) {
            if (!Files.isRegularFile(Path.of(core))) {
                throw new IllegalArgumentException("CubismCore must point to the Cubism Native Core shared library: " + core);
            }
            settings.put("CubismCore", core);
        }
        DemoSessionFile.validate(sessionFile(settings));
        new GameManager(settings).startup();
    }

    static Path sessionFile(Map<String, String> settings) {
        return DemoSessionFile.parse(settings.getOrDefault("SessionFile",
                "src/demo/target/model-rendering-automation-session.json"));
    }
}
