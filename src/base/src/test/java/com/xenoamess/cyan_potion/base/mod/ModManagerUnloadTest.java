package com.xenoamess.cyan_potion.base.mod;

import groovy.lang.GroovyObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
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
    void shutdownKeepsServicesAvailableWhileTheirDependentsCleanUp(@TempDir Path directory) throws Exception {
        writeShutdownEntry(directory, "provider", "ServiceEntry", "[]", "");
        writeShutdownEntry(directory, "bridge", "BridgeEntry", "[\"provider@1.0.0\"]",
                "cleanupResult = dependency.readService()");
        writeShutdownEntry(directory, "consumer", "ConsumerEntry", "[\"bridge\"]",
                "cleanupResult = dependency.readService()");
        writeShutdownEntry(directory, "solo-b", "FailingEntry", "[]",
                "throw new IllegalStateException('cleanup rejected')");
        writeShutdownEntry(directory, "solo-a", "SoloEntry", "[]", "");

        List<String> dependentFirst = List.of("consumer", "bridge", "provider");
        List<String> cleanupOrder = new ArrayList<>();
        try (var manager = new ModManager(directory)) {
            manager.initialize();
            manager.loadAllMods();
            List<ModContainer> loaded = List.copyOf(manager.getAllMods());
            List<String> independentOrder = loaded.stream().map(ModContainer::getId)
                    .filter(id -> !dependentFirst.contains(id)).toList();
            for (ModContainer mod : loaded) {
                manager.enableMod(mod.getId());
                shutdownInstance(mod).setProperty("cleanupOrder", cleanupOrder);
            }
            GroovyObject service = shutdownInstance(manager.getMod("provider"));
            GroovyObject bridge = shutdownInstance(manager.getMod("bridge"));
            GroovyObject consumer = shutdownInstance(manager.getMod("consumer"));
            bridge.setProperty("dependency", service);
            consumer.setProperty("dependency", bridge);

            manager.shutdown();
            assertAll(
                    () -> assertEquals(dependentFirst, cleanupOrder.stream().filter(dependentFirst::contains).toList()),
                    () -> assertEquals("provider", bridge.getProperty("cleanupResult")),
                    () -> assertEquals("bridge", consumer.getProperty("cleanupResult")),
                    () -> assertEquals(independentOrder,
                            cleanupOrder.stream().filter(id -> !dependentFirst.contains(id)).toList()),
                    () -> assertTrue(manager.getAllMods().isEmpty()),
                    () -> assertTrue(loaded.stream().allMatch(mod -> mod.getState() == ModState.UNLOADED)),
                    () -> assertFalse(manager.isInitialized()));
            manager.shutdown();
            assertEquals(loaded.size(), cleanupOrder.size());
        }
    }

    @Test
    void shutdownStillCleansUpWhenLoadedMetadataFormsACycle(@TempDir Path directory) throws Exception {
        writeShutdownEntry(directory, "provider", "ServiceEntry", "[]", "");
        writeShutdownEntry(directory, "consumer", "ConsumerEntry", "[\"provider\"]", "");
        List<String> cleanupOrder = new ArrayList<>();

        try (var manager = new ModManager(directory)) {
            manager.initialize();
            manager.loadAllMods();
            List<ModContainer> loaded = List.copyOf(manager.getAllMods());
            for (ModContainer mod : loaded) {
                manager.enableMod(mod.getId());
                shutdownInstance(mod).setProperty("cleanupOrder", cleanupOrder);
            }
            manager.getMod("provider").getMetadata().setDependencies(List.of("consumer"));

            manager.shutdown();

            assertEquals(loaded.stream().map(ModContainer::getId).toList(), cleanupOrder);
            assertTrue(manager.getAllMods().isEmpty());
        }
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

    @Test
    void cleanupCanRequestTheSameDisableWithoutRunningAgain(@TempDir Path directory) throws Exception {
        try (var manager = new ModManager(directory)) {
            ModContainer mod = startMod(manager, directory);
            GroovyObject original = entryInstance(mod);
            List<ModState> cleanupStates = new ArrayList<>();
            original.setProperty("cleanupAction", (Runnable) () -> {
                cleanupStates.add(mod.getState());
                manager.disableMod(mod.getId());
            });

            manager.disableMod(mod.getId());

            assertAll(
                    () -> assertEquals(1, original.getProperty("cleanupCalls")),
                    () -> assertEquals(List.of(ModState.UNLOADING), cleanupStates),
                    () -> assertEquals(ModState.DISABLED, mod.getState()),
                    () -> assertTrue(mod.getInstances().isEmpty()),
                    () -> assertSame(mod, manager.getMod(mod.getId())));
            manager.enableMod(mod.getId());
            assertEquals(ModState.ACTIVE, mod.getState());
            assertNotSame(original, entryInstance(mod));
            assertEquals(1, entryInstance(mod).getProperty("initCalls"));
        }
    }

    @Test
    void cleanupCanUnloadTheModWithoutSkippingOtherEntries(@TempDir Path directory) throws Exception {
        try (var manager = new ModManager(directory)) {
            ModContainer mod = startMod(manager, directory, "CleanupEntry", "OtherCleanupEntry");
            List<GroovyObject> entries = mod.getInstances().values().stream().map(GroovyObject.class::cast).toList();
            entries.get(0).setProperty("cleanupAction", (Runnable) () -> manager.unloadMod(mod.getId()));

            assertAll(
                    () -> assertDoesNotThrow(() -> manager.disableMod(mod.getId())),
                    () -> assertEquals(1, entries.get(0).getProperty("cleanupCalls")),
                    () -> assertEquals(1, entries.get(1).getProperty("cleanupCalls")),
                    () -> assertEquals(ModState.UNLOADED, mod.getState()),
                    () -> assertTrue(mod.getLoadedClasses().isEmpty()),
                    () -> assertTrue(mod.getInstances().isEmpty()),
                    () -> assertNull(manager.getMod(mod.getId())));
        }
    }

    private static ModContainer startMod(ModManager manager, Path directory) throws Exception {
        return startMod(manager, directory, "CleanupEntry");
    }

    private static ModContainer startMod(ModManager manager, Path directory, String... entryPoints) throws Exception {
        for (String entryPoint : entryPoints) {
            Files.writeString(directory.resolve(entryPoint + ".groovy"), """
                    import com.xenoamess.cyan_potion.base.mod.annotation.Mod

                    @Mod(id = 'cleanup', version = '1.0.0')
                    class %s {
                        int initCalls
                        int cleanupCalls
                        Runnable cleanupAction

                        void init() {
                            initCalls++
                        }

                        void cleanup() {
                            cleanupCalls++
                            if (cleanupCalls == 1) {
                                cleanupAction?.run()
                            }
                        }
                    }
                    """.formatted(entryPoint));
        }
        ModMetadata metadata = new ModMetadata();
        metadata.setId("cleanup");
        metadata.setVersion("1.0.0");
        metadata.setEntryPoints(List.of(entryPoints));
        ModContainer mod = new ModContainer(metadata, directory);
        manager.loadMod(mod);
        manager.enableMod(mod.getId());
        assertEquals(ModState.ACTIVE, mod.getState());
        return mod;
    }

    private static GroovyObject entryInstance(ModContainer mod) {
        return (GroovyObject) mod.getInstances().get("CleanupEntry");
    }

    private static GroovyObject shutdownInstance(ModContainer mod) {
        return (GroovyObject) mod.getInstances().get(mod.getMetadata().getEntryPoint());
    }

    private static void writeShutdownEntry(Path root, String id, String className, String dependencies, String cleanup)
            throws Exception {
        Path directory = Files.createDirectories(root.resolve(id));
        Files.writeString(directory.resolve("mod.json"), """
                {"id":"%s","version":"1.0.0","entryPoint":"%s","dependencies":%s}
                """.formatted(id, className, dependencies));
        Files.writeString(directory.resolve(className + ".groovy"), """
                import com.xenoamess.cyan_potion.base.mod.annotation.Mod

                @Mod(id = '%s', version = '1.0.0')
                class %s {
                    List<String> cleanupOrder
                    Object dependency
                    String cleanupResult
                    boolean running

                    void init() {
                        running = true
                    }

                    String readService() {
                        if (!running) {
                            throw new IllegalStateException('service closed')
                        }
                        return '%s'
                    }

                    void cleanup() {
                        cleanupOrder.add('%s')
                        running = false
                        %s
                    }
                }
                """.formatted(id, className, id, id, cleanup));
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
