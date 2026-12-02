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

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.audio.WaveData;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.visual.Font;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.FileSystemException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.Closeable;
import java.io.IOException;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for ResourceManager.
 *
 * @author XenoAmess
 * @version 0.167.4
 */
public class ResourceManagerTest {

    @Test
    void closesValuesAroundCyclesAndPreservesNestedCloseOrder() {
        var closed = new ArrayList<String>();
        class ClosingMap extends LinkedHashMap<String, Object> implements Closeable {
            private final String name;

            ClosingMap(String name) {
                this.name = name;
            }

            @Override
            public void close() {
                closed.add(name);
            }
        }
        var root = new ClosingMap("root");
        var child = new ClosingMap("child");
        root.put("self", root);
        root.put("first", child);
        child.put("parent", root);
        child.put("value", (Closeable) () -> closed.add("value"));
        root.put("alias", child);
        root.put("failure", (Closeable) () -> { throw new IOException("Injected close failure"); });
        root.put("last", (Closeable) () -> closed.add("last"));

        ResourceManager.closeMap(root);

        assertEquals(List.of("value", "child", "value", "child", "last"), closed);
    }

    @Test
    void closesValuesBeneathDeeplyNestedMaps() {
        Map<String, Object> root = new LinkedHashMap<>();
        Map<String, Object> leaf = root;
        for (int depth = 0; depth < 25_000; depth++) {
            Map<String, Object> nested = new LinkedHashMap<>();
            leaf.put("next", nested);
            leaf = nested;
        }
        var closed = new AtomicInteger();
        leaf.put("value", (Closeable) closed::incrementAndGet);

        ResourceManager.closeMap(root);

        assertEquals(1, closed.get());
    }

    @Test
    void textureLimitIsUnknownBeforeTheOwnerHasAnOpenGlContext() {
        try (var standalone = new ResourceManager(null); var game = new GameManager()) {
            var gameResources = game.getResourceManager();
            assertTrue(standalone.isGameThread());
            assertTrue(gameResources.isGameThread());
            assertAll(
                    () -> assertEquals(Long.MAX_VALUE, standalone.getMaxTextureSize()),
                    () -> assertEquals(Long.MAX_VALUE, gameResources.getMaxTextureSize()));
        }
    }

    @Test
    void unrelatedFetchesAndUsageProceedWhileAConstructorIsBusy() throws Exception {
        var callers = Executors.newFixedThreadPool(3);
        try (var manager = new ConstructorGate()) {
            try {
                var cached = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, "cached-font.ttc");
                Font font = manager.fetchResource(cached);
                assertNotNull(font);
                var missing = ResourceInfo.of(GatedResource.class, "test", "gated-resource");
                var first = callers.submit(() -> manager.fetchResource(missing));
                assertTrue(manager.constructing.await(5, TimeUnit.SECONDS));
                var fetchingSecond = new CountDownLatch(1);
                var second = callers.submit(() -> {
                    Thread.currentThread().interrupt();
                    fetchingSecond.countDown();
                    var resource = manager.fetchResource(missing);
                    assertTrue(Thread.interrupted(), "A waiting fetch preserves the caller's interrupt status");
                    return resource;
                });
                assertTrue(fetchingSecond.await(5, TimeUnit.SECONDS));

                var hit = callers.submit(() -> manager.fetchResource(cached));
                assertSame(font, hit.get(2, TimeUnit.SECONDS));
                var cold = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, "uncached-font.ttc");
                var miss = callers.submit(() -> manager.fetchResource(cold));
                assertNotNull(miss.get(2, TimeUnit.SECONDS));
                var usage = callers.submit(manager::usage);
                assertEquals(new ResourceManager.Usage(0, 0, 2), usage.get(2, TimeUnit.SECONDS));
                assertFalse(second.isDone());
                manager.release.countDown();

                GatedResource created = first.get(5, TimeUnit.SECONDS);
                assertNotNull(created);
                assertSame(created, second.get(5, TimeUnit.SECONDS));
                assertEquals(1, manager.constructions.get());
            } finally {
                manager.release.countDown();
            }
        } finally {
            callers.shutdownNow();
        }
    }

    @Test
    void explicitReplacementWaitsForTheConstructorOfTheSameDescriptor() throws Exception {
        var callers = Executors.newFixedThreadPool(2);
        try (var manager = new ConstructorGate()) {
            var descriptor = ResourceInfo.of(GatedResource.class, "test", "replaced-resource");
            var replacement = new GatedResource(descriptor, manager);
            var constructing = callers.submit(() -> manager.fetchResource(descriptor));
            try {
                assertTrue(manager.constructing.await(5, TimeUnit.SECONDS));
                var registering = new CountDownLatch(1);
                var registration = callers.submit(() -> {
                    registering.countDown();
                    manager.putResource(descriptor, replacement);
                });
                assertTrue(registering.await(5, TimeUnit.SECONDS));
                assertThrows(TimeoutException.class, () -> registration.get(100, TimeUnit.MILLISECONDS));
                manager.release.countDown();

                var resource = constructing.get(5, TimeUnit.SECONDS);
                assertNotNull(resource);
                assertNotSame(replacement, resource);
                registration.get(5, TimeUnit.SECONDS);
                assertSame(replacement, manager.fetchResource(descriptor));
                assertEquals(1, manager.constructions.get());
            } finally {
                manager.release.countDown();
            }
        } finally {
            callers.shutdownNow();
        }
    }

    @Test
    void closeIncludesAResourceWhoseConstructionWasAlreadyInProgress() throws Exception {
        var callers = Executors.newFixedThreadPool(2);
        var manager = new ConstructorGate();
        var descriptor = ResourceInfo.of(GatedResource.class, "test", "closed-resource");
        try {
            var constructing = callers.submit(() -> manager.fetchResource(descriptor));
            assertTrue(manager.constructing.await(5, TimeUnit.SECONDS));
            var closing = new CountDownLatch(1);
            var shutdown = callers.submit(() -> {
                closing.countDown();
                manager.close();
            });
            assertTrue(closing.await(5, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, () -> shutdown.get(100, TimeUnit.MILLISECONDS));
            manager.release.countDown();

            var resource = constructing.get(5, TimeUnit.SECONDS);
            shutdown.get(5, TimeUnit.SECONDS);
            assertEquals(1, resource.closeCalls);
            assertSame(resource, manager.fetchResource(descriptor));
        } finally {
            manager.release.countDown();
            callers.shutdownNow();
        }
    }

    @Test
    void failedConstructionCanBeRetriedWithANestedResourceDependency() {
        try (var manager = new ConstructorGate()) {
            manager.failFirst = true;
            manager.release.countDown();
            var descriptor = ResourceInfo.of(GatedResource.class, "test", "retry-resource");
            assertNull(manager.fetchResource(descriptor));
            assertNull(manager.getResource(descriptor));
            var resource = manager.fetchResource(descriptor);
            assertNotNull(resource);
            assertSame(resource, manager.fetchResource(descriptor));
            assertEquals(2, manager.constructions.get());
        }
    }

    @Test
    void cyclicConstructionAcrossThreadsFailsTheDependencyInsteadOfDeadlocking() throws Exception {
        var callers = Executors.newFixedThreadPool(2, task -> {
            Thread thread = new Thread(task, "cyclic-resource-construction");
            thread.setDaemon(true);
            return thread;
        });
        var manager = new CycleGate();
        try {
            var first = callers.submit(() -> manager.fetchResource(manager.first));
            var second = callers.submit(() -> manager.fetchResource(manager.second));
            assertNotNull(first.get(5, TimeUnit.SECONDS));
            assertNotNull(second.get(5, TimeUnit.SECONDS));
            assertEquals(1, manager.cycles.get());
            assertEquals(2, manager.usage().registeredResourceKeys());
            manager.close();
        } finally {
            callers.shutdownNow();
        }
    }

    private static final class CycleGate extends ResourceManager {
        private final ResourceInfo<CyclicResource> first = ResourceInfo.of(CyclicResource.class, "test", "first");
        private final ResourceInfo<CyclicResource> second = ResourceInfo.of(CyclicResource.class, "test", "second");
        private final CountDownLatch constructing = new CountDownLatch(2);
        private final AtomicInteger cycles = new AtomicInteger();

        private CycleGate() {
            super(null);
        }
    }

    public static final class CyclicResource extends NormalResource {
        public CyclicResource(ResourceManager manager, ResourceInfo<CyclicResource> descriptor)
                throws InterruptedException {
            super(manager, descriptor);
            var gate = (CycleGate) manager;
            gate.constructing.countDown();
            assertTrue(gate.constructing.await(5, TimeUnit.SECONDS));
            var dependency = descriptor.equals(gate.first) ? gate.second : gate.first;
            try {
                assertNotNull(manager.fetchResource(dependency));
            } catch (IllegalStateException cycle) {
                assertEquals("Cyclic resource construction dependency", cycle.getMessage());
                gate.cycles.incrementAndGet();
            }
        }

        @Override
        protected void forceClose() {
        }
    }

    private static final class ConstructorGate extends ResourceManager {
        private final CountDownLatch constructing = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final AtomicInteger constructions = new AtomicInteger();
        private boolean failFirst;

        private ConstructorGate() {
            super(null);
        }
    }

    public static final class GatedResource extends NormalResource {
        private int closeCalls;

        private GatedResource(ResourceInfo<GatedResource> descriptor, ResourceManager manager) {
            super(manager, descriptor);
        }

        public GatedResource(ResourceManager manager, ResourceInfo<GatedResource> descriptor)
                throws InterruptedException {
            this(descriptor, manager);
            ConstructorGate gate = (ConstructorGate) manager;
            int attempt = gate.constructions.incrementAndGet();
            gate.constructing.countDown();
            if (!gate.release.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Resource construction was not released");
            }
            if (gate.failFirst && attempt == 1) {
                throw new IllegalStateException("First construction failed");
            }
            var font = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, "nested-font.ttc");
            assertNotNull(manager.fetchResource(font));
        }

        @Override
        public synchronized void close() {
            super.close();
            closeCalls++;
        }

        @Override
        protected void forceClose() {
        }
    }

    @Test
    void storesAnImplementationUsingTheDescriptorType() {
        ResourceManager manager = new GameManager().getResourceManager();
        ResourceInfo<WaveData> descriptor = ResourceInfo.of(WaveData.class, "music", "variant.ogg");
        WaveData variant = new WaveData(manager, descriptor) { };

        manager.putResource(descriptor, variant);

        assertTrue(manager.ifExistResource(descriptor));
        assertSame(variant, manager.getResource(descriptor));
        assertSame(variant, manager.fetchResource(descriptor));
    }

    @Test
    void rejectsMismatchedJsonDescriptorOnLookup() {
        ResourceManager manager = new GameManager().getResourceManager();
        String descriptor = ResourceInfo.of(Texture.class, Texture.STRING_PICTURE, "lookup.png").toString();

        assertThrows(IllegalArgumentException.class, () -> manager.getResource(Font.class, descriptor));
        assertNull(manager.getResource(Texture.class, descriptor));
    }

    @Test
    void rejectsMismatchedJsonDescriptorBeforeConstructingResource() {
        ResourceManager manager = new GameManager().getResourceManager();
        String descriptor = ResourceInfo.of(Texture.class, Texture.STRING_PICTURE, "uncached.png").toString();

        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> manager.fetchResource(Font.class, descriptor));

        assertTrue(failure.getMessage().contains(Font.class.getName()));
        assertTrue(failure.getMessage().contains(Texture.class.getName()));
        assertNull(manager.getResource(Texture.class, descriptor));
        assertNull(manager.getResource(ResourceInfo.of(Font.class, Texture.STRING_PICTURE, "uncached.png")));
    }

    @Test
    void rejectsMismatchedJsonDescriptorWhenResourceIsAlreadyCached() {
        ResourceManager manager = new GameManager().getResourceManager();
        String descriptor = ResourceInfo.of(Texture.class, Texture.STRING_PICTURE, "cached.png").toString();
        Texture texture = manager.fetchResource(Texture.class, descriptor);
        assertNotNull(texture);

        assertThrows(IllegalArgumentException.class, () -> manager.fetchResource(Font.class, descriptor));

        assertSame(texture, manager.getResource(Texture.class, descriptor));
        assertSame(texture, manager.fetchResource(Texture.class, descriptor));
    }

    @Test
    void rejectsUnusableJsonDescriptorsBeforeAccessingTheCache() {
        String fontClass = Font.class.getName();
        List<String> invalidDescriptors = List.of(
                "null", "[]", "[\"" + fontClass + "\"]", "[\"" + fontClass + "\",\"ttfFile\",null]",
                "[\"no.such.MissingResource\",\"ttfFile\",\"font.ttc\"]",
                "[\"java.lang.String\",\"ttfFile\",\"font.ttc\"]", "[");

        try (var manager = new ResourceManager(null)) {
            var descriptor = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, "font.ttc");
            Font font = manager.fetchResource(descriptor);
            assertNotNull(font);

            assertAll(invalidDescriptors.stream().<Executable>map(json -> () -> assertAll(json,
                    () -> assertNull(ResourceInfo.of(json)),
                    () -> assertInvalidResourceJson(() -> manager.fetchResource(Font.class, json)),
                    () -> assertInvalidResourceJson(() -> manager.getResource(Font.class, json)),
                    () -> assertInvalidResourceJson(() -> manager.ifExistResource(json)),
                    () -> assertInvalidResourceJson(() -> manager.putResource(json, font)))));

            assertSame(font, manager.fetchResource(Font.class, descriptor.toString()));
            assertSame(font, manager.getResource(Font.class, descriptor.toString()));
            assertTrue(manager.ifExistResource(descriptor.toString()));
        }
    }

    @Test
    void rejectsTrailingJsonBeforeReadingOrChangingResourceEntries() {
        var cached = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, "existing-font.ttc", "{[]}");
        var missing = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, "uncached-font.ttc");
        String concatenated = cached + "\n" + missing;
        String partial = missing + "\n{";

        try (var manager = new ResourceManager(null)) {
            Font original = manager.fetchResource(cached);
            assertNotNull(original);
            assertSame(original, manager.fetchResource(Font.class, " \n" + cached + "\t\r\n"));
            assertSame(original, manager.fetchResource(Font.class, "/* font */\n" + cached + "\n// end\n"));
            var replacement = new Font(manager, cached);
            assertAll(
                    () -> assertNull(ResourceInfo.of(concatenated)),
                    () -> assertNull(ResourceInfo.of(partial)),
                    () -> assertInvalidResourceJson(() -> manager.getResource(Font.class, concatenated)),
                    () -> assertInvalidResourceJson(() -> manager.ifExistResource(concatenated)),
                    () -> assertInvalidResourceJson(() -> manager.fetchResource(Font.class, partial)),
                    () -> assertNull(manager.getResource(missing)),
                    () -> assertInvalidResourceJson(() -> manager.putResource(concatenated, replacement)),
                    () -> assertSame(original, manager.getResource(cached)));
        }
    }

    private static void assertInvalidResourceJson(Executable action) {
        var failure = assertThrows(IllegalArgumentException.class, action);
        assertTrue(failure.getMessage().contains("Invalid resource descriptor JSON"));
    }

    @Test
    public void testGetFileSystemManager() {
        assertNotNull(ResourceManager.getFILE_SYSTEM_MANAGER());
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "RUN_LONG_TESTS", matches = "true")
    void vfsReleasesUnusedHandlesWhileSharingAFileThatIsStillOpen(@TempDir Path directory) throws Exception {
        Path activePath = Files.writeString(directory.resolve("active.txt"), "still readable");
        Path idlePath = Files.writeString(directory.resolve("idle.txt"), "transient");
        var collected = new ReferenceQueue<FileObject>();
        var retired = new WeakReference<>(ResourceManager.resolveFile(idlePath.toUri().toString()), collected);

        try (FileObject active = ResourceManager.resolveFile(activePath.toUri().toString());
             var input = active.getContent().getInputStream()) {
            for (int attempt = 0; attempt < 20 && !retired.refersTo(null); attempt++) {
                System.gc();
                collected.remove(100);
            }
            assertTrue(retired.refersTo(null), "unused file should be reclaimed without memory exhaustion");
            assertSame(active, ResourceManager.resolveFile(activePath.toString()));
            assertEquals("still readable", new String(input.readAllBytes(), UTF_8));
            assertEquals("transient", ResourceManager.loadString(idlePath.toString()));
        }
    }

    @Test
    void readsAnArchiveMemberAndItsRelativeSibling(@TempDir Path directory) throws Exception {
        Path archive = directory.resolve("assets.zip");
        try (var output = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (String name : List.of("map.txt", "tiles.txt")) {
                output.putNextEntry(new ZipEntry("data/" + name));
                output.write(name.getBytes(UTF_8));
                output.closeEntry();
            }
        }

        FileObject file = ResourceManager.resolveFile("zip:" + archive.toUri() + "!/data/map.txt");
        assertNotNull(file);
        try (file; FileObject sibling = file.getParent().resolveFile("tiles.txt")) {
            assertEquals("map.txt", ResourceManager.loadString(file));
            assertEquals("tiles.txt", ResourceManager.loadString(sibling));
        } finally {
            ResourceManager.getFILE_SYSTEM_MANAGER().closeFileSystem(file.getFileSystem());
        }
    }

    @Test
    public void testResolveFileExisting() throws FileSystemException {
        // Test resolving the project directory (always exists)
        FileObject fileObject = ResourceManager.resolveFile(".");
        assertNotNull(fileObject);
        assertTrue(fileObject.exists());
    }

    @Test
    public void testResolveFileNonExisting() {
        // Test resolving a non-existing file
        FileObject fileObject = ResourceManager.resolveFile("/non/existing/path/file.txt");
        // Should return a FileObject even if it doesn't exist
        assertNotNull(fileObject);
    }

    @Test
    public void testResolveFileEmptyString() {
        // Test with empty string
        FileObject fileObject = ResourceManager.resolveFile("");
        assertNotNull(fileObject);
    }

    @Test
    public void testLoadStringExistingFile() throws Exception {
        // Create a temp file
        java.nio.file.Path tempFile = java.nio.file.Files.createTempFile("test_load_", ".txt");
        String testContent = "Test content for ResourceManager";
        java.nio.file.Files.writeString(tempFile, testContent);

        try {
            String loaded = ResourceManager.loadString(tempFile.toString());
            assertEquals(testContent, loaded);
        } finally {
            java.nio.file.Files.deleteIfExists(tempFile);
        }
    }

    @Test
    void resolvesLiteralPercentNamesAndStillSupportsEscapedPaths(@TempDir Path directory) throws Exception {
        Path rawPercent = Files.writeString(directory.resolve("scene 100% #1.txt"), "literal percent");
        Path literalEscape = Files.writeString(directory.resolve("icon%20one.txt"), "literal escape");
        Path decodedEscape = Files.writeString(directory.resolve("icon one.txt"), "decoded escape");
        Files.writeString(directory.resolve("legacy name.txt"), "legacy escape");

        var descriptor = ResourceInfo.of(Texture.class, Texture.STRING_PICTURE, literalEscape.toString());
        assertAll(
                () -> assertEquals("literal percent", ResourceManager.loadString(rawPercent.toString())),
                () -> assertEquals("literal escape", ResourceManager.loadString(literalEscape.toString())),
                () -> assertEquals("literal escape", ResourceManager.loadString(descriptor.getFileObject())),
                () -> assertEquals("decoded escape", ResourceManager.loadString(decodedEscape.toUri().toString())),
                () -> assertEquals("literal escape", ResourceManager.loadString(literalEscape.toUri().toString())),
                () -> assertEquals("legacy escape",
                        ResourceManager.loadString(directory.resolve("legacy%20name.txt").toString())));
    }

    @Test
    void resolvesAMissingLiteralPercentPathBeforeItIsCreated(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("later 100%.txt");
        try (FileObject handle = ResourceManager.resolveFile(file.toString())) {
            assertNotNull(handle);
            Files.writeString(file, "created later");
            assertTrue(handle.exists());
            assertEquals("created later", ResourceManager.loadString(handle));
        }
    }

    @Test
    public void testLoadStringNonExistingFile() {
        String result = ResourceManager.loadString("/non/existing/file.txt");
        assertEquals("", result);
    }

    @Test
    public void testLoadStringEmptyString() {
        String result = ResourceManager.loadString("");
        assertEquals("", result);
    }

    @Test
    public void testLoadStringFromFileObjectNull() {
        String result = ResourceManager.loadString((FileObject) null);
        assertEquals("", result);
    }

    @Test
    public void testLoadStringWithUnicode() throws Exception {
        java.nio.file.Path tempFile = java.nio.file.Files.createTempFile("unicode_test_", ".txt");
        String testContent = "Unicode test: 你好世界 ñáéíóú 日本語";
        java.nio.file.Files.writeString(tempFile, testContent);

        try {
            String loaded = ResourceManager.loadString(tempFile.toString());
            assertEquals(testContent, loaded);
        } finally {
            java.nio.file.Files.deleteIfExists(tempFile);
        }
    }

    @Test
    public void testLoadStringWithSpecialCharacters() throws Exception {
        java.nio.file.Path tempFile = java.nio.file.Files.createTempFile("special_chars_", ".txt");
        String testContent = "Special: <>&\"'\n\t\r\\/";
        java.nio.file.Files.writeString(tempFile, testContent);

        try {
            String loaded = ResourceManager.loadString(tempFile.toString());
            assertEquals(testContent, loaded);
        } finally {
            java.nio.file.Files.deleteIfExists(tempFile);
        }
    }

    @Test
    public void testLoadStringWithMultipleLines() throws Exception {
        java.nio.file.Path tempFile = java.nio.file.Files.createTempFile("multi_line_", ".txt");
        String testContent = "Line 1\nLine 2\nLine 3\n";
        java.nio.file.Files.writeString(tempFile, testContent);

        try {
            String loaded = ResourceManager.loadString(tempFile.toString());
            assertEquals(testContent, loaded);
        } finally {
            java.nio.file.Files.deleteIfExists(tempFile);
        }
    }

    @Test
    public void testLoadStringEmptyFile() throws Exception {
        java.nio.file.Path tempFile = java.nio.file.Files.createTempFile("empty_", ".txt");
        // Create empty file

        try {
            String loaded = ResourceManager.loadString(tempFile.toString());
            assertEquals("", loaded);
        } finally {
            java.nio.file.Files.deleteIfExists(tempFile);
        }
    }
}
