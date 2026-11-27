package com.xenoamess.cyan_potion.cyan_potion_demo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForceEntranceTest {
    @TempDir
    Path gameDirectory;

    @Test
    void usesTheDefaultX8lWithoutRewritingOtherSettingsFormats() throws Exception {
        Path settings = defaultSettings();

        assertReadsTextPath("default-test-text.x8l");
        assertOtherFormatsPreserved(settings);
    }

    @Test
    void usesTheExplicitSettingsPathWithoutRewritingDefaultSettings() throws Exception {
        Path settings = defaultSettings();
        Path local = gameDirectory.resolve("local demo settings.x8l");
        writeSettings(local, "custom-test-text.x8l");

        assertReadsTextPath("custom-test-text.x8l", "SettingFilePath=" + local.toUri());
        assertOtherFormatsPreserved(settings);
    }

    private Path defaultSettings() throws IOException {
        Path settings = Files.createDirectory(gameDirectory.resolve("settings"));
        writeSettings(settings.resolve("RpgModuleDemoSettings.x8l"), "default-test-text.x8l");
        Files.writeString(settings.resolve("RpgModuleDemoSettings.json"), "existing JSON settings");
        Files.writeString(settings.resolve("RpgModuleDemoSettings.xml"), "existing XML settings");
        return settings;
    }

    private static void writeSettings(Path settings, String textPath) throws IOException {
        Files.writeString(settings, """
                <settingFile settingFormatVersion=0.3.0>
                    <commonSettings gameName=DemoEntryTest runWithSteam=0 textFilePath=%s>>
                >
                """.formatted(textPath));
    }

    private void assertReadsTextPath(String textPath, String... arguments) throws Exception {
        Path log = gameDirectory.resolve("launch.log");
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        Path argfile = gameDirectory.resolve("launch.args");
        String escaped = classpath.replace("\\", "\\\\").replace("\"", "\\\"");
        Files.writeString(argfile, "-cp\n\"" + escaped + "\"\n");
        List<String> command = new ArrayList<>(List.of(java.toString(), "@" + argfile, ForceEntrance.class.getName()));
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command)
                .directory(gameDirectory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        try {
            assertTrue(process.waitFor(20, TimeUnit.SECONDS), "Launch did not stop at the missing text fixture");
            assertNotEquals(0, process.exitValue(), "The missing text fixture should stop startup");
            String output = Files.readString(log);
            assertTrue(output.contains("Cannot load game text from " + textPath),
                    () -> "Expected startup to request " + textPath);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
        }
    }

    private static void assertOtherFormatsPreserved(Path settings) throws IOException {
        assertEquals("existing JSON settings", Files.readString(settings.resolve("RpgModuleDemoSettings.json")));
        assertEquals("existing XML settings", Files.readString(settings.resolve("RpgModuleDemoSettings.xml")));
    }
}
