package com.xenoamess.cyan_potion.base.mod;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModManagerEnableCleanupTest {
    @Test
    void failureCleansUpAllCreatedEntries(@TempDir Path directory) throws Exception {
        writeEntry(directory, "FirstEntry", "", "throw new IllegalArgumentException('cleanup failure')");
        writeEntry(directory, "SecondEntry", "throw new IllegalStateException('init failure')", "");
        ModMetadata metadata = new ModMetadata();
        metadata.setId("partial-enable");
        metadata.setVersion("1.0.0");
        metadata.setEntryPoints(List.of("FirstEntry", "SecondEntry"));
        ModContainer mod = new ModContainer(metadata, directory);

        try (ModManager manager = new ModManager(directory)) {
            manager.loadMod(mod);
            List<Class<?>> classes = List.copyOf(mod.getLoadedClasses());

            ModLoadException failure = assertThrows(ModLoadException.class, () -> manager.enableMod(mod.getId()));

            InvocationTargetException initializer = assertInstanceOf(InvocationTargetException.class, failure.getCause());
            assertEquals("init failure", initializer.getTargetException().getMessage());
            assertSame(initializer, mod.getErrorCause());
            assertEquals(ModState.ERROR, mod.getState());
            assertFalse(mod.isEnabled());
            assertTrue(mod.getInstances().isEmpty());
            assertCleanupCalls(classes);

            manager.unloadMod(mod.getId());

            assertEquals(ModState.UNLOADED, mod.getState());
            assertCleanupCalls(classes);
        }
    }

    private static void assertCleanupCalls(List<Class<?>> classes) throws ReflectiveOperationException {
        for (Class<?> entry : classes) {
            assertEquals(1, entry.getMethod("getCleanupCalls").invoke(null), entry.getSimpleName());
        }
    }

    private static void writeEntry(Path directory, String className, String init, String cleanup) throws IOException {
        Files.writeString(directory.resolve(className + ".groovy"), """
                import com.xenoamess.cyan_potion.base.mod.annotation.Mod

                @Mod(id = 'partial-enable', version = '1.0.0')
                class %s {
                    static int cleanupCalls

                    void init() {
                        %s
                    }

                    void cleanup() {
                        cleanupCalls++
                        %s
                    }
                }
                """.formatted(className, init, cleanup));
    }
}
