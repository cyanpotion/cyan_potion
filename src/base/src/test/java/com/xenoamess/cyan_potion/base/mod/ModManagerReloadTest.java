package com.xenoamess.cyan_potion.base.mod;

import groovy.lang.GroovyObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void defaultEnabledSettingDoesNotActivateALoadedModDuringReload(@TempDir Path directory) throws Exception {
        writeMod(directory);

        try (ModManager manager = new ModManager(directory)) {
            ModContainer original = ModContainer.loadFromDirectory(directory);
            assertTrue(original.getMetadata().isEnabledByDefault());
            assertFalse(original.isEnabled());
            manager.loadMod(original);
            assertEquals(ModState.LOADED, original.getState());
            assertFalse(original.isEnabled());

            manager.reloadMod(MOD_ID);
            ModContainer replacement = manager.getMod(MOD_ID);

            assertNotSame(original, replacement);
            assertEquals(ModState.LOADED, replacement.getState());
            assertFalse(replacement.isEnabled());
            manager.enableDefaultMods();
            assertEquals(ModState.ACTIVE, replacement.getState());
            assertTrue(replacement.isEnabled());
        }
    }

    @Test
    void reloadRejectsAnIndirectDependencyCycleBeforeStoppingTheMod(@TempDir Path directory) throws Exception {
        Path modDirectory = Files.createDirectories(directory.resolve(MOD_ID));
        Path modMetadata = writeMod(modDirectory);
        writeLibrary(directory, "middle", "[\"example-mod@1.0.0\"]");
        writeLibrary(directory, "leaf", "[\"middle\"]");

        try (var manager = new ModManager(directory)) {
            manager.initialize();
            manager.loadAllMods();
            manager.enableMod(MOD_ID);
            ModContainer original = manager.getMod(MOD_ID);
            GroovyObject originalInstance = (GroovyObject) original.getInstances().get("ReloadEntry");
            ModContainer leaf = manager.getMod("leaf");

            Files.writeString(modMetadata, """
                    {"id":"example-mod","version":"1.1.0","entryPoint":"ReloadEntry","dependencies":["leaf@1.0.0"]}
                    """);
            assertAll(
                    () -> {
                        var failure = assertThrows(ModLoadException.class, () -> manager.reloadMod(MOD_ID));
                        assertTrue(failure.getMessage().contains("Circular dependency"));
                    },
                    () -> assertSame(original, manager.getMod(MOD_ID)),
                    () -> assertSame(originalInstance, original.getInstances().get("ReloadEntry")),
                    () -> assertEquals(ModState.ACTIVE, original.getState()),
                    () -> assertEquals(0, originalInstance.getProperty("cleanupCalls")));

            writeLibrary(directory, "middle", "[]");
            manager.reloadMod("middle");
            manager.reloadMod(MOD_ID);

            ModContainer replacement = manager.getMod(MOD_ID);
            assertNotSame(original, replacement);
            assertEquals(ModState.ACTIVE, replacement.getState());
            assertEquals("1.1.0", replacement.getVersion());
            assertEquals(1, originalInstance.getProperty("cleanupCalls"));
            assertSame(leaf, manager.getMod("leaf"));
        }
    }

    @Test
    void reloadChecksTheVersionRequirementsOfActiveDependents(@TempDir Path directory) throws Exception {
        Path providerMetadata = writeMod(Files.createDirectories(directory.resolve(MOD_ID)));
        String dependentId = "consumer";
        Path dependentMetadata = writeMod(Files.createDirectories(directory.resolve(dependentId)),
                dependentId, "[\"example-mod@1.0.0\"]");

        try (var manager = new ModManager(directory)) {
            manager.initialize();
            manager.loadAllMods();
            manager.enableMod(MOD_ID);
            manager.enableMod(dependentId);
            ModContainer original = manager.getMod(MOD_ID);
            GroovyObject originalInstance = (GroovyObject) original.getInstances().get("ReloadEntry");
            ModContainer dependent = manager.getMod(dependentId);
            GroovyObject dependentInstance = (GroovyObject) dependent.getInstances().get("ReloadEntry");

            Files.writeString(providerMetadata, metadata(MOD_ID, "1.1.0"));
            assertAll(
                    () -> {
                        var failure = assertThrows(ModLoadException.class, () -> manager.reloadMod(MOD_ID));
                        assertTrue(failure.getMessage().contains("consumer requires example-mod@1.0.0"));
                        assertTrue(failure.getMessage().contains("1.1.0"));
                    },
                    () -> assertSame(original, manager.getMod(MOD_ID)),
                    () -> assertEquals(ModState.ACTIVE, original.getState()),
                    () -> assertSame(originalInstance, original.getInstances().get("ReloadEntry")),
                    () -> assertEquals(0, originalInstance.getProperty("cleanupCalls")),
                    () -> assertSame(dependent, manager.getMod(dependentId)),
                    () -> assertEquals(ModState.ACTIVE, dependent.getState()),
                    () -> assertSame(dependentInstance, dependent.getInstances().get("ReloadEntry")),
                    () -> assertEquals(0, dependentInstance.getProperty("cleanupCalls")));

            Files.writeString(dependentMetadata, metadata(dependentId, "1.0.0", "[\"example-mod@[1.0.0,1.1.0]\"]"));
            manager.reloadMod(dependentId);
            ModContainer compatibleDependent = manager.getMod(dependentId);
            GroovyObject compatibleInstance = (GroovyObject) compatibleDependent.getInstances().get("ReloadEntry");
            manager.reloadMod(MOD_ID);
            ModContainer provider = manager.getMod(MOD_ID);
            GroovyObject providerInstance = (GroovyObject) provider.getInstances().get("ReloadEntry");
            assertNotSame(original, provider);
            assertEquals("1.1.0", provider.getVersion());
            assertEquals(ModState.ACTIVE, provider.getState());
            assertEquals(1, originalInstance.getProperty("cleanupCalls"));

            Files.writeString(providerMetadata, metadata(MOD_ID, "1.1.1"));
            var failure = assertThrows(ModLoadException.class, () -> manager.reloadMod(MOD_ID));
            assertTrue(failure.getMessage().contains("consumer requires example-mod@[1.0.0,1.1.0]"));
            assertSame(provider, manager.getMod(MOD_ID));
            assertSame(providerInstance, provider.getInstances().get("ReloadEntry"));
            assertEquals(ModState.ACTIVE, provider.getState());
            assertEquals(0, providerInstance.getProperty("cleanupCalls"));
            assertSame(compatibleDependent, manager.getMod(dependentId));
            assertSame(compatibleInstance, compatibleDependent.getInstances().get("ReloadEntry"));
            assertEquals(ModState.ACTIVE, compatibleDependent.getState());
            assertEquals(0, compatibleInstance.getProperty("cleanupCalls"));
        }
    }

    private static void writeLibrary(Path directory, String id, String dependencies) throws Exception {
        Path library = Files.createDirectories(directory.resolve(id));
        Files.writeString(library.resolve("mod.json"), """
                {"id":"%s","version":"1.0.0","library":true,"dependencies":%s}
                """.formatted(id, dependencies));
    }

    private static void assertReloadPreservesActiveMod(Path directory, String invalidReplacement) throws Exception {
        Path metadataFile = writeMod(directory);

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

    private static Path writeMod(Path directory) throws Exception {
        return writeMod(directory, MOD_ID, "[]");
    }

    private static Path writeMod(Path directory, String id, String dependencies) throws Exception {
        Files.writeString(directory.resolve("ReloadEntry.groovy"), """
                import com.xenoamess.cyan_potion.base.mod.annotation.Mod

                @Mod(id = '%s', version = '1.0.0')
                class ReloadEntry {
                    int cleanupCalls

                    void cleanup() {
                        cleanupCalls++
                    }
                }
                """.formatted(id));
        return Files.writeString(directory.resolve("mod.json"), metadata(id, "1.0.0", dependencies));
    }

    private static String metadata(String id, String version) {
        return metadata(id, version, "[]");
    }

    private static String metadata(String id, String version, String dependencies) {
        return """
                {"id":"%s","name":"Example Mod","version":"%s","entryPoint":"ReloadEntry","dependencies":%s}
                """.formatted(id, version, dependencies);
    }
}
