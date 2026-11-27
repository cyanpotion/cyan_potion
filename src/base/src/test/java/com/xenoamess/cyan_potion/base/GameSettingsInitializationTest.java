package com.xenoamess.cyan_potion.base;

import com.xenoamess.cyan_potion.base.setting_file.SettingFileParsers;
import com.xenoamess.x8l.X8lTree;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.system.Configuration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
    void inspectingSettingsPreservesLwjglDebugOptions() throws IOException {
        List<Configuration<?>> options = List.of(Configuration.DEBUG, Configuration.DEBUG_LOADER,
                Configuration.DEBUG_STREAM, Configuration.DEBUG_MEMORY_ALLOCATOR,
                Configuration.DEBUG_MEMORY_ALLOCATOR_INTERNAL, Configuration.DEBUG_STACK, Configuration.DEBUG_FUNCTIONS);
        var before = options.stream().map(Configuration::get).toList();
        var restore = options.stream().map(GameSettingsInitializationTest::restoreOption).toList();
        try {
            for (boolean debug : List.of(false, true)) {
                var tree = X8lTree.load("""
                        <settingFile settingFormatVersion=0.3.0>
                            <debug=%s>>
                        >
                        """.formatted(debug ? 1 : 0));
                tree.trimForce();

                assertEquals(debug, SettingFileParsers.parse(tree).isDebug());
                assertEquals(before, options.stream().map(Configuration::get).toList());
            }
        } finally {
            restore.forEach(Runnable::run);
        }
    }

    private static <T> Runnable restoreOption(Configuration<T> option) {
        T value = option.get();
        return () -> option.set(value);
    }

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
    void readsFrameRateWithSurroundingWhitespace(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("engine-settings.x8l");
        String paddedRate = " 60 ";
        Files.writeString(file, BASE_SETTINGS.replace("maxFPS=30", "maxFPS=" + X8lTree.transcodeValue(paddedRate)));
        try (var manager = managerFor(file)) {
            manager.initGameSettings();
            var settings = manager.getDataCenter().getGameSettings();
            assertEquals(60, settings.getMaxFPS());
            assertEquals(paddedRate, settings.getCommonSettings().get("maxFPS"));

            for (String invalidRate : List.of("6 0", "2147483648")) {
                Files.writeString(file, BASE_SETTINGS.replace("maxFPS=30",
                        "maxFPS=" + X8lTree.transcodeValue(invalidRate)));
                var failure = assertThrows(IllegalStateException.class, manager::initGameSettings);
                assertInstanceOf(NumberFormatException.class, failure.getCause());
                assertSame(settings, manager.getDataCenter().getGameSettings());
            }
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
