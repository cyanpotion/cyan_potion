package com.xenoamess.cyan_potion.rpg_module;

import com.xenoamess.cyan_potion.base.GameManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForceEntranceTest {
    private static final Function<GameManager, Void> REPORT_AND_STOP = manager -> {
        if (manager.getGameWindow() != null) {
            throw new AssertionError("Expected to stop before window initialization");
        }
        System.out.println("Loaded RPG settings " + manager.getDataCenter().getGameSettings().getGameName());
        manager.close();
        return null;
    };

    @TempDir
    Path gameDirectory;

    @BeforeEach
    void writeGameText() throws IOException {
        Files.writeString(gameDirectory.resolve("rpg-test-text.x8l"), """
                <merge version=1.1>
                    <0><english>RpgLauncherTest>>
                >
                """);
    }

    @Test
    void selectsExplicitSettingsWhenTheDefaultAlsoExists() throws Exception {
        Path settings = Files.createDirectory(gameDirectory.resolve("settings"));
        writeSettings(settings.resolve("RpgModuleSettings.x8l"), "DefaultGame");
        Path explicit = writeSettings(gameDirectory.resolve("Custom RPG settings.x8l"), "CustomGame");

        assertLaunched("CustomGame", "SettingFilePath=" + explicit);
    }

    @Test
    void acceptsExplicitSettingsWithoutADefaultFile() throws Exception {
        Path explicit = writeSettings(gameDirectory.resolve("Custom RPG settings.x8l"), "CustomGame");

        assertLaunched("CustomGame", "SettingFilePath=" + explicit);
    }

    @Test
    void usesTheGameSuppliedDefaultWhenTheArgumentIsOmitted() throws Exception {
        Path settings = Files.createDirectory(gameDirectory.resolve("settings"));
        writeSettings(settings.resolve("RpgModuleSettings.x8l"), "DefaultGame");

        assertLaunched("DefaultGame");
    }

    private static Path writeSettings(Path path, String gameName) throws IOException {
        return Files.writeString(path, """
                <settingFile settingFormatVersion=0.3.0>
                    <commonSettings gameName=%s runWithSteam=0 language=english textFilePath=rpg-test-text.x8l>>
                    <specialSettings noConsoleThread=1>>
                    <codePlugins [>
                        <rightBeforeResourceManagerCreate>SimpleFunctionObject:%s:REPORT_AND_STOP>
                    >
                >
                """.formatted(gameName, ForceEntranceTest.class.getName()));
    }

    private void assertLaunched(String gameName, String... arguments) throws IOException, InterruptedException {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        String escaped = classpath.replace("\\", "\\\\").replace("\"", "\\\"");
        Path argfile = Files.writeString(gameDirectory.resolve("launch.args"), "-cp\n\"" + escaped + "\"\n");
        Path log = gameDirectory.resolve("launch.log");
        List<String> command = new ArrayList<>(List.of(java.toString(), "-Djava.awt.headless=true",
                "-Djava.io.tmpdir=" + gameDirectory, "@" + argfile, ForceEntrance.class.getName()));
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command)
                .directory(gameDirectory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        try {
            assertTrue(process.waitFor(20, TimeUnit.SECONDS), "RPG launch did not stop at the test checkpoint");
            String output = Files.readString(log);
            assertEquals(0, process.exitValue(), output);
            assertTrue(output.contains("Loaded RPG settings " + gameName), output);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
        }
    }
}
