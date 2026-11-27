package com.xenoamess.cyan_potion.base.mod;

import groovy.lang.GroovyObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ModManagerReloadTest {
    private static final String MOD_ID = "example-mod";

    @Test
    void reloadRejectsNullMetadataWithoutStoppingTheMod(@TempDir Path directory) throws Exception {
        assertReloadPreservesActiveMod(directory, "null");
    }

    @Test
    void reloadRejectsRenamedMetadataWithoutPublishingAnotherMod(@TempDir Path directory) throws Exception {
        assertReloadPreservesActiveMod(directory, metadata("different-id", "1.1.0"));
    }

    @Test
    void reloadChecksDependenciesWithoutStoppingTheMod(@TempDir Path directory) throws Exception {
        assertReloadPreservesActiveMod(directory, """
                {"id":"example-mod","name":"Example Mod","version":"1.1.0",
                "entryPoint":"ReloadEntry","dependencies":["missing-library"]}
                """);
    }

    @Test
    void reloadRejectsSelfDependencyWithoutStoppingTheMod(@TempDir Path directory) throws Exception {
        assertReloadPreservesActiveMod(directory, """
                {"id":"example-mod","name":"Example Mod","version":"1.1.0",
                "entryPoint":"ReloadEntry","dependencies":["example-mod"]}
                """);
    }

    @Test
    void reloadCompilesEntryPointWithoutStoppingTheMod(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("BrokenEntry.groovy"), "class BrokenEntry {");
        assertReloadPreservesActiveMod(directory, """
                {"id":"example-mod","name":"Example Mod","version":"1.1.0","entryPoint":"BrokenEntry"}
                """);
    }

    private static void assertReloadPreservesActiveMod(Path directory, String invalidReplacement) throws Exception {
        Path metadataFile = Files.writeString(directory.resolve("mod.json"), metadata(MOD_ID, "1.0.0"));
        Files.writeString(directory.resolve("ReloadEntry.groovy"), """
                import com.xenoamess.cyan_potion.base.mod.annotation.Mod

                @Mod(id = 'example-mod', version = '1.0.0')
                class ReloadEntry {
                    int cleanupCalls

                    void cleanup() {
                        cleanupCalls++
                    }
                }
                """);

        try (ModManager manager = new ModManager(directory)) {
            ModContainer original = ModContainer.loadFromDirectory(directory);
            manager.loadMod(original);
            manager.enableMod(MOD_ID);
            GroovyObject originalInstance = (GroovyObject) original.getInstances().get("ReloadEntry");

            Files.writeString(metadataFile, invalidReplacement);
            assertThrows(ModLoadException.class, () -> manager.reloadMod(MOD_ID));
            assertSame(original, manager.getMod(MOD_ID));
            assertSame(originalInstance, original.getInstances().get("ReloadEntry"));
            assertEquals(ModState.ACTIVE, original.getState());
            assertEquals(0, originalInstance.getProperty("cleanupCalls"));
            assertNull(manager.getMod("different-id"));

            Files.writeString(metadataFile, metadata(MOD_ID, "1.1.0"));
            manager.reloadMod(MOD_ID);
            ModContainer replacement = manager.getMod(MOD_ID);

            assertNotSame(original, replacement);
            assertEquals(ModState.ACTIVE, replacement.getState());
            assertEquals("1.1.0", replacement.getVersion());
            assertEquals(1, originalInstance.getProperty("cleanupCalls"));
        }
    }

    private static String metadata(String id, String version) {
        return """
                {"id":"%s","name":"Example Mod","version":"%s","entryPoint":"ReloadEntry"}
                """.formatted(id, version);
    }
}
