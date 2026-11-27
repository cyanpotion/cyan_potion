package com.xenoamess.cyan_potion.base.mod;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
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

    @Test
    void requiresTheDeclaredExactVersionOrInclusiveRange(@TempDir Path directory) throws Exception {
        Path installed = writeLibrary(directory, "library", "1.10.0", "[]");
        try (var manager = new ModManager(directory)) {
            manager.initialize();
            manager.loadMod(ModContainer.loadFromDirectory(installed));
            for (String version : List.of("1.10.0", "[1.9.0,1.10.0]", "[1.10.0,2.0.0]")) {
                Path addon = writeLibrary(directory, "addon", dependencyVersion(version));
                manager.loadMod(ModContainer.loadFromDirectory(addon));
                assertEquals(ModState.LOADED, manager.getMod("addon").getState());
                manager.unloadMod("addon");
            }

            List<String> unmetRequirements = List.of("1.2.0", "[1.2.0,1.9.0]", "[1.9.0]");
            assertAll(unmetRequirements.stream().<Executable>map(version -> () -> {
                String modId = "addon-" + unmetRequirements.indexOf(version);
                Path addon = writeLibrary(directory, modId, dependencyVersion(version));
                ModContainer candidate = ModContainer.loadFromDirectory(addon);
                ModLoadException failure = assertThrows(ModLoadException.class, () -> manager.loadMod(candidate));
                assertTrue(failure.getMessage().contains(modId));
                assertTrue(failure.getMessage().contains("library@" + version));
                assertTrue(failure.getMessage().contains("1.10.0"));
                assertEquals(ModState.UNLOADED, candidate.getState());
                assertFalse(manager.isModLoaded(modId));
            }));
        }
    }

    @Test
    void rejectedDependencyVersionKeepsTheOriginalModActive(@TempDir Path directory) throws Exception {
        Path installed = writeLibrary(directory, "library", "1.10.0", "[]");
        Path addon = writeLibrary(directory, "addon", dependencyVersion("1.10.0"));
        try (var manager = new ModManager(directory)) {
            manager.initialize();
            manager.loadMod(ModContainer.loadFromDirectory(installed));
            ModContainer original = ModContainer.loadFromDirectory(addon);
            manager.loadMod(original);
            manager.enableMod("addon");
            writeLibrary(directory, "addon", dependencyVersion("1.2.0"));

            assertAll(
                    () -> assertThrows(ModLoadException.class, () -> manager.reloadMod("addon")),
                    () -> assertSame(original, manager.getMod("addon")),
                    () -> assertEquals(ModState.ACTIVE, original.getState()));
        }
    }

    private static String dependencyVersion(String version) {
        return "[\"library@" + version + "\"]";
    }

    private static Path writeLibrary(Path root, String id, String dependencies) throws IOException {
        return writeLibrary(root, id, "1.0.0", dependencies);
    }

    private static Path writeLibrary(Path root, String id, String version, String dependencies) throws IOException {
        Path directory = Files.createDirectories(root.resolve(id));
        Files.writeString(directory.resolve("mod.json"), """
                {"id":"%s","name":"Example Library","version":"%s","library":true,"dependencies":%s}
                """.formatted(id, version, dependencies));
        return directory;
    }
}
