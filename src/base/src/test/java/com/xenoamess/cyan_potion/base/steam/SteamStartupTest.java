package com.xenoamess.cyan_potion.base.steam;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.x8l.X8lTree;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SteamStartupTest {
    @Test
    void continuesWithoutSteamWhenNativeLibrariesAreUnavailable(@TempDir Path directory)
            throws IOException, InterruptedException {
        Path emptyLibraryPath = Files.createDirectory(directory.resolve("empty-native-path"));
        Files.writeString(directory.resolve("steam_appid.txt"), "1");
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        String escaped = classpath.replace("\\", "\\\\").replace("\"", "\\\"");
        Path argfile = Files.writeString(directory.resolve("launch.args"), "-cp\n\"" + escaped + "\"\n");
        Path log = directory.resolve("steam-startup.log");
        Process probe = new ProcessBuilder(java.toString(), "-Djava.awt.headless=true", "-Djava.io.tmpdir=" + directory,
                "-Djava.library.path=" + emptyLibraryPath, "@" + argfile, MissingLibrariesProbe.class.getName())
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        try {
            assertTrue(probe.waitFor(20, TimeUnit.SECONDS), "Steam startup did not finish");
            String output = Files.readString(log);
            assertEquals(0, probe.exitValue(), output);
            assertTrue(output.contains("Steam startup continued without native libraries"), output);
        } finally {
            if (probe.isAlive()) {
                probe.destroyForcibly();
                probe.waitFor(5, TimeUnit.SECONDS);
            }
        }
    }

    public static final class MissingLibrariesProbe {
        public static void main(String[] args) {
            try (var manager = new GameManager()) {
                var settings = new GameSettings(new X8lTree());
                settings.setRunWithSteam(true);
                manager.getDataCenter().setGameSettings(settings);
                var steam = manager.getSteamManager();

                steam.init();

                if (settings.isRunWithSteam() || steam.isRunWithSteam()
                        || steam.getSteamUser() != null || steam.getSteamApps() != null) {
                    throw new AssertionError("Expected the offline Steam state");
                }
                System.out.println("Steam startup continued without native libraries");
            }
        }
    }
}
