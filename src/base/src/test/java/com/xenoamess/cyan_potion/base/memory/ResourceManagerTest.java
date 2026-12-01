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

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
    void cachedResourcesAreAvailableWhileAnUnrelatedDescriptorIsBeingConstructed() throws Exception {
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
                    fetchingSecond.countDown();
                    return manager.fetchResource(missing);
                });
                assertTrue(fetchingSecond.await(5, TimeUnit.SECONDS));

                var hit = callers.submit(() -> manager.fetchResource(cached));
                assertSame(font, hit.get(2, TimeUnit.SECONDS));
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

    private static final class ConstructorGate extends ResourceManager {
        private final CountDownLatch constructing = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final AtomicInteger constructions = new AtomicInteger();

        private ConstructorGate() {
            super(null);
        }
    }

    public static final class GatedResource extends NormalResource {
        public GatedResource(ResourceManager manager, ResourceInfo<GatedResource> descriptor)
                throws InterruptedException {
            super(manager, descriptor);
            ConstructorGate gate = (ConstructorGate) manager;
            gate.constructions.incrementAndGet();
            gate.constructing.countDown();
            if (!gate.release.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Resource construction was not released");
            }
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
