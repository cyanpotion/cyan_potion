package com.xenoamess.cyan_potion.base;

import com.xenoamess.x8l.X8lTree;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameSettingsInitializationTest {
    private static final String BASE_SETTINGS = """
            <settingFile settingFormatVersion=0.3.0>
                <commonSettings gameName=base maxFPS=30>>
                <views logicWindowWidth=640 logicWindowHeight=480>>
            >
            """;

    @Test
    void mergesAllPatchSectionsWithoutReparentingCallerNodes(@TempDir Path directory) throws IOException {
        Path file = Files.writeString(directory.resolve("engine-settings.x8l"), BASE_SETTINGS);
        var patch = X8lTree.load("""
                <commonSettings gameName=patched maxFPS=45>>
                <views logicWindowWidth=720>>
                <commonSettings maxFPS=75>>
                <specialSettings noConsoleThread=1>>
                """);
        var patchNodes = patch.getRoot().getContentNodesFromChildren();

        try (var manager = managerFor(file)) {
            manager.getDataCenter().setPatchSettingsTree(patch);
            for (int i = 0; i < 2; i++) {
                manager.initGameSettings();

                var settings = manager.getDataCenter().getGameSettings();
                assertEquals("patched", settings.getGameName());
                assertEquals(75, settings.getMaxFPS());
                assertEquals(720, settings.getLogicWindowWidth());
                assertEquals(480, settings.getLogicWindowHeight());
                assertTrue(settings.isNoConsoleThread());
                for (var node : patchNodes) {
                    assertSame(patch.getRoot(), node.getParent());
                }
                assertNotSame(patchNodes.get(0),
                        settings.getSettingTree().getRoot().getContentNodesFromChildrenThatNameIs("settingFile")
                                .get(0).getContentNodesFromChildrenThatNameIs("commonSettings").get(1));
            }

            manager.getDataCenter().setPatchSettingsTree(new X8lTree());
            manager.initGameSettings();
            assertEquals("base", manager.getDataCenter().getGameSettings().getGameName());
        }
    }

    @Test
    void reportsTheSettingFileAndLeavesLastSuccessfulSettingsOnFailure(@TempDir Path directory) throws IOException {
        Path file = Files.writeString(directory.resolve("engine-settings.x8l"), BASE_SETTINGS);
        try (var manager = managerFor(file)) {
            manager.initGameSettings();
            var lastSuccessful = manager.getDataCenter().getGameSettings();

            Files.writeString(file, "<settingFile settingFormatVersion=9.9.9>>");
            var unsupported = assertThrows(IllegalStateException.class, manager::initGameSettings);
            assertTrue(unsupported.getMessage().contains("engine-settings.x8l"));
            assertTrue(unsupported.getCause().getMessage().contains("9.9.9"));
            assertSame(lastSuccessful, manager.getDataCenter().getGameSettings());

            Files.writeString(file, "<settingFile>>");
            var noVersion = assertThrows(IllegalStateException.class, manager::initGameSettings);
            assertTrue(noVersion.getMessage().contains("engine-settings.x8l"));
            assertTrue(noVersion.getCause().getMessage().contains("settingFormatVersion"));
            assertSame(lastSuccessful, manager.getDataCenter().getGameSettings());

            Files.delete(file);
            var missing = assertThrows(IllegalStateException.class, manager::initGameSettings);
            assertTrue(missing.getMessage().contains("engine-settings.x8l"));
            assertSame(lastSuccessful, manager.getDataCenter().getGameSettings());
        }
    }

    private static GameManager managerFor(Path file) {
        return new GameManager(Map.of("SettingFilePath", file.toUri().toString()));
    }
}
