package com.xenoamess.cyan_potion.base.mod;

import groovy.lang.GroovyObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModManagerUnloadTest {
    @Test
    void unloadCleansUpAnActiveMod(@TempDir Path directory) throws Exception {
        try (ModManager manager = new ModManager(directory)) {
            ModContainer mod = startMod(manager, directory);
            GroovyObject instance = entryInstance(mod);

            manager.unloadMod(mod.getId());

            assertUnloaded(manager, mod, instance);
        }
    }

    @Test
    void unloadDoesNotRepeatCleanupForADisabledMod(@TempDir Path directory) throws Exception {
        try (ModManager manager = new ModManager(directory)) {
            ModContainer mod = startMod(manager, directory);
            GroovyObject instance = entryInstance(mod);

            manager.disableMod(mod.getId());
            assertEquals(ModState.DISABLED, mod.getState());
            assertEquals(1, instance.getProperty("cleanupCalls"));
            manager.unloadMod(mod.getId());

            assertUnloaded(manager, mod, instance);
        }
    }

    @Test
    void closingManagerCleansUpAnActiveMod(@TempDir Path directory) throws Exception {
        ModManager manager = new ModManager(directory);
        ModContainer mod;
        GroovyObject instance;
        try (manager) {
            mod = startMod(manager, directory);
            instance = entryInstance(mod);
        }

        assertUnloaded(manager, mod, instance);
    }

    @Test
    void disabledModCanStartWithAFreshInstance(@TempDir Path directory) throws Exception {
        try (ModManager manager = new ModManager(directory)) {
            ModContainer mod = startMod(manager, directory);
            GroovyObject first = entryInstance(mod);
            manager.disableMod(mod.getId());
            assertTrue(mod.getInstances().isEmpty());

            manager.enableMod(mod.getId());
            GroovyObject restarted = entryInstance(mod);

            assertEquals(ModState.ACTIVE, mod.getState());
            assertTrue(mod.isEnabled());
            assertNotSame(first, restarted);
            assertSame(first.getClass(), restarted.getClass());
            assertEquals(1, first.getProperty("cleanupCalls"));
            assertEquals(1, restarted.getProperty("initCalls"));
            manager.enableMod(mod.getId());
            assertSame(restarted, entryInstance(mod));
            assertEquals(1, restarted.getProperty("initCalls"));
        }
    }

    private static ModContainer startMod(ModManager manager, Path directory) throws Exception {
        Files.writeString(directory.resolve("CleanupEntry.groovy"), """
                import com.xenoamess.cyan_potion.base.mod.annotation.Mod

                @Mod(id = 'cleanup', version = '1.0.0')
                class CleanupEntry {
                    int initCalls
                    int cleanupCalls

                    void init() {
                        initCalls++
                    }

                    void cleanup() {
                        cleanupCalls++
                    }
                }
                """);
        ModMetadata metadata = new ModMetadata();
        metadata.setId("cleanup");
        metadata.setVersion("1.0.0");
        metadata.setEntryPoint("CleanupEntry");
        ModContainer mod = new ModContainer(metadata, directory);
        manager.loadMod(mod);
        manager.enableMod(mod.getId());
        assertEquals(ModState.ACTIVE, mod.getState());
        return mod;
    }

    private static GroovyObject entryInstance(ModContainer mod) {
        return (GroovyObject) mod.getInstances().get("CleanupEntry");
    }

    private static void assertUnloaded(ModManager manager, ModContainer mod, GroovyObject instance) {
        assertEquals(1, instance.getProperty("cleanupCalls"));
        assertEquals(ModState.UNLOADED, mod.getState());
        assertFalse(mod.isEnabled());
        assertTrue(mod.getInstances().isEmpty());
        assertTrue(mod.getLoadedClasses().isEmpty());
        assertNull(manager.getMod(mod.getId()));
        assertFalse(manager.getSandbox().isModThread());
    }
}
