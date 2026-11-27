package com.xenoamess.cyan_potion.base.mod;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModMetadataDiscoveryTest {
    private static final String VALID_LIBRARY = """
            {"id":"example-library","name":"Example Library","version":"1.0.0","library":true}
            """;

    @Test
    void invalidMetadataIsReportedWithItsDirectory(@TempDir Path mods) throws IOException {
        for (String contents : List.of("null", VALID_LIBRARY + "{}")) {
            Path candidate = writeMod(mods, "bad-mod", contents);

            ModLoadException failure = assertThrows(ModLoadException.class,
                    () -> ModContainer.loadFromDirectory(candidate));

            assertTrue(failure.getMessage().contains(candidate.toString()));
        }
    }

    @Test
    void discoveryAndLoadingContinuePastInvalidMetadata(@TempDir Path mods) throws Exception {
        writeMod(mods, "null-metadata", "null");
        writeMod(mods, "trailing-metadata", VALID_LIBRARY + "{}");
        writeMod(mods, "valid-metadata", VALID_LIBRARY);
        try (ModManager manager = new ModManager(mods)) {
            manager.initialize();
            List<ModContainer> discovered = manager.discoverMods();

            assertEquals(List.of("example-library"), discovered.stream().map(ModContainer::getId).toList());
            manager.loadMods(discovered);
            assertEquals(ModState.LOADED, manager.getMod("example-library").getState());
        }
    }

    private static Path writeMod(Path mods, String directory, String contents) throws IOException {
        Path mod = Files.createDirectories(mods.resolve(directory));
        Files.writeString(mod.resolve("mod.json"), contents);
        return mod;
    }
}
