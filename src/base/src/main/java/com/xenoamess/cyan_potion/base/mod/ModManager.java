/*
 * MIT License
 *
 * Copyright (c) 2025 XenoAmess
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.xenoamess.cyan_potion.base.mod;

import com.xenoamess.commons.version.Version;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Central manager for mod discovery, loading, and lifecycle management.
 * <p>
 * The ModManager is responsible for:
 * <ul>
 *   <li>Scanning the mod directory for mods</li>
 *   <li>Resolving and loading mod dependencies</li>
 *   <li>Managing mod lifecycle (load, enable, disable, unload)</li>
 *   <li>Providing access to loaded mods</li>
 *   <li>Error handling and recovery</li>
 * </ul>
 *
 * @author XenoAmess
 * @version 0.167.3-SNAPSHOT
 * @since 2025-03-22
 */
@Slf4j
public class ModManager implements AutoCloseable {

    /**
     * The default mods directory name.
     */
    public static final String DEFAULT_MODS_DIR = "mods";

    /**
     * Map of loaded mods by ID.
     */
    @Getter
    private final Map<String, ModContainer> loadedMods;

    /**
     * The Groovy script engine for compiling and executing mod code.
     */
    @Getter
    private final GroovyScriptEngine scriptEngine;

    /**
     * The security sandbox for mod execution.
     */
    @Getter
    private final GroovySandbox sandbox;

    /**
     * The mods directory.
     */
    @Getter
    private Path modsDirectory;

    /**
     * Whether the manager has been initialized.
     */
    @Getter
    private boolean initialized;

    /**
     * Creates a new ModManager with default settings.
     */
    public ModManager() {
        this(Paths.get(DEFAULT_MODS_DIR));
    }

    /**
     * Creates a new ModManager with the specified mods directory.
     *
     * @param modsDirectory the directory to scan for mods
     */
    public ModManager(Path modsDirectory) {
        this.loadedMods = new ConcurrentHashMap<>();
        this.modsDirectory = Objects.requireNonNull(modsDirectory, "modsDirectory cannot be null");
        this.sandbox = new GroovySandbox(modsDirectory.toFile());
        this.scriptEngine = new GroovyScriptEngine(ModManager.class.getClassLoader(), sandbox);
        this.initialized = false;
    }

    /**
     * Initializes the mod manager.
     * Creates the mods directory if it doesn't exist.
     *
     * @throws IOException if initialization fails
     */
    public void initialize() throws IOException {
        if (initialized) {
            return;
        }

        // Create mods directory if it doesn't exist
        if (!Files.exists(modsDirectory)) {
            Files.createDirectories(modsDirectory);
            log.info("Created mods directory: {}", modsDirectory.toAbsolutePath());
        }

        initialized = true;
        log.info("ModManager initialized");
    }

    /**
     * Discovers all mods in the mods directory.
     *
     * @return list of discovered mod containers
     */
    public List<ModContainer> discoverMods() {
        if (!initialized) {
            throw new IllegalStateException("ModManager not initialized");
        }

        List<ModContainer> discovered = new ArrayList<>();

        try (Stream<Path> paths = Files.list(modsDirectory)) {
            paths.filter(Files::isDirectory)
                    .forEach(modDir -> {
                        try {
                            ModContainer mod = ModContainer.loadFromDirectory(modDir);
                            discovered.add(mod);
                        } catch (ModLoadException e) {
                            log.warn("Failed to discover mod in: {}", modDir, e);
                        }
                    });
        } catch (IOException e) {
            log.error("Failed to scan mods directory: {}", modsDirectory, e);
        }

        log.info("Discovered {} mods", discovered.size());
        return discovered;
    }

    /**
     * Loads all discovered mods with dependency resolution.
     *
     * @throws ModLoadException if loading fails
     */
    public void loadAllMods() throws ModLoadException {
        List<ModContainer> discovered = discoverMods();
        loadMods(discovered);
    }

    /**
     * Loads mods with dependency resolution.
     *
     * @param mods the mods to load
     * @throws ModLoadException if loading fails
     */
    public void loadMods(List<ModContainer> mods) throws ModLoadException {
        // Sort by dependencies
        List<ModContainer> sorted = resolveLoadOrder(mods);

        for (ModContainer mod : sorted) {
            loadMod(mod);
        }
    }

    /**
     * Loads a single mod.
     *
     * @param mod the mod to load
     * @throws ModLoadException if loading fails
     */
    public void loadMod(ModContainer mod) throws ModLoadException {
        String modId = mod.getId();

        if (loadedMods.containsKey(modId)) {
            log.warn("Mod already loaded: {}", modId);
            return;
        }

        prepareMod(mod);
        loadedMods.put(modId, mod);
        log.info("Loaded mod: {} v{}", modId, mod.getVersion());
    }

    private void prepareMod(ModContainer mod) throws ModLoadException {
        String modId = mod.getId();
        for (String dependency : mod.getMetadata().getDependencies()) {
            String depId = parseDependencyId(dependency);
            ModContainer installed = loadedMods.get(depId);
            if (modId.equals(depId) || installed == null) {
                throw new ModLoadException("Missing dependency for mod " + modId + ": " + depId);
            }
            requireDependencyVersion(modId, dependency, installed.getVersion());
        }

        runModAction(() -> {
            mod.load(scriptEngine);
            return null;
        }, "Failed to load mod: " + modId);
    }

    private static void requireDependencyVersion(String modId, String dependency, String candidateVersion)
            throws ModLoadException {
        int separator = dependency.indexOf('@');
        if (separator < 0) {
            return;
        }

        String requirement = dependency.substring(separator + 1).strip();
        try {
            if (matchesDependencyVersion(candidateVersion, requirement)) {
                return;
            }
        } catch (IllegalArgumentException invalidVersion) {
            throw new ModLoadException("Invalid dependency version for mod " + modId + ": " + dependency
                    + " (found " + candidateVersion + ")", invalidVersion);
        }
        throw new ModLoadException("Mod " + modId + " requires " + dependency + ", found " + candidateVersion);
    }

    private static boolean matchesDependencyVersion(String installedVersion, String requirement) {
        if (requirement.isEmpty()) {
            throw new IllegalArgumentException("Required version is empty");
        }
        if (!requirement.startsWith("[")) {
            return installedVersion.equals(requirement);
        }
        if (!requirement.endsWith("]")) {
            throw new IllegalArgumentException("Expected an inclusive version range [min,max]");
        }
        String[] bounds = requirement.substring(1, requirement.length() - 1).split(",", -1);
        if (bounds.length != 2 || bounds[0].isBlank() || bounds[1].isBlank()) {
            throw new IllegalArgumentException("Expected both bounds of a version range");
        }

        String minimum = bounds[0].strip();
        String maximum = bounds[1].strip();
        if (Version.compareVersions(minimum, maximum) > 0) {
            throw new IllegalArgumentException("Version range lower bound exceeds its upper bound");
        }
        return Version.compareVersions(installedVersion, minimum) >= 0
                && Version.compareVersions(installedVersion, maximum) <= 0;
    }

    /**
     * Enables default mods, starting their selected dependencies first.
     */
    public void enableDefaultMods() {
        List<ModContainer> toEnable = loadedMods.values().stream()
                .filter(m -> m.getMetadata().isEnabledByDefault())
                .toList();
        try {
            toEnable = resolveLoadOrder(toEnable);
        } catch (ModLoadException failure) {
            log.warn("Cannot resolve default mod activation order, using the current snapshot", failure);
        }

        for (ModContainer mod : toEnable) {
            try {
                enableMod(mod.getId());
            } catch (ModLoadException e) {
                log.error("Failed to enable mod: {}", mod.getId(), e);
            }
        }
    }

    /**
     * Enables a mod by ID.
     *
     * @param modId the mod ID
     * @throws ModLoadException if enabling fails
     */
    public void enableMod(String modId) throws ModLoadException {
        ModContainer mod = loadedMods.get(modId);
        if (mod == null) {
            throw new ModLoadException("Mod not found: " + modId);
        }

        enableMod(mod);
    }

    private void enableMod(ModContainer mod) throws ModLoadException {
        if (mod.getState() == ModState.ACTIVE) {
            return;
        }

        runModAction(() -> {
            mod.enable();
            return null;
        }, "Failed to enable mod: " + mod.getId());

        // Move to top of load order (for event priority)
        // This is handled by the game loop/event system
    }

    private void runModAction(Callable<Void> action, String errorMessage) throws ModLoadException {
        try {
            sandbox.executeSandboxed(action);
        } catch (ModLoadException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new ModLoadException(errorMessage, failure);
        }
    }

    /**
     * Disables a mod by ID.
     *
     * @param modId the mod ID
     */
    public void disableMod(String modId) {
        ModContainer mod = loadedMods.get(modId);
        if (mod == null) {
            log.warn("Cannot disable - mod not found: {}", modId);
            return;
        }

        sandbox.executeSandboxed(mod::disable);
    }

    /**
     * Unloads a mod by ID.
     *
     * @param modId the mod ID
     */
    public void unloadMod(String modId) {
        ModContainer mod = loadedMods.remove(modId);
        if (mod == null) {
            log.warn("Cannot unload - mod not found: {}", modId);
            return;
        }

        sandbox.executeSandboxed(mod::unload);
    }

    /**
     * Gets a loaded mod by ID.
     *
     * @param modId the mod ID
     * @return the mod container, or null if not found
     */
    public ModContainer getMod(String modId) {
        return loadedMods.get(modId);
    }

    /**
     * Gets all loaded mods.
     *
     * @return collection of loaded mods
     */
    public Collection<ModContainer> getAllMods() {
        return Collections.unmodifiableCollection(loadedMods.values());
    }

    /**
     * Gets all active mods.
     *
     * @return list of active mods
     */
    public List<ModContainer> getActiveMods() {
        return loadedMods.values().stream()
                .filter(m -> m.getState() == ModState.ACTIVE)
                .collect(Collectors.toList());
    }

    /**
     * Checks if a mod is loaded.
     *
     * @param modId the mod ID
     * @return true if loaded
     */
    public boolean isModLoaded(String modId) {
        return loadedMods.containsKey(modId);
    }

    /**
     * Checks if a mod is active.
     *
     * @param modId the mod ID
     * @return true if active
     */
    public boolean isModActive(String modId) {
        ModContainer mod = loadedMods.get(modId);
        return mod != null && mod.getState() == ModState.ACTIVE;
    }

    /**
     * Resolves the load order for mods based on dependencies.
     *
     * @param mods the mods to order
     * @return sorted list of mods
     * @throws ModLoadException if mod IDs are duplicated or dependencies form a cycle
     */
    public List<ModContainer> resolveLoadOrder(List<ModContainer> mods) throws ModLoadException {
        Map<String, ModContainer> modMap = new HashMap<>();
        for (ModContainer mod : mods) {
            String id = mod.getId();
            ModContainer previous = modMap.putIfAbsent(id, mod);
            if (previous != null) {
                throw new ModLoadException("Duplicate mod ID " + id + " in " + previous.getModDirectory()
                        + " and " + mod.getModDirectory());
            }
        }

        Set<String> visited = new HashSet<>();
        Set<String> visiting = new HashSet<>();
        List<ModContainer> result = new ArrayList<>(mods.size());
        var visits = new ArrayDeque<DependencyVisit>();

        for (ModContainer mod : mods) {
            if (visited.contains(mod.getId())) {
                continue;
            }
            visiting.add(mod.getId());
            visits.push(new DependencyVisit(mod));
            while (!visits.isEmpty()) {
                var visit = visits.peek();
                if (!visit.dependencies().hasNext()) {
                    visits.pop();
                    visiting.remove(visit.mod().getId());
                    visited.add(visit.mod().getId());
                    result.add(visit.mod());
                    continue;
                }

                String dependencyId = parseDependencyId(visit.dependencies().next());
                ModContainer dependency = modMap.get(dependencyId);
                if (dependency == null || visited.contains(dependencyId)) {
                    continue;
                }
                if (!visiting.add(dependencyId)) {
                    throw new ModLoadException("Circular dependency detected involving mod: " + dependencyId);
                }
                visits.push(new DependencyVisit(dependency));
            }
        }

        return result;
    }

    private record DependencyVisit(ModContainer mod, Iterator<String> dependencies) {
        private DependencyVisit(ModContainer mod) {
            this(mod, mod.getMetadata().getDependencies().iterator());
        }
    }

    /**
     * Parses a dependency string to extract the mod ID.
     *
     * @param dependency the dependency string (e.g., "modid@1.0.0")
     * @return the mod ID
     */
    private String parseDependencyId(String dependency) {
        int atIndex = dependency.indexOf('@');
        return atIndex >= 0 ? dependency.substring(0, atIndex) : dependency;
    }

    /**
     * Prepares a replacement before unloading the current mod.
     * Active mods keep running until the replacement initializes successfully.
     *
     * @param modId the mod ID
     * @throws ModLoadException if reload fails
     */
    public void reloadMod(String modId) throws ModLoadException {
        ModContainer oldMod = loadedMods.get(modId);
        if (oldMod == null) {
            throw new ModLoadException("Mod not loaded: " + modId);
        }

        ModContainer newMod = ModContainer.loadFromDirectory(oldMod.getModDirectory());
        if (!modId.equals(newMod.getId())) {
            throw new ModLoadException("Cannot reload mod " + modId + " with a different ID: " + newMod.getId());
        }
        boolean wasEnabled = oldMod.isEnabled();

        var candidates = new HashMap<>(loadedMods);
        candidates.put(modId, newMod);
        resolveLoadOrder(new ArrayList<>(candidates.values()));
        checkDependentVersions(newMod, candidates.values());
        prepareMod(newMod);

        if (wasEnabled) {
            enableMod(newMod);
        }

        unloadMod(modId);
        loadedMods.put(modId, newMod);
        log.info("Reloaded mod: {}", modId);
    }

    private void checkDependentVersions(ModContainer replacement, Collection<ModContainer> candidates)
            throws ModLoadException {
        for (ModContainer dependent : candidates) {
            for (String dependency : dependent.getMetadata().getDependencies()) {
                if (replacement.getId().equals(parseDependencyId(dependency))) {
                    requireDependencyVersion(dependent.getId(), dependency, replacement.getVersion());
                }
            }
        }
    }

    /**
     * Shuts down all mods and cleans up dependents before their loaded dependencies.
     */
    public void shutdown() {
        log.info("Shutting down ModManager");

        List<ModContainer> mods = new ArrayList<>(loadedMods.values());
        // Reverse both sides of the sort to preserve the snapshot order of independent mods.
        Collections.reverse(mods);
        try {
            mods = resolveLoadOrder(mods);
        } catch (ModLoadException failure) {
            log.warn("Cannot resolve mod shutdown order, unloading the current snapshot", failure);
        }
        Collections.reverse(mods);
        for (ModContainer mod : mods) {
            unloadMod(mod.getId());
        }

        // Clear the map
        loadedMods.clear();

        initialized = false;
        log.info("ModManager shutdown complete");
    }

    @Override
    public void close() {
        shutdown();
        if (scriptEngine != null) {
            scriptEngine.close();
        }
    }
}
