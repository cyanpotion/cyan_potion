/*
 * MIT License
 *
 * Copyright (c) 2020 XenoAmess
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

package com.xenoamess.cyan_potion.base.memory;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.io.VfsInputStreams;
import com.xenoamess.cyan_potion.base.SubManager;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import org.apache.commons.io.IOUtils;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.FileSystemException;
import org.apache.commons.vfs2.cache.WeakRefFilesCache;
import org.apache.commons.vfs2.impl.StandardFileSystemManager;
import org.apache.commons.vfs2.provider.UriParser;
import org.lwjgl.opengl.GL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

import static org.lwjgl.opengl.GL11.GL_MAX_TEXTURE_SIZE;
import static org.lwjgl.opengl.GL11.glGetInteger;

/**
 * ResourceManager
 * manager of resources.
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@SuppressWarnings("rawtypes")
@EqualsAndHashCode(callSuper = true)
@ToString
public class ResourceManager extends SubManager {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(ResourceManager.class);

    private static final ClassValue<Constructor<?>> RESOURCE_CONSTRUCTORS = new ClassValue<>() {
        @Override
        protected Constructor<?> computeValue(Class<?> type) {
            try {
                return type.getDeclaredConstructor(ResourceManager.class, ResourceInfo.class);
            } catch (NoSuchMethodException missing) {
                return null;
            }
        }
    };

    private volatile long maxTextureSize;

    /** Resolves an image, voice or subtitle path against the active language chain, then the original. */
    public String localizedPath(String relativePath) {
        String root = getGameManager().getDataCenter().getGameSettings().getDefaultResourcesFolderPath();
        var i18n = getGameManager().getI18n();
        if (i18n != null) {
            for (String tag : i18n.lookupOrder()) {
                String candidate = root + "localized/" + tag + "/" + relativePath;
                FileObject file = resolveFile(candidate);
                try {
                    if (file != null && file.isFile()) return candidate;
                } catch (IOException failure) {
                    LOGGER.warn("Cannot inspect localized resource {}", candidate, failure);
                }
            }
        }
        return root + relativePath;
    }

    @Getter
    private static final StandardFileSystemManager FILE_SYSTEM_MANAGER = loadFileSystemManager();

    private static StandardFileSystemManager loadFileSystemManager() {
        StandardFileSystemManager fileSystemManager = new StandardFileSystemManager();
        fileSystemManager.setLogger(null);
        try {
            fileSystemManager.setFilesCache(new WeakRefFilesCache());
            fileSystemManager.init();
            fileSystemManager.setBaseFile(new File(System.getProperty("user.dir")));
        } catch (FileSystemException e) {
            LOGGER.error("cannot init ResourceManager.fileSystemManager", e);
        }
        return fileSystemManager;
    }

    /**
     * Resolves a local path or VFS URI.
     *
     * @param fileString local path or VFS URI
     * @return a {@link org.apache.commons.vfs2.FileObject} object.
     */
    public static FileObject resolveFile(String fileString) {
        var fileSystem = getFILE_SYSTEM_MANAGER();
        try {
            if (fileString != null && fileString.indexOf('%') >= 0 && UriParser.extractScheme(fileString) == null) {
                FileObject base = fileSystem.getBaseFile();
                if (base != null && "file".equals(base.getName().getScheme())) {
                    return resolveLocalPercentPath(fileSystem, fileString);
                }
            }
            return fileSystem.resolveFile(fileString);
        } catch (FileSystemException e) {
            LOGGER.error("resolveFile(String fileString) fails: {}", fileString, e);
            return null;
        }
    }

    private static FileObject resolveLocalPercentPath(StandardFileSystemManager fileSystem, String path)
            throws FileSystemException {
        FileObject literal = fileSystem.resolveFile(UriParser.encode(path));
        try {
            UriParser.checkUriEncoding(path);
        } catch (FileSystemException invalidEscape) {
            return literal;
        }
        literal.refresh();
        if (literal.exists()) {
            return literal;
        }
        // Clear the cached missing type so a file created later can be discovered.
        literal.refresh();
        return fileSystem.resolveFile(path);
    }

    /**
     * load the file
     * and get its content as string
     * and return the string.
     *
     * @param fileString string to the file.
     * @return content of the file as string.
     */
    public static String loadString(String fileString) {
        return loadString(resolveFile(fileString));
    }

    /**
     * load the file
     * and get its content as string
     * and return the string.
     *
     * @param fileObject a {@link org.apache.commons.vfs2.FileObject} object.
     * @return content of the file as string.
     */
    public static String loadString(FileObject fileObject) {
        String result = "";
        if (fileObject == null) {
            return result;
        }
        try (InputStream inputStream = VfsInputStreams.open(fileObject)) {
            result = IOUtils.toString(inputStream, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.error("loadString(FileObject fileObject) fails: {}", fileObject, e);
        }
        return result;
    }

    /**
     * Returns the known texture limit as the square of the maximum side length.
     *
     * @return the measured limit, or {@link Long#MAX_VALUE} while the limit is unknown
     */
    public long getMaxTextureSize() {
        long knownLimit = maxTextureSize;
        if (knownLimit != 0) {
            return knownLimit;
        }
        if (!isGameThread() || !hasOpenGlCapabilities()) {
            return Long.MAX_VALUE;
        }
        long maxSide = glGetInteger(GL_MAX_TEXTURE_SIZE);
        if (maxSide <= 0) {
            return Long.MAX_VALUE;
        }
        long measuredLimit = maxSide * maxSide;
        maxTextureSize = measuredLimit;
        return measuredLimit;
    }

    private static boolean hasOpenGlCapabilities() {
        try {
            return GL.getCapabilities() != null;
        } catch (IllegalStateException noCapabilities) {
            return false;
        }
    }

    /**
     * Constant <code>TOTAL_MEMORY_SIZE_LIMIT_POINT=8L * 1024 * 1024 * 1024</code>
     */
    public static final long TOTAL_MEMORY_SIZE_LIMIT_POINT =
            8L * 1024 * 1024 * 1024;
    /**
     * Constant <code>TOTAL_MEMORY_SIZE_START_POINT=6L * 1024 * 1024 * 1024</code>
     */
    public static final long TOTAL_MEMORY_SIZE_START_POINT =
            6L * 1024 * 1024 * 1024;
    /**
     * Constant <code>TOTAL_MEMORY_SIZE_DIST_POINT=2L * 1024 * 1024 * 1024</code>
     */
    public static final long TOTAL_MEMORY_SIZE_DIST_POINT =
            2L * 1024 * 1024 * 1024;

    private static final long MIN_RETENTION_FRAMES = 50;

    @Getter
    private final GameManager gameManager;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final Thread constructionThread = Thread.currentThread();

    /**
     * @return whether the current thread can use this manager's native loading paths
     */
    public boolean isGameThread() {
        return gameManager == null ? Thread.currentThread() == constructionThread : gameManager.isGameThread();
    }

    /** Uses a fixed frame for resources managed outside a game loop. */
    long currentFrameIndex() {
        GameManager owner = getGameManager();
        return owner == null ? 0L : owner.getNowFrameIndex();
    }

    @Getter
    private volatile long totalMemorySize;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final Map<NormalResource, Long> residentSizes = new IdentityHashMap<>();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final Map<Runnable, NormalResource> resourcesWithPreloads = new IdentityHashMap<>();

    // Guarded by this manager's monitor, along with the state of each ResourceCreation.
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final Map<ResourceInfo<?>, ResourceCreation> creations = new HashMap<>();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final Map<Thread, ResourceCreation> creationWaits = new IdentityHashMap<>();

    private static final class ResourceCreation {
        private final Thread owner = Thread.currentThread();
        private boolean finished;
    }

    @Getter
    private final ConcurrentHashMap<Class<? extends AbstractResource>, ConcurrentHashMap<ResourceInfo<?
            extends AbstractResource>, ? extends AbstractResource>> defaultResourcesURIMap = new ConcurrentHashMap<>();

    @Getter
    private final ConcurrentHashMap<Class<? extends AbstractResource>, ConcurrentHashMap<String, Predicate<?
            extends AbstractResource>>> defaultResourcesLoaderMap = new ConcurrentHashMap<>();

    /**
     * <p>defaultResourcesURIMapGet.</p>
     *
     * @param <T>    resource class
     * @param tClass resource class
     * @return a {@link java.util.concurrent.ConcurrentHashMap} object.
     */
    @SuppressWarnings("unchecked")
    protected <T extends AbstractResource> ConcurrentHashMap<ResourceInfo<T>, T> defaultResourcesURIMapGet(Class<T> tClass) {
        return (ConcurrentHashMap) defaultResourcesURIMap.get(tClass);
    }

    /**
     * <p>defaultResourcesURIMapPut.</p>
     *
     * @param <T>    resource class
     * @param tClass resource class
     * @param map    a {@link java.util.concurrent.ConcurrentHashMap} object.
     * @return a {@link java.util.concurrent.ConcurrentHashMap} object.
     */
    @SuppressWarnings({"unchecked", "UnusedReturnValue"})
    protected <T extends AbstractResource> ConcurrentHashMap<ResourceInfo<T>, T> defaultResourcesURIMapPut(Class<T> tClass, ConcurrentHashMap<ResourceInfo<T>, T> map) {
        return defaultResourcesURIMap.put(tClass, (ConcurrentHashMap) map);
    }

    /**
     * <p>defaultResourcesURIMapContainsKey.</p>
     *
     * @param <T>    resource class
     * @param tClass resource class
     * @return a boolean.
     */
    @SuppressWarnings("unused")
    protected <T extends AbstractResource> boolean defaultResourcesURIMapContainsKey(Class<T> tClass) {
        return defaultResourcesURIMap.containsKey(tClass);
    }

    /**
     * <p>defaultResourcesLoaderMapGet.</p>
     *
     * @param <T>    resource class
     * @param tClass resource class
     * @return a {@link java.util.concurrent.ConcurrentHashMap} object.
     */
    @SuppressWarnings("unchecked")
    protected <T extends AbstractResource> ConcurrentHashMap<String, Predicate<T>> defaultResourcesLoaderMapGet(Class<T> tClass) {
        return (ConcurrentHashMap) defaultResourcesLoaderMap.get(tClass);
    }

    /**
     * <p>defaultResourcesLoaderMapPut.</p>
     *
     * @param <T>    resource class
     * @param tClass resource class
     * @param map    a {@link java.util.concurrent.ConcurrentHashMap} object.
     * @return a {@link java.util.concurrent.ConcurrentHashMap} object.
     */
    @SuppressWarnings({"unused", "unchecked"})
    protected <T extends AbstractResource> ConcurrentHashMap<String, Predicate<T>> defaultResourcesLoaderMapPut(Class<T> tClass, ConcurrentHashMap<String, Function<T, Boolean>> map) {
        return (ConcurrentHashMap) defaultResourcesLoaderMap.put(tClass, (ConcurrentHashMap) map);
    }

    /**
     * <p>defaultResourcesLoaderMapContainsKey.</p>
     *
     * @param <T>    resource class
     * @param tClass resource class
     * @return a boolean.
     */
    @SuppressWarnings("unused")
    protected <T extends AbstractResource> boolean defaultResourcesLoaderMapContainsKey(Class<T> tClass) {
        return defaultResourcesLoaderMap.containsKey(tClass);
    }

    /**
     * <p>putResourceLoader.</p>
     *
     * @param <T>          resource class
     * @param tClass       resource class
     * @param resourceType resourceType
     * @param loader       a {@link java.util.function.Function} object.
     */
    public <T extends AbstractResource> void putResourceLoader(
            Class<T> tClass,
            String resourceType,
            Predicate<T> loader
    ) {
        ConcurrentHashMap<String, Predicate<? extends AbstractResource>> resourceLoaderMap =
                defaultResourcesLoaderMap.computeIfAbsent(
                        tClass, aClass -> new ConcurrentHashMap<>(8));
        resourceLoaderMap.put(resourceType, loader);
    }

    /**
     * <p>getResourceLoader.</p>
     *
     * @param <T>          resource class
     * @param tClass       resource class
     * @param resourceType resourceType
     * @return return
     */
    public <T extends AbstractResource> Predicate<T> getResourceLoader(Class<T> tClass, String resourceType) {
        ConcurrentHashMap<String, Predicate<T>> resourceLoaderMap =
                defaultResourcesLoaderMapGet(tClass);
        if (resourceLoaderMap == null) {
            return null;
        }
        return resourceLoaderMap.get(resourceType);
    }

    /**
     * <p>putResourceWithShortenURI.</p>
     *
     * @param <T>          resource class
     * @param resourceInfo resourceInfo
     * @param t            resource
     * @throws IllegalArgumentException if the resource belongs to a different manager
     */
    public synchronized <T extends AbstractResource> void putResource(ResourceInfo<T> resourceInfo, T t) {
        Class<T> resourceClass = resourceInfo.getResourceClass();
        T resource = resourceClass.cast(t);
        requireOwnedResource(resource);
        awaitOtherCreation(resourceInfo);
        ConcurrentHashMap<ResourceInfo<T>, T> resourceURIMap = defaultResourcesURIMapGet(resourceClass);
        if (resourceURIMap == null) {
            resourceURIMap = new ConcurrentHashMap<>(100);
            defaultResourcesURIMapPut(resourceClass, resourceURIMap);
        }
        resourceURIMap.put(resourceInfo, resource);
    }

    /**
     * Removes a registered transient resource after the caller has closed it and retired its use.
     * The registration is left in place if the expected instance is resident, has an outstanding preload,
     * or has already been replaced. Ordinary resource close keeps its registration for later reuse.
     *
     * @param descriptor the registration to remove
     * @param expected the retired instance previously registered for that descriptor
     * @param <T> the resource type
     * @return whether this invocation removed the registration
     * @throws IllegalArgumentException if the instance belongs to a different manager
     */
    public synchronized <T extends NormalResource> boolean unregisterIfUnused(ResourceInfo<T> descriptor, T expected) {
        requireOwnedResource(expected);
        awaitOtherCreation(descriptor);
        var cache = defaultResourcesURIMapGet(descriptor.getResourceClass());
        if (cache == null || cache.get(descriptor) != expected || expected.isInMemory()
                || residentSizes.containsKey(expected) || resourcesWithPreloads.containsValue(expected)) {
            return false;
        }
        cache.remove(descriptor);
        return true;
    }

    /**
     * put resource into efaultResourcesURIMap
     *
     * @param <T>              resource class
     * @param resourceInfoJson resourceInfo
     * @param t                resource
     * @throws IllegalArgumentException if the JSON descriptor is invalid or the resource belongs to another manager
     */
    @SuppressWarnings("unused")
    public <T extends AbstractResource> void putResource(String resourceInfoJson, T t) {
        this.putResource(parseResourceInfo(resourceInfoJson, null), t);
    }

    @SuppressWarnings("unchecked")
    private static <T extends AbstractResource> ResourceInfo<T> parseResourceInfo(
            String json, Class<? extends AbstractResource> requestedClass) {
        ResourceInfo<?> descriptor = json == null ? null : ResourceInfo.of(json, requestedClass);
        if (descriptor == null) {
            throw new IllegalArgumentException("Invalid resource descriptor JSON: " + json);
        }
        return (ResourceInfo<T>) descriptor;
    }

    private void requireOwnedResource(AbstractResource resource) {
        if (resource.getResourceManager() != this) {
            throw new IllegalArgumentException("Resource belongs to a different ResourceManager");
        }
    }

    private static void requireMatchingResourceClass(Class<? extends AbstractResource> requestedClass,
                                                     ResourceInfo<?> resourceInfo) {
        Class<?> declaredClass = resourceInfo.getResourceClass();
        if (requestedClass != declaredClass) {
            throw new IllegalArgumentException("Resource class mismatch: requested " + requestedClass
                    + ", descriptor declares " + declaredClass);
        }
    }

    /**
     * <p>getResourceFromShortenURI.</p>
     *
     * @param <T>          resource class
     * @param tClass       resource class
     * @param resourceInfo resourceInfo
     * @return resource
     * @throws IllegalArgumentException if the requested class differs from the descriptor class
     */
    public <T extends AbstractResource> T getResource(
            Class<T> tClass,
            ResourceInfo<T> resourceInfo
    ) {
        requireMatchingResourceClass(tClass, resourceInfo);
        ConcurrentHashMap<ResourceInfo<T>, T> resourceURIMap =
                defaultResourcesURIMapGet(tClass);
        if (resourceURIMap == null) {
            return null;
        } else {
            return resourceURIMap.get(resourceInfo);
        }
    }

    /**
     * <p>getResourceFromShortenURI.</p>
     *
     * @param <T>          resource class
     * @param resourceInfo resourceInfo
     * @return resource
     */
    @SuppressWarnings("unused")
    public <T extends AbstractResource> T getResource(ResourceInfo<T> resourceInfo) {
        return this.getResource(resourceInfo.getResourceClass(), resourceInfo);
    }

    /**
     * Checks the published registrations of one resource class on the caller's thread.
     * The predicate receives the registration key and its current instance. Traversal can
     * observe concurrent registration changes and does not guarantee an order.
     *
     * @param resourceClass the registered resource class
     * @param predicate returns true for a registration that matches
     * @param <T> the resource type
     * @return whether a registration matched
     */
    public <T extends AbstractResource> boolean anyRegisteredResourceMatches(
            Class<T> resourceClass, BiPredicate<ResourceInfo<T>, T> predicate) {
        Objects.requireNonNull(predicate);
        var registrations = defaultResourcesURIMapGet(resourceClass);
        return registrations != null && registrations.search(Long.MAX_VALUE,
                (info, resource) -> predicate.test(info, resource) ? Boolean.TRUE : null) != null;
    }

    /**
     * <p>getResourceFromShortenURI.</p>
     *
     * @param <T>              resource class
     * @param tClass           resource class
     * @param resourceInfoJson resourceInfo
     * @return resource
     * @throws IllegalArgumentException if the JSON descriptor is invalid or declares a different class
     */
    @SuppressWarnings("unused")
    public <T extends AbstractResource> T getResource(Class<T> tClass,
                                                      String resourceInfoJson) {
        return this.getResource(tClass, parseResourceInfo(resourceInfoJson, tClass));
    }

    /**
     * <p>ifExistResourceFromShortenURI.</p>
     *
     * @param <T>          resource class
     * @param resourceInfo resourceInfo
     * @return a boolean.
     */
    public <T extends AbstractResource> boolean ifExistResource(ResourceInfo<T> resourceInfo) {
        ConcurrentHashMap resourceURIMap =
                defaultResourcesURIMapGet(resourceInfo.getResourceClass());
        if (resourceURIMap == null) {
            return false;
        } else {
            return resourceURIMap.containsKey(resourceInfo);
        }
    }

    /**
     * <p>ifExistResourceFromShortenURI.</p>
     *
     * @param resourceInfoJson resourceInfoJson
     * @return a boolean.
     * @throws IllegalArgumentException if the JSON descriptor is invalid
     */
    @SuppressWarnings("unused")
    public boolean ifExistResource(String resourceInfoJson) {
        return this.ifExistResource(parseResourceInfo(resourceInfoJson, null));
    }


    /**
     * Gets a cached resource or creates it on the calling thread on first use.
     * Concurrent construction for the same descriptor is serialized.
     *
     * @param <T>          resource class
     * @param tClass       resource class
     * @param resourceInfo resourceInfo
     * @return resource
     * @throws IllegalArgumentException if the requested class differs from the descriptor class
     * @throws IllegalStateException if waiting would create a cyclic construction dependency
     */
    public <T extends AbstractResource> T fetchResource(Class<T> tClass, ResourceInfo<T> resourceInfo) {
        T resource = getResource(tClass, resourceInfo);
        if (resource != null) {
            return resource;
        }
        ResourceCreation creation;
        synchronized (this) {
            while (true) {
                resource = getResource(tClass, resourceInfo);
                if (resource != null) {
                    return resource;
                }

                ResourceCreation pending = creations.get(resourceInfo);
                if (pending == null) {
                    creation = new ResourceCreation();
                    creations.put(resourceInfo, creation);
                    break;
                }
                awaitCreation(pending);
            }
        }

        try {
            var constructor = RESOURCE_CONSTRUCTORS.get(tClass);
            if (constructor == null) {
                // Preserve the reflective diagnostic for an unsupported resource class.
                constructor = tClass.getDeclaredConstructor(ResourceManager.class, ResourceInfo.class);
            }
            resource = tClass.cast(constructor.newInstance(this, resourceInfo));
        } catch (NoSuchMethodException | IllegalAccessException | InstantiationException | InvocationTargetException e) {
            LOGGER.debug("ResourceManager.fetchResource(Class<T> tClass, ResourceInfo resourceInfo)" +
                    " fails:{},{}", tClass, resourceInfo, e);
        } finally {
            synchronized (this) {
                try {
                    if (resource != null) {
                        putResource(resourceInfo, resource);
                    }
                } finally {
                    creations.remove(resourceInfo);
                    creation.finished = true;
                    if (!creationWaits.isEmpty()) {
                        notifyAll();
                    }
                }
            }
        }
        return resource;
    }

    private void awaitOtherCreation(ResourceInfo<?> descriptor) {
        ResourceCreation pending;
        while ((pending = creations.get(descriptor)) != null && pending.owner != Thread.currentThread()) {
            awaitCreation(pending);
        }
    }

    /** Called with the manager monitor held. Waiting releases it until progress is possible. */
    private void awaitCreation(ResourceCreation creation) {
        if (creation.finished) {
            return;
        }
        Thread caller = Thread.currentThread();
        for (ResourceCreation next = creation; next != null && !next.finished; next = creationWaits.get(next.owner)) {
            if (next.owner == caller) {
                throw new IllegalStateException("Cyclic resource construction dependency");
            }
        }
        creationWaits.put(caller, creation);
        boolean interrupted = false;
        try {
            while (!creation.finished) {
                try {
                    wait();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        } finally {
            creationWaits.remove(caller);
            if (interrupted) {
                caller.interrupt();
            }
        }
    }

    /**
     * <p>fetchResource.</p>
     *
     * @param <T>          resource class
     * @param resourceInfo resourceInfo
     * @return resource
     */
    public <T extends AbstractResource> T fetchResource(ResourceInfo<T> resourceInfo) {
        return this.fetchResource(resourceInfo.getResourceClass(), resourceInfo);
    }

    /**
     * <p>fetchResource.</p>
     *
     * @param <T>              resource class
     * @param tClass           resource class
     * @param resourceInfoJson resource Info Json String
     * @return resource
     * @throws IllegalArgumentException if the JSON descriptor is invalid or declares a different class
     */
    public <T extends AbstractResource> T fetchResource(Class<T> tClass, String resourceInfoJson) {
        return this.fetchResource(tClass, parseResourceInfo(resourceInfoJson, tClass));
    }

    /**
     * <p>fetchResource.</p>
     *
     * @param <T>              resource class
     * @param tClass           resource class
     * @param type             a {@link java.lang.String} object.
     * @param fileObjectString a {@link java.lang.String} object.
     * @param values           a {@link java.lang.String} object.
     * @return resource
     */
    public <T extends AbstractResource> T fetchResource(Class<T> tClass, String type, String fileObjectString,
                                                        String... values) {
        ResourceInfo<T> resourceInfo = ResourceInfo.of(tClass, type, fileObjectString, values);
        return this.fetchResource(tClass, resourceInfo);
    }


    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        Throwable failure = null;
        for (AbstractResource resource : snapshotResourcesForClose()) {
            try {
                resource.close();
            } catch (RuntimeException | Error closeFailure) {
                if (failure == null) {
                    failure = closeFailure;
                } else if (failure != closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
        }
        if (failure instanceof RuntimeException runtimeFailure) {
            throw runtimeFailure;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }

    private synchronized List<AbstractResource> snapshotResourcesForClose() {
        // A constructor can close resources already registered, without waiting on its own dependency chain.
        Thread caller = Thread.currentThread();
        if (creations.values().stream().noneMatch(creation -> creation.owner == caller)) {
            for (ResourceCreation creation : new ArrayList<>(creations.values())) {
                awaitCreation(creation);
            }
        }
        Set<AbstractResource> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<AbstractResource> snapshot = new ArrayList<>();
        for (var cache : defaultResourcesURIMap.values()) {
            for (AbstractResource resource : cache.values()) {
                if (seen.add(resource)) {
                    snapshot.add(resource);
                }
            }
        }
        for (AbstractResource resource : residentSizes.keySet()) {
            if (seen.add(resource)) {
                snapshot.add(resource);
            }
        }
        for (AbstractResource resource : resourcesWithPreloads.values()) {
            if (seen.add(resource)) {
                snapshot.add(resource);
            }
        }
        return snapshot;
    }

    synchronized void trackPreload(Runnable task, NormalResource resource) {
        resourcesWithPreloads.put(task, resource);
    }

    synchronized void finishPreload(Runnable task) {
        resourcesWithPreloads.remove(task);
    }

    /**
     * Closes values in a nested map in iteration order, with children before their containing entries.
     * A map already on the current path is skipped.
     *
     * @param mapToClose the root map whose values are to be closed
     */
    public static void closeMap(Map<?, ?> mapToClose) {
        if (mapToClose == null) {
            return;
        }
        var values = mapToClose.values().iterator();
        while (values.hasNext()) {
            Object value = values.next();
            if (value instanceof Map<?, ?> nested) {
                closeNestedMaps(mapToClose, values, nested);
                return;
            }
            closeMapValue(value);
        }
    }

    private static void closeNestedMaps(Map<?, ?> root, Iterator<?> remaining, Map<?, ?> firstNested) {
        Set<Map<?, ?>> activeMaps = Collections.newSetFromMap(new IdentityHashMap<>());
        var pending = new ArrayDeque<MapCloseFrame>();
        activeMaps.add(root);
        pending.push(new MapCloseFrame(root, remaining));
        if (activeMaps.add(firstNested)) {
            pending.push(new MapCloseFrame(firstNested, firstNested.values().iterator()));
        }
        while (!pending.isEmpty()) {
            MapCloseFrame frame = pending.peek();
            Object value;
            if (frame.values().hasNext()) {
                value = frame.values().next();
                if (value instanceof Map<?, ?> nested) {
                    if (activeMaps.add(nested)) {
                        pending.push(new MapCloseFrame(nested, nested.values().iterator()));
                    }
                    continue;
                }
            } else {
                pending.pop();
                activeMaps.remove(frame.map());
                if (pending.isEmpty()) {
                    break;
                }
                value = frame.map();
            }
            closeMapValue(value);
        }
    }

    private static void closeMapValue(Object value) {
        if (value instanceof Closeable closeable) {
            try {
                closeable.close();
            } catch (Exception failure) {
                LOGGER.error("close fails:{}", value, failure);
            }
        }
    }

    private record MapCloseFrame(Map<?, ?> map, Iterator<?> values) {
    }

    /**
     * <p>Constructor for ResourceManager.</p>
     *
     * @param gameManager game owner, or null for standalone synchronous loading
     */
    public ResourceManager(GameManager gameManager) {
        super(gameManager);
        this.gameManager = gameManager;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void init() {
        //do nothing
    }

    /**
     * {@inheritDoc}
     */
    @SuppressWarnings("unused")
    @Override
    public void update() {
        //do nothing
    }

    /**
     * Records an owned resource as resident.
     *
     * @param resource resource
     * @throws IllegalArgumentException if the resource belongs to a different manager
     */
    public synchronized void load(NormalResource resource) {
        requireOwnedResource(resource);
        long frame = currentFrameIndex();
        long size = resource.getMemorySize();
        Long previous = residentSizes.put(resource, size);
        totalMemorySize += size - (previous == null ? 0L : previous);
        resource.setLastUsedFrameIndex(frame);
        resource.setInMemory(true);
    }

    /**
     * Removes an owned resource from resident accounting.
     *
     * @param resource resource
     * @throws IllegalArgumentException if the resource belongs to a different manager
     */
    public synchronized void close(NormalResource resource) {
        requireOwnedResource(resource);
        Long previous = residentSizes.remove(resource);
        if (previous != null) {
            totalMemorySize -= previous;
        }
        resource.setInMemory(false);
    }

    /**
     * Returns a snapshot of the currently resident resource instances.
     *
     * @return loaded resources
     */
    public synchronized ArrayList<AbstractResource> getInMemoryResources() {
        return new ArrayList<>(residentSizes.keySet());
    }

    /** Counts registered resource keys separately from the loaded data managed by eviction. */
    public record Usage(long residentBytes, int residentResources, long registeredResourceKeys) { }

    public synchronized Usage usage() {
        long keys = 0;
        for (var registrations : defaultResourcesURIMap.values()) {
            keys += registrations.mappingCount();
        }
        return new Usage(totalMemorySize, residentSizes.size(), keys);
    }

    /**
     * <p>suggestGc.</p>
     */
    public void suggestGc() {
        if (currentFrameIndex() % 1000 == 0) {
            LOGGER.debug("suggestGc at totalMemorySize : {}", this.getTotalMemorySize());
        }
        if (this.getTotalMemorySize() <= TOTAL_MEMORY_SIZE_START_POINT) {
            return;
        }

        LOGGER.debug("apply gc");
        this.forceGc();
        LOGGER.debug("after forceGc totalMemorySize changed to : {}", this.getTotalMemorySize());
    }

    /**
     * <p>forceGc.</p>
     */
    public void forceGc() {
        ArrayList<AbstractResource> resources = getInMemoryResources();
        long frame = currentFrameIndex();
        List<EvictionCandidate> candidates = new ArrayList<>();
        for (AbstractResource resource : resources) {
            long lastUsed = resource.getLastUsedFrameIndex();
            if (frame - lastUsed >= MIN_RETENTION_FRAMES) {
                candidates.add(new EvictionCandidate(resource, lastUsed));
            }
        }
        // Usage can change on a loader thread. Sort by the captured timestamps.
        candidates.sort(Comparator.comparingLong(EvictionCandidate::lastUsed));
        for (EvictionCandidate candidate : candidates) {
            if (getTotalMemorySize() <= TOTAL_MEMORY_SIZE_DIST_POINT) {
                break;
            }
            AbstractResource resource = candidate.resource();
            synchronized (resource) {
                long bytes = getTotalMemorySize();
                if (bytes <= TOTAL_MEMORY_SIZE_DIST_POINT) {
                    break;
                }
                long retentionFrames = bytes <= TOTAL_MEMORY_SIZE_LIMIT_POINT ? 3000 : MIN_RETENTION_FRAMES;
                if (frame - resource.getLastUsedFrameIndex() >= retentionFrames) {
                    try {
                        resource.close();
                    } catch (ResourceInUseException inUse) {
                        // The backend can release it in a later pass once the reference is gone.
                    }
                }
            }
        }
    }

    private record EvictionCandidate(AbstractResource resource, long lastUsed) {
    }
}
