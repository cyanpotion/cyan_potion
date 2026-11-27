package com.xenoamess.cyan_potion.base.mod;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModManagerDiscoveryTest {
    @Test
    void rejectsAnExistingFileAndAllowsInitializationToBeRetried(@TempDir Path directory) throws Exception {
        Path mods = Files.writeString(directory.resolve("mods"), "keep this file");
        try (var manager = new ModManager(mods)) {
            assertAll(
                    () -> {
                        var failure = assertThrows(FileAlreadyExistsException.class, manager::initialize);
                        assertEquals(mods, Path.of(failure.getFile()));
                    },
                    () -> assertFalse(manager.isInitialized()),
                    () -> assertThrows(IllegalStateException.class, manager::discoverMods),
                    () -> assertEquals("keep this file", Files.readString(mods)));

            Path backup = Files.move(mods, directory.resolve("mods.backup"));
            manager.initialize();
            assertTrue(manager.isInitialized());
            assertTrue(Files.isDirectory(mods));
            assertTrue(manager.discoverMods().isEmpty());
            assertEquals("keep this file", Files.readString(backup));

            writeLibrary(mods, "installed", "installed-library");
            manager.loadAllMods();
            assertEquals(Set.of("installed-library"), manager.getLoadedMods().keySet());
            assertEquals(ModState.LOADED, manager.getMod("installed-library").getState());
        }
    }

    @Test
    void initializesExistingAndNewEmptyDirectories(@TempDir Path directory) throws Exception {
        Path missing = directory.resolve("new").resolve("mods");
        for (Path mods : List.of(directory, missing)) {
            try (var manager = new ModManager(mods)) {
                manager.initialize();
                assertTrue(manager.isInitialized());
                assertTrue(Files.isDirectory(mods));
                assertTrue(manager.discoverMods().isEmpty());
                manager.loadAllMods();
                assertTrue(manager.getLoadedMods().isEmpty());
            }
        }
    }

    @Test
    void reportsBothDuplicateModDirectoriesBeforeLoadingAnything(@TempDir Path directory) throws Exception {
        Path first = writeLibrary(directory, "first", "duplicate-id");
        Path second = writeLibrary(directory, "second", "duplicate-id");
        writeLibrary(directory, "healthy", "independent-id");
        try (ModManager manager = new ModManager(directory)) {
            manager.initialize();

            ModLoadException failure = assertThrows(ModLoadException.class, manager::loadAllMods);

            assertTrue(failure.getMessage().contains("duplicate-id"));
            assertTrue(failure.getMessage().contains(first.toString()));
            assertTrue(failure.getMessage().contains(second.toString()));
            assertTrue(manager.getLoadedMods().isEmpty());

            Files.move(second.resolve("mod.json"), second.resolve("mod.json.disabled"));
            manager.loadAllMods();

            assertEquals(Set.of("duplicate-id", "independent-id"), manager.getLoadedMods().keySet());
        }
    }

    private static Path writeLibrary(Path root, String name, String id) throws IOException {
        Path directory = Files.createDirectories(root.resolve(name));
        Files.writeString(directory.resolve("mod.json"), """
                {"id":"%s","name":"Example Library","version":"1.0.0","library":true}
                """.formatted(id));
        return directory;
    }
}
