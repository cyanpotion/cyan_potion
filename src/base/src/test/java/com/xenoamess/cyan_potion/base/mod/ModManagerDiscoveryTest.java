package com.xenoamess.cyan_potion.base.mod;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModManagerDiscoveryTest {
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
