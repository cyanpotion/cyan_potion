package com.xenoamess.cyan_potion.base.mod;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ModDependencyOrderTest {
    @Test
    void sortsDeepDependencyChainsAndStillReportsCycles(@TempDir Path directory) throws Exception {
        int depth = 20_000;
        List<ModContainer> chain = new ArrayList<>(depth);
        for (int index = 0; index < depth - 1; index++) {
            chain.add(library(directory, "mod-" + index, "mod-" + (index + 1) + "@1.0.0"));
        }
        ModContainer leaf = library(directory, "mod-" + (depth - 1));
        chain.add(leaf);

        try (var manager = new ModManager(directory)) {
            List<ModContainer> ordered = manager.resolveLoadOrder(chain);
            assertEquals(depth, ordered.size());
            for (int index = 0; index < depth; index++) {
                assertSame(chain.get(depth - 1 - index), ordered.get(index));
            }

            leaf.getMetadata().setDependencies(List.of("mod-0"));
            var failure = assertThrows(ModLoadException.class, () -> manager.resolveLoadOrder(chain));
            assertEquals("Circular dependency detected involving mod: mod-0", failure.getMessage());
        }
    }

    @Test
    void keepsDeclarationOrderAndLoadsWithSharedAndAlreadyInstalledDependencies(@TempDir Path directory)
            throws Exception {
        var entry = library(directory, "entry", "helper@[1.0.0,2.0.0]", "outside", "adapter");
        var unrelated = library(directory, "unrelated");
        var adapter = library(directory, "adapter", "shared", "shared@1.0.0");
        var helper = library(directory, "helper", "shared");
        var shared = library(directory, "shared");
        var outside = library(directory, "outside");
        var batch = List.of(entry, unrelated, adapter, helper, shared);

        try (var manager = new ModManager(directory)) {
            manager.initialize();
            manager.loadMod(outside);

            assertEquals(List.of(shared, helper, adapter, entry, unrelated), manager.resolveLoadOrder(batch));
            manager.loadMods(batch);
            assertEquals(6, manager.getAllMods().size());
            for (ModContainer mod : batch) {
                assertSame(mod, manager.getMod(mod.getId()));
                assertEquals(ModState.LOADED, mod.getState());
            }
        }
    }

    private static ModContainer library(Path directory, String id, String... dependencies) {
        var metadata = new ModMetadata();
        metadata.setId(id);
        metadata.setVersion("1.0.0");
        metadata.setLibrary(true);
        metadata.setDependencies(List.of(dependencies));
        return new ModContainer(metadata, directory.resolve(id));
    }
}
