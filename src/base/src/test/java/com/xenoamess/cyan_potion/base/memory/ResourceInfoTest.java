package com.xenoamess.cyan_potion.base.memory;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamWriteConstraints;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import com.xenoamess.cyan_potion.base.audio.WaveData;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.FileSystemException;
import org.apache.commons.vfs2.FileSystemOptions;
import org.apache.commons.vfs2.provider.ram.RamFileProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.xenoamess.cyan_potion.base.DataCenter.getObjectMapper;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourceInfoTest {
    @Test
    void cachedResourceArgumentsRemainConsistentAfterCallerArraysChange() {
        String[] arguments = {"original", "second"};
        var descriptor = ResourceInfo.of(WaveData.class, "test", "snapshot.ogg", arguments);
        var json = descriptor.toString();

        arguments[0] = "changed";
        descriptor.getValues()[1] = "also changed";

        var fromFactory = ResourceInfo.of(WaveData.class, "test", "snapshot.ogg", "original", "second");
        var fromJson = ResourceInfo.of(json);
        assertSame(descriptor, fromFactory);
        assertSame(descriptor, fromJson);
        assertEquals(2, descriptor.getValueCount());
        assertEquals("original", descriptor.getValue(0));
        assertEquals("second", descriptor.getValue(1));
        assertArrayEquals(new String[]{"original", "second"}, fromFactory.getValues());
        assertArrayEquals(new String[]{"original", "second"}, fromJson.getValues());
    }

    @Test
    void cachedDescriptorReaderFollowsMapperConfigurationChanges() {
        var mapper = getObjectMapper();
        var original = mapper.getDeserializationConfig();
        var descriptor = ResourceInfo.of(WaveData.class, "test", "configured.ogg");
        String singleQuoted = descriptor.toString().replace('"', '\'');
        assertSame(descriptor, ResourceInfo.of(descriptor.toString()));

        try {
            mapper.setConfig(original.with(JsonParser.Feature.ALLOW_SINGLE_QUOTES));
            assertSame(descriptor, ResourceInfo.of(singleQuoted));
            assertNull(ResourceInfo.of(singleQuoted + " null"));
        } finally {
            mapper.setConfig(original);
        }

        assertNull(ResourceInfo.of(singleQuoted));
        assertSame(descriptor, ResourceInfo.of(descriptor.toString()));
    }

    @Test
    void descriptorSerializationFailureAllowsRetryAfterConfigurationRecovers() throws IOException {
        var mapper = getObjectMapper();
        var factory = mapper.getFactory();
        var original = factory.streamWriteConstraints();
        String directPath = "descriptor-write-retry.ogg";
        String jsonPath = "descriptor-json-retry.ogg";
        String json = mapper.writeValueAsString(List.of(WaveData.class.getName(), "test", jsonPath, "cue"));
        try (var manager = new ResourceManager(null)) {
            try {
                factory.setStreamWriteConstraints(StreamWriteConstraints.builder().maxNestingDepth(0).build());
                assertAll(
                        () -> {
                            var failure = assertThrows(UncheckedIOException.class,
                                    () -> manager.fetchResource(WaveData.class, "test", directPath, "cue"));
                            assertInstanceOf(StreamConstraintsException.class, failure.getCause());
                        },
                        () -> assertNull(ResourceInfo.of(json)),
                        () -> assertEquals(0, manager.usage().registeredResourceKeys()));
            } finally {
                factory.setStreamWriteConstraints(original);
            }

            var direct = manager.fetchResource(WaveData.class, "test", directPath, "cue");
            assertNotNull(direct);
            assertNotNull(direct.getResourceInfo().toString());
            assertSame(direct, manager.fetchResource(WaveData.class, "test", directPath, "cue"));
            var decoded = manager.fetchResource(WaveData.class, json);
            assertNotNull(decoded);
            assertEquals(json, decoded.getResourceInfo().toString());
            assertSame(decoded, manager.getResource(WaveData.class, json));
            assertEquals(2, manager.usage().registeredResourceKeys());
        }
    }

    @Test
    void descriptorsResolveTheVfsEntryOnlyWhenRequested(@TempDir Path directory) throws Exception {
        Path path = Files.writeString(directory.resolve("source.ogg"), "file contents");
        String uri = path.toUri().toString();
        var initial = ResourceManager.resolveFile(uri);
        var cache = ResourceManager.getFILE_SYSTEM_MANAGER().getFilesCache();
        cache.removeFile(initial.getFileSystem(), initial.getName());

        var descriptor = ResourceInfo.of(WaveData.class, "test", uri);
        assertSame(descriptor, ResourceInfo.of(descriptor.toString()));
        assertNull(cache.getFile(initial.getFileSystem(), initial.getName()));

        var resolved = descriptor.getFileObject();
        assertNotNull(resolved);
        assertEquals("file contents", ResourceManager.loadString(resolved));
        assertSame(resolved, descriptor.getFileObject());
    }

    @Test
    void descriptorsRetryFailedVfsResolutionAndShareTheRecoveredFile() throws Exception {
        String scheme = "cyan-potion-descriptor-retry";
        var attempts = new AtomicInteger();
        ResourceManager.getFILE_SYSTEM_MANAGER().addProvider(scheme, new RamFileProvider() {
            @Override
            public FileObject findFile(FileObject base, String uri, FileSystemOptions options)
                    throws FileSystemException {
                if (attempts.incrementAndGet() == 1) {
                    throw new FileSystemException("Transient descriptor test failure");
                }
                return super.findFile(base, uri, options);
            }
        });
        var descriptor = ResourceInfo.of(WaveData.class, "test", scheme + ":///cue.ogg");
        assertEquals(0, attempts.get());
        assertNull(descriptor.getFileObject());

        var executor = Executors.newFixedThreadPool(4);
        try {
            var readers = new ArrayList<Future<FileObject>>();
            for (int i = 0; i < 4; i++) {
                readers.add(executor.submit(descriptor::getFileObject));
            }
            try (var file = readers.get(0).get(5, TimeUnit.SECONDS)) {
                assertNotNull(file);
                for (var reader : readers) {
                    assertSame(file, reader.get(5, TimeUnit.SECONDS));
                }
                try (var out = file.getContent().getOutputStream()) {
                    out.write("available".getBytes(StandardCharsets.UTF_8));
                }
                assertEquals("available", ResourceManager.loadString(file));
                assertSame(file, descriptor.getFileObject());
                assertEquals(2, attempts.get());
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void repeatedResourceLookupsCompareReusedArraysByContents() {
        String[] arguments = {null, "Aa"};
        try (var manager = new ResourceManager(null)) {
            var first = manager.fetchResource(WaveData.class, "test", "reused.ogg", arguments);
            assertNotNull(first);
            assertSame(first, manager.fetchResource(WaveData.class, "test", "reused.ogg", arguments));

            arguments[1] = "BB";
            var hashCollision = manager.fetchResource(WaveData.class, "test", "reused.ogg", arguments);
            arguments[0] = "null";
            var literalNull = manager.fetchResource(WaveData.class, "test", "reused.ogg", arguments);
            arguments[0] = null;
            arguments[1] = "Aa";

            assertAll(
                    () -> assertNotSame(first, hashCollision),
                    () -> assertNotSame(hashCollision, literalNull),
                    () -> assertArrayEquals(new String[]{null, "Aa"}, first.getResourceInfo().getValues()),
                    () -> assertArrayEquals(new String[]{null, "BB"}, hashCollision.getResourceInfo().getValues()),
                    () -> assertArrayEquals(new String[]{"null", "BB"}, literalNull.getResourceInfo().getValues()),
                    () -> assertSame(first, manager.fetchResource(WaveData.class, "test", "reused.ogg", arguments)));
        }
    }

    @Test
    void nestedResourcesRoundTripFromBinaryAndLegacyCanonicalNames() throws Exception {
        var resourceClass = ResourceFamily.NestedResource.class;
        var descriptor = ResourceInfo.of(resourceClass, "test", "nested.asset", "one", "two");
        String binaryJson = getObjectMapper().writeValueAsString(
                List.of(resourceClass.getName(), "test", "nested.asset", "one", "two"));
        String canonicalJson = getObjectMapper().writeValueAsString(
                List.of(resourceClass.getCanonicalName(), "test", "nested.asset", "one", "two"));

        try (var manager = new ResourceManager(null)) {
            var resource = manager.fetchResource(resourceClass, binaryJson);
            assertNotNull(resource);
            assertSame(descriptor, resource.getResourceInfo());

            assertAll(
                    () -> assertEquals(binaryJson, descriptor.toString()),
                    () -> assertSame(descriptor, ResourceInfo.of(canonicalJson)),
                    () -> assertSame(resource, manager.fetchResource(resourceClass, descriptor.toString())),
                    () -> assertSame(resource, manager.fetchResource(resourceClass, canonicalJson)),
                    () -> assertSame(resource, manager.getResource(resourceClass, canonicalJson)));
        }
    }

    @Test
    void typedJsonLookupUsesTheSuppliedClassLoaderIdentity() throws IOException {
        Class<? extends AbstractResource> isolatedType = isolateWaveDataClass();
        var engineDescriptor = ResourceInfo.of(WaveData.class, WaveData.STRING_MUSIC, "shared.ogg");
        var isolatedDescriptor = ResourceInfo.of(isolatedType, WaveData.STRING_MUSIC, "shared.ogg");
        String json = isolatedDescriptor.toString();
        assertNotSame(WaveData.class.getClassLoader(), isolatedType.getClassLoader());
        assertEquals(engineDescriptor.toString(), json);
        var descriptorOwners = new HashMap<ResourceInfo<?>, String>();
        descriptorOwners.put(engineDescriptor, "engine");
        descriptorOwners.put(isolatedDescriptor, "extension");

        try (var manager = new ResourceManager(null)) {
            var engineResource = ResourceInfo.fetchResource(manager, WaveData.class,
                    WaveData.STRING_MUSIC, "shared.ogg");
            var isolatedResource = manager.fetchResource(isolatedDescriptor);
            assertNotNull(engineResource);
            assertNotNull(isolatedResource);
            assertSame(isolatedType, isolatedResource.getClass());
            assertNotSame(engineResource, isolatedResource);

            assertAll(
                    () -> assertNotEquals(engineDescriptor, isolatedDescriptor),
                    () -> assertEquals(2, descriptorOwners.size()),
                    () -> assertEquals("engine", descriptorOwners.get(engineResource.getResourceInfo())),
                    () -> assertEquals("extension", descriptorOwners.get(isolatedResource.getResourceInfo())),
                    () -> assertEquals(engineDescriptor, engineResource.getResourceInfo()),
                    () -> assertSame(isolatedResource, manager.getResource(isolatedType, json)),
                    () -> assertSame(isolatedResource, manager.fetchResource(isolatedType, json)),
                    () -> assertSame(engineResource, manager.getResource(WaveData.class, json)),
                    () -> assertSame(engineResource, manager.fetchResource(WaveData.class, json)),
                    () -> assertSame(engineDescriptor, ResourceInfo.of(json)),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> manager.fetchResource(isolatedType, json + "\nnull")),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> manager.fetchResource(ResourceFamily.NestedResource.class, json)));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "RUN_LONG_TESTS", matches = "true")
    void descriptorCacheDoesNotKeepRetiredClassLoadersReachable() throws Exception {
        var collected = new ReferenceQueue<ClassLoader>();
        var control = new WeakReference<>(isolateWaveDataClass().getClassLoader(), collected);
        var cached = cacheResourceFromDisposableLoader(collected);

        for (int attempt = 0; attempt < 20 && (!control.refersTo(null) || !cached.refersTo(null)); attempt++) {
            System.gc();
            collected.remove(100);
        }

        assertAll(
                () -> assertTrue(control.refersTo(null), "the uncached loader should be collected"),
                () -> assertTrue(cached.refersTo(null), "the closed resource cache should not pin a loader"));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "RUN_LONG_TESTS", matches = "true")
    void retiredDescriptorCanBeCollectedWhileRegisteredResourcesKeepTheirDescriptor() throws Exception {
        var collected = new ReferenceQueue<ResourceInfo<?>>();
        try (var manager = new ResourceManager(null)) {
            var active = ResourceInfo.of(WaveData.class, "test", "registered.ogg");
            var registered = manager.fetchResource(active);
            String path = "retired.ogg";
            var retired = retireDescriptor(manager, path, collected);

            for (int attempt = 0; attempt < 20 && !retired.refersTo(null); attempt++) {
                System.gc();
                collected.remove(100);
            }

            assertTrue(retired.refersTo(null), "the class-level interner should not keep retired descriptors alive");
            assertSame(active, ResourceInfo.of(WaveData.class, "test", "registered.ogg"));
            assertSame(registered, manager.getResource(active));
            var replacement = ResourceInfo.of(WaveData.class, "test", path);
            assertSame(replacement, ResourceInfo.of(replacement.toString()));
        }
    }

    private static WeakReference<ResourceInfo<?>> retireDescriptor(
            ResourceManager manager, String path, ReferenceQueue<ResourceInfo<?>> collected) {
        var descriptor = ResourceInfo.of(WaveData.class, "test", path);
        var resource = manager.fetchResource(descriptor);
        resource.close();
        assertTrue(manager.unregisterIfUnused(descriptor, resource));
        return new WeakReference<>(descriptor, collected);
    }

    private static WeakReference<ClassLoader> cacheResourceFromDisposableLoader(ReferenceQueue<ClassLoader> collected)
            throws IOException {
        Class<? extends AbstractResource> type = isolateWaveDataClass();
        try (var manager = new ResourceManager(null)) {
            var descriptor = ResourceInfo.of(type, WaveData.STRING_MUSIC, "disposable.ogg");
            assertNotNull(manager.fetchResource(descriptor));
            assertSame(descriptor, ResourceInfo.of(type, WaveData.STRING_MUSIC, "disposable.ogg"));
        }
        return new WeakReference<>(type.getClassLoader(), collected);
    }

    private static Class<? extends AbstractResource> isolateWaveDataClass() throws IOException {
        String binaryName = WaveData.class.getName();
        String classFile = "/" + binaryName.replace('.', '/') + ".class";
        byte[] classBytes;
        try (var stream = WaveData.class.getResourceAsStream(classFile)) {
            assertNotNull(stream);
            classBytes = stream.readAllBytes();
        }

        class PluginLoader extends ClassLoader {
            PluginLoader() {
                super(WaveData.class.getClassLoader());
            }

            Class<? extends AbstractResource> defineResource() {
                return defineClass(binaryName, classBytes, 0, classBytes.length).asSubclass(AbstractResource.class);
            }
        }
        return new PluginLoader().defineResource();
    }

    @Test
    void concurrentFirstRequestsShareOneDescriptor() throws Exception {
        int workers = 8;
        var ready = new CountDownLatch(workers);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(workers);
        List<Future<ResourceInfo<WaveData>>> results = new ArrayList<>(workers);
        try {
            for (int i = 0; i < workers; i++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return ResourceInfo.of(WaveData.class, "test", "concurrent.ogg", "one", "two");
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            var first = results.get(0).get(5, TimeUnit.SECONDS);
            for (var result : results) {
                assertSame(first, result.get(5, TimeUnit.SECONDS));
            }
        } finally {
            executor.shutdownNow();
        }
    }

    static final class ResourceFamily {
        public static final class NestedResource extends NormalResource {
            public NestedResource(ResourceManager manager, ResourceInfo<NestedResource> descriptor) {
                super(manager, descriptor);
            }

            @Override
            protected void forceClose() {
            }
        }
    }
}
