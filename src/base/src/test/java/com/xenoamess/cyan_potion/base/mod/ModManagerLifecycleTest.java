package com.xenoamess.cyan_potion.base.mod;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModManagerLifecycleTest {
    @Test
    void missingEntryPointReportsCheckedFailure(@TempDir Path directory) {
        try (ModManager manager = new ModManager(directory)) {
            ModMetadata metadata = metadata("missing-entry");
            metadata.setEntryPoint("MissingEntry");
            ModContainer missing = new ModContainer(metadata, directory);

            ModLoadException exception = assertThrows(ModLoadException.class, () -> manager.loadMod(missing));

            assertEquals("Failed to load mod: missing-entry", exception.getMessage());
            assertSame(missing.getErrorCause(), exception.getCause());
            assertTrue(exception.getCause().getMessage().contains("MissingEntry"));
            assertEquals(ModState.ERROR, missing.getState());
            assertNull(manager.getMod(missing.getId()));
            assertFalse(manager.getSandbox().isModThread());
        }
    }

    @Test
    void defaultEnableContinuesAfterARealEntryPointFails(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("BrokenEntry.groovy"), """
                import com.xenoamess.cyan_potion.base.mod.annotation.Mod

                @Mod(id = 'broken', version = '1.0.0')
                class BrokenEntry {
                    void init() {
                        throw new IllegalStateException('fixture failure')
                    }
                }
                """);
        try (ModManager manager = new ModManager(directory)) {
            ModMetadata brokenMetadata = metadata("broken");
            brokenMetadata.setEntryPoint("BrokenEntry");
            ModContainer broken = new ModContainer(brokenMetadata, directory);
            ModContainer healthy = new ModContainer(metadata("healthy"), directory);
            manager.loadMod(broken);
            manager.loadMod(healthy);
            assertFalse(manager.getSandbox().isModThread());

            ModLoadException exception = assertThrows(ModLoadException.class, () -> manager.enableMod("broken"));
            assertEquals("Failed to enable mod: broken", exception.getMessage());
            assertSame(broken.getErrorCause(), exception.getCause());
            InvocationTargetException invocation = assertInstanceOf(InvocationTargetException.class, exception.getCause());
            assertEquals("fixture failure", invocation.getTargetException().getMessage());
            assertFalse(manager.getSandbox().isModThread());

            manager.enableDefaultMods();

            assertEquals(ModState.ERROR, broken.getState());
            assertEquals(ModState.ACTIVE, healthy.getState());
            assertFalse(manager.getSandbox().isModThread());
        }
    }

    private static ModMetadata metadata(String id) {
        ModMetadata metadata = new ModMetadata();
        metadata.setId(id);
        metadata.setVersion("1.0.0");
        return metadata;
    }
}
