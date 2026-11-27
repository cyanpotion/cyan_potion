package com.xenoamess.cyan_potion.base.mod;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModDependencyMetadataTest {
    @Test
    void nullDependencyListActsLikeAnOmittedList(@TempDir Path directory) throws Exception {
        writeLibrary(directory, "library", "null");
        writeLibrary(directory, "addon", "[\"library\"]");
        try (ModManager manager = new ModManager(directory)) {
            manager.initialize();
            List<ModContainer> discovered = manager.discoverMods().stream()
                    .sorted(Comparator.comparing(ModContainer::getId)).toList();

            assertEquals(List.of("addon", "library"), discovered.stream().map(ModContainer::getId).toList());
            manager.loadMods(discovered);

            assertEquals(ModState.LOADED, manager.getMod("library").getState());
            assertEquals(ModState.LOADED, manager.getMod("addon").getState());
        }
    }

    @Test
    void nullDependencyElementIsRejectedDuringDiscovery(@TempDir Path directory) throws Exception {
        Path invalid = writeLibrary(directory, "broken", "[null]");
        writeLibrary(directory, "healthy", "[]");
        ModLoadException failure = assertThrows(ModLoadException.class, () -> ModContainer.loadFromDirectory(invalid));
        assertTrue(failure.getMessage().contains(invalid.toString()));

        try (ModManager manager = new ModManager(directory)) {
            manager.initialize();
            assertEquals(List.of("healthy"), manager.discoverMods().stream().map(ModContainer::getId).toList());
        }
    }

    private static Path writeLibrary(Path root, String id, String dependencies) throws IOException {
        Path directory = Files.createDirectories(root.resolve(id));
        Files.writeString(directory.resolve("mod.json"), """
                {"id":"%s","name":"Example Library","version":"1.0.0","library":true,"dependencies":%s}
                """.formatted(id, dependencies));
        return directory;
    }
}
