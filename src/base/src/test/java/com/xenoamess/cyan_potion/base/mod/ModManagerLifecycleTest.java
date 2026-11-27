package com.xenoamess.cyan_potion.base.mod;

import groovy.lang.GroovyObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static com.xenoamess.cyan_potion.base.DataCenter.getObjectMapper;
import static org.junit.jupiter.api.Assertions.assertAll;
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

    @Test
    void defaultEnableStartsRequiredServicesBeforeDependentInitializers(@TempDir Path directory) throws Exception {
        var provider = writeActivationMod(directory, "activation-service", "ActivationService", true, """
                private static final List<String> order = []
                static boolean available

                static void record(String id) {
                    order.add(id)
                }

                static String readService() {
                    if (!available) {
                        throw new IllegalStateException('service is not initialized')
                    }
                    return 'service-ready'
                }

                void init() {
                    available = true
                    record('activation-service')
                }

                List<String> observedOrder() {
                    return order
                }
                """);
        var consumer = writeActivationMod(directory, "activation-consumer", "ActivationConsumer", true, """
                String result

                void init() {
                    result = ActivationService.readService()
                    ActivationService.record('activation-consumer')
                }
                """, "activation-service@1.0.0", "manual-only");
        var manual = writeActivationMod(directory, "manual-only", "ManualOnly", false, """
                void init() {
                    ActivationService.record('manual-only')
                }
                """);
        var soloA = writeActivationMod(directory, "solo-a", "SoloA", true, """
                void init() {
                    ActivationService.record('solo-a')
                }
                """);
        var soloB = writeActivationMod(directory, "solo-b", "SoloB", true, """
                void init() {
                    ActivationService.record('solo-b')
                }
                """);

        try (var manager = new ModManager(directory)) {
            manager.initialize();
            manager.loadMods(List.of(provider, manual, consumer, soloA, soloB));
            List<String> independentOrder = manager.getAllMods().stream().map(ModContainer::getId)
                    .filter(id -> id.startsWith("solo-")).toList();

            manager.enableDefaultMods();

            var service = (GroovyObject) provider.getInstances().get("ActivationService");
            List<?> order = (List<?>) service.invokeMethod("observedOrder", null);
            assertAll(
                    () -> assertEquals(ModState.ACTIVE, provider.getState()),
                    () -> assertEquals(ModState.ACTIVE, consumer.getState()),
                    () -> {
                        var entry = assertInstanceOf(GroovyObject.class,
                                consumer.getInstances().get("ActivationConsumer"));
                        assertEquals("service-ready", entry.getProperty("result"));
                    },
                    () -> assertEquals(List.of("activation-service", "activation-consumer"),
                            order.stream().filter(id -> id.toString().startsWith("activation-")).toList()),
                    () -> assertEquals(independentOrder,
                            order.stream().filter(id -> id.toString().startsWith("solo-")).toList()),
                    () -> assertEquals(ModState.LOADED, manual.getState()));
            manager.enableDefaultMods();
            assertEquals(4, order.size());
        }
    }

    @Test
    void defaultEnableStillAttemptsTheSnapshotIfLoadedMetadataFormsACycle(@TempDir Path directory) throws Exception {
        var first = new ModContainer(metadata("first"), directory);
        var second = new ModContainer(metadata("second"), directory);
        second.getMetadata().setDependencies(List.of("first"));
        try (var manager = new ModManager(directory)) {
            manager.loadMods(List.of(second, first));
            first.getMetadata().setDependencies(List.of("second"));

            manager.enableDefaultMods();

            assertEquals(ModState.ACTIVE, first.getState());
            assertEquals(ModState.ACTIVE, second.getState());
        }
    }

    private static ModContainer writeActivationMod(Path root, String id, String className, boolean enabledByDefault,
                                                   String body, String... dependencies) throws Exception {
        Path directory = Files.createDirectory(root.resolve(id));
        Files.writeString(directory.resolve("mod.json"), getObjectMapper().writeValueAsString(Map.of(
                "id", id,
                "version", "1.0.0",
                "entryPoint", className,
                "enabledByDefault", enabledByDefault,
                "dependencies", List.of(dependencies))));
        Files.writeString(directory.resolve(className + ".groovy"), """
                import com.xenoamess.cyan_potion.base.mod.annotation.Mod

                @Mod(id = '%s', version = '1.0.0')
                class %s {
                %s
                }
                """.formatted(id, className, body.indent(4).stripTrailing()));
        return ModContainer.loadFromDirectory(directory);
    }

    private static ModMetadata metadata(String id) {
        ModMetadata metadata = new ModMetadata();
        metadata.setId(id);
        metadata.setVersion("1.0.0");
        return metadata;
    }
}
