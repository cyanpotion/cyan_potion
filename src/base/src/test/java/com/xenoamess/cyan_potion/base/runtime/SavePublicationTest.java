package com.xenoamess.cyan_potion.base.runtime;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.io.SegmentedStringWriter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.nio.file.ExtendedOpenOption;
import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.io.AtomicFile;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import groovy.lang.GroovyClassLoader;
import groovy.lang.GroovyObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.AnnotatedElementContext;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.io.TempDirFactory;
import org.lwjgl.Version;
import org.lwjgl.system.Configuration;
import org.lwjgl.system.Platform;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLockInterruptionException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SavePublicationTest {
    private static final int SAVES_PER_PROCESS = 4;
    private static final int WRITER_DIAGNOSTIC_BYTES = 8192;

    @TempDir
    Path temp;

    @Test
    void invalidNextGenerationLeavesPublishedSaveReadableAndRetryable() throws Exception {
        Path directory = temp.resolve("rotating save");
        SaveFileObject slot = open(directory);
        assertFalse(slot.exist());
        slot.save(List.of(new Payload(7)));
        String status = Files.readString(directory.resolve("status"));

        assertThrows(IllegalStateException.class, () -> slot.save(List.of(new BrokenPayload())));
        assertEquals(status, Files.readString(directory.resolve("status")));
        assertEquals(7, ((Payload) slot.load().get(0)).value);
        String statusAfterRead = Files.readString(directory.resolve("status"));
        assertFalse(Files.exists(directory.resolve("1")));

        Path blocked = Files.createDirectory(directory.resolve("1"));
        assertThrows(IllegalStateException.class, () -> slot.save(List.of(new Payload(8))));
        assertEquals(0, slot.getNowIndex());
        assertEquals(statusAfterRead, Files.readString(directory.resolve("status")));
        Files.delete(blocked);

        slot.save(List.of(new Payload(8)));
        SaveFileObject reopened = open(directory);
        assertEquals(1, reopened.getNowIndex());
        assertEquals(8, ((Payload) reopened.load().get(0)).value);
        try (var files = Files.list(directory)) {
            assertTrue(files.noneMatch(file -> file.getFileName().toString().endsWith(".tmp")));
        }
    }

    @Test
    void publishedSlotDiagnosticsUsePathsWhileTheSlotIsLocked() throws Exception {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject slot = saves.getCurrentSaveFileObject();
        TextPayload payload = new TextPayload();
        payload.text = "fixture-saved-text-for-diagnostics";
        slot.save(List.of(payload));
        Path directory = temp.resolve("save-test/0");
        Path statusPath = directory.resolve("status");
        Path generationPath = directory.resolve("0");
        String status = Files.readString(statusPath);
        String generation = Files.readString(generationPath);
        assertTrue(generation.contains(payload.text));

        var worker = Executors.newSingleThreadExecutor();
        try (var channel = FileChannel.open(directory.resolve(".save-slot.lock"), StandardOpenOption.WRITE);
             var access = channel.lock()) {
            var diagnostics = worker.submit(() -> List.of(saves.toString(), slot.toString()))
                    .get(5, TimeUnit.SECONDS);
            assertTrue(diagnostics.get(0).contains(saves.getCurrentSaveFilePath()));
            for (String description : diagnostics) {
                assertTrue(description.contains(slot.getPath()));
                assertFalse(description.contains(payload.text));
            }
            assertEquals(status, Files.readString(statusPath));
            assertEquals(generation, Files.readString(generationPath));
        } finally {
            worker.shutdownNow();
        }

        assertEquals(payload.text, ((TextPayload) slot.load().get(0)).text);
    }

    @Test
    void saveSlotKeysUseTheOwnerAndRealDirectory() throws Exception {
        SaveManager saves = manager().getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject original = saves.getCurrentSaveFileObject();
        original.save(List.of(new Payload(7)));
        SaveFileObject alias = new SaveFileObject(saves, temp.resolve("save-test/0").toUri().toString());
        SaveFileObject anotherSlot = saves.getSaveFileObject(1);
        SaveManager otherSession = manager().getSaveManager();
        otherSession.setCurrentSaveFilePath(temp + "/");
        otherSession.init();
        SaveFileObject otherOwner = otherSession.getCurrentSaveFileObject();

        assertAll(
                () -> assertEquals(original, alias),
                () -> assertEquals(alias, original),
                () -> assertNotEquals(original, anotherSlot),
                () -> assertNotEquals(original, otherOwner),
                () -> {
                    var keys = new HashMap<SaveFileObject, String>();
                    keys.put(original, "original");
                    keys.put(otherOwner, "other owner");
                    assertEquals("original", keys.get(alias));
                    assertEquals("other owner", keys.get(otherOwner));
                    assertEquals(2, keys.size());

                    saves.pickCurrentSaveFileObject(1);
                    assertEquals("original", keys.get(alias));
                    saves.setCurrentSaveFilePath(temp.resolve("replacement root") + "/");
                    saves.init();
                    assertEquals("original", keys.get(alias));
                    assertEquals(7, loadValue(original));
                }
        );
    }

    @Test
    void saveManagerKeysSurviveConfiguringAndSelectingSlots() {
        SaveManager saves = manager().getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        var keys = new HashMap<SaveManager, String>();
        keys.put(saves, "manager");
        saves.setCurrentSaveFilePath(temp.resolve("configured root") + "/");

        assertAll(
                () -> assertEquals("manager", keys.get(saves)),
                () -> {
                    saves.init();
                    saves.getCurrentSaveFileObject().save(List.of(new Payload(7)));
                    assertEquals("manager", keys.get(saves));
                    saves.pickCurrentSaveFileObject(1);
                    assertEquals("manager", keys.get(saves));
                },
                () -> {
                    SaveManager otherSession = manager().getSaveManager();
                    otherSession.setCurrentSaveFilePath(saves.getCurrentSaveFilePath());
                    otherSession.pickCurrentSaveFileObject(1);
                    assertNotEquals(saves, otherSession);
                    assertFalse(keys.containsKey(otherSession));
                }
        );
    }

    @Test
    void handlesOpenedThroughPathAliasesFollowThePublishedGeneration() throws Exception {
        Path directory = temp.resolve("shared slot");
        SaveFileObject first = open(directory);
        SaveFileObject second = open(directory.toUri().toString());
        assertFalse(second.exist());

        first.save(List.of(new Payload(7)));
        assertTrue(second.exist());
        assertEquals(7, loadValue(second));
        second.save(List.of(new Payload(8)));

        assertEquals(7, readGeneration(directory, 0));
        assertEquals(8, readGeneration(directory, 1));
        assertEquals(1, first.getNowIndex());
        assertEquals(8, loadValue(first));
        SaveFileObject reopened = open(directory);
        assertEquals(1, reopened.getNowIndex());
        assertEquals(8, loadValue(reopened));
    }

    @Test
    void concurrentHandlesRotateFromThePreviouslyPublishedGeneration() throws Exception {
        Path directory = temp.resolve("wrapping slot");
        SaveFileObject first = open(directory);
        first.save(List.of(new Payload(7)));
        Files.move(directory.resolve("0"), directory.resolve("9"));
        Files.writeString(directory.resolve("status"), """
                {"version":"old","lastSaveTime":1,"lastLoadTime":2,"nowIndex":9}
                """);
        SaveFileObject second = open(directory.toUri().toString());
        assertEquals(9, first.getNowIndex());
        assertEquals(7, loadValue(second));

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var firstSave = workers.submit(() -> saveAfterStart(first, 8, ready, start));
            var secondSave = workers.submit(() -> saveAfterStart(second, 9, ready, start));
            try {
                assertTrue(ready.await(5, TimeUnit.SECONDS));
            } finally {
                start.countDown();
            }
            firstSave.get(5, TimeUnit.SECONDS);
            secondSave.get(5, TimeUnit.SECONDS);
        } finally {
            workers.shutdownNow();
        }

        assertEquals(7, readGeneration(directory, 9));
        int latest = readGeneration(directory, 1);
        assertEquals(Set.of(8, 9), Set.of(readGeneration(directory, 0), latest));
        assertEquals(1, first.getNowIndex());
        assertEquals(1, second.getNowIndex());
        assertEquals(latest, loadValue(first));
        assertEquals(latest, loadValue(second));
    }

    @Test
    void slotSaveTimeFollowsPublicationOrderWhenSerializationFinishesOutOfOrder() throws Exception {
        Path directory = temp.resolve("publication time across writers");
        SaveFileObject slow = open(directory);
        SaveFileObject fast = open(directory.toUri().toString());
        var mapper = DataCenter.getObjectMapper();
        CountDownLatch serializing = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        var worker = Executors.newSingleThreadExecutor();
        try {
            var delayed = worker.submit(() -> slow.save(List.of(new BlockingPayload(7, serializing, finish))));
            SaveFileObjectStatus first;
            long firstCapture;
            try {
                assertTrue(serializing.await(5, TimeUnit.SECONDS));
                Thread.sleep(30);
                fast.save(List.of(new Payload(8)));
                first = fast.getSaveFileObjectStatus();
                assertEquals(0, first.getNowIndex());
                firstCapture = mapper.readTree(directory.resolve("0").toFile()).path("saveTime").longValue();
            } finally {
                finish.countDown();
            }
            delayed.get(5, TimeUnit.SECONDS);

            SaveFileObject reopened = open(directory);
            SaveFileObjectStatus latest = reopened.getSaveFileObjectStatus();
            long latestCapture = mapper.readTree(directory.resolve("1").toFile()).path("saveTime").longValue();
            assertAll(
                    () -> assertEquals(1, latest.getNowIndex()),
                    () -> assertEquals(7, loadValue(reopened)),
                    () -> assertTrue(latestCapture < firstCapture),
                    () -> assertTrue(latest.getLastSaveTime() >= first.getLastSaveTime(),
                            () -> "Publication time moved from " + first.getLastSaveTime() + " to " + latest.getLastSaveTime())
            );
        } finally {
            worker.shutdownNow();
        }
    }

    @Test
    void concurrentProcessesPublishEveryGeneration() throws Exception {
        Path directory = temp.resolve("cross-process slot");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(0)));
        Path coordination = Files.createDirectory(temp.resolve("writers"));
        Path arguments = coordination.resolve("writers.args");
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        Files.writeString(arguments, "-cp\n\"" + classpath.replace("\\", "\\\\").replace("\"", "\\\"") + "\"\n");

        Process first = startWriter(directory.toString(), coordination, arguments, 0);
        Process second = null;
        try {
            second = startWriter(directory.toUri().toString(), coordination, arguments, 1);
            assertTrue(first.waitFor(35, TimeUnit.SECONDS), () -> "First writer timed out" + writerDiagnostics(coordination));
            assertTrue(second.waitFor(35, TimeUnit.SECONDS), () -> "Second writer timed out" + writerDiagnostics(coordination));
            int firstExit = first.exitValue();
            int secondExit = second.exitValue();
            assertTrue(firstExit == 0 && secondExit == 0,
                    () -> "Writer 0 exited with " + firstExit + ", writer 1 exited with " + secondExit
                            + writerDiagnostics(coordination));
        } finally {
            try {
                stopWriter(first);
            } finally {
                stopWriter(second);
            }
        }

        assertEquals(2 * SAVES_PER_PROCESS, slot.getNowIndex());
        Set<Integer> actual = new HashSet<>();
        Set<Integer> expected = new HashSet<>();
        for (int index = 0; index <= 2 * SAVES_PER_PROCESS; index++) {
            actual.add(readGeneration(directory, index));
            expected.add(index);
        }
        assertEquals(expected, actual);

        Set<String> libraryNames = Set.of(System.mapLibraryName("lwjgl"), System.mapLibraryName("lwjgl_rpmalloc"));
        try (var files = Files.find(coordination, Integer.MAX_VALUE,
                (path, attributes) -> attributes.isRegularFile() && libraryNames.contains(path.getFileName().toString()))) {
            List<Path> extractedLibraries = files.toList();
            assertTrue(extractedLibraries.isEmpty(), () -> "LWJGL libraries extracted inside the fixture: " + extractedLibraries);
        }
    }

    @Test
    void readsBackupWithAReadOnlySlotLock() throws Exception {
        Path directory = temp.resolve("read-only lock backup");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        Path lock = directory.resolve(".save-slot.lock");
        Path status = directory.resolve("status");
        String published = Files.readString(status);

        setLockReadOnly(lock, true);
        try {
            assumeFalse(Files.isWritable(lock), "The file system must enforce read-only lock permissions");
            assertTrue(Files.isWritable(directory));
            assertThrows(IllegalStateException.class, () -> slot.save(List.of(new Payload(8))));
            assertAll(
                    () -> assertTrue(slot.exist()),
                    () -> assertEquals(7, loadValue(slot)),
                    () -> assertEquals(7, loadValue(open(directory))),
                    () -> assertEquals(published, Files.readString(status)),
                    () -> assertTrue(Files.notExists(directory.resolve("1")))
            );
        } finally {
            setLockReadOnly(lock, false);
        }

        slot.save(List.of(new Payload(8)));
        assertEquals(1, slot.getNowIndex());
        assertEquals(8, loadValue(slot));
    }

    @Test
    void readOnlySlotLockWaitsForAnExclusiveLockInAnotherProcess() throws Exception {
        Path directory = temp.resolve("shared read lock slot");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        Path lock = directory.resolve(".save-slot.lock");
        Path coordination = Files.createDirectory(temp.resolve("lock holder")).toRealPath();
        Path ready = coordination.resolve("ready");
        Path release = coordination.resolve("release");
        var worker = Executors.newSingleThreadExecutor();
        Process holder = startLockHolder(lock, coordination);
        try (var output = holder.getInputStream()) {
            awaitLockHolder(ready, holder, output);
            setLockReadOnly(lock, true);
            assumeFalse(Files.isWritable(lock), "The file system must enforce read-only lock permissions");

            CountDownLatch readerStarted = new CountDownLatch(1);
            var reader = worker.submit(() -> {
                readerStarted.countDown();
                return loadValue(slot);
            });
            assertTrue(readerStarted.await(5, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, () -> reader.get(300, TimeUnit.MILLISECONDS));

            Files.createFile(release);
            assertEquals(7, reader.get(10, TimeUnit.SECONDS));
            assertTrue(holder.waitFor(10, TimeUnit.SECONDS), "Holder did not release the slot");
            assertEquals(0, holder.exitValue(), new String(output.readNBytes(WRITER_DIAGNOSTIC_BYTES), StandardCharsets.UTF_8));
        } finally {
            try {
                Files.writeString(release, "");
                holder.waitFor(5, TimeUnit.SECONDS);
            } finally {
                try {
                    stopWriter(holder);
                } finally {
                    worker.shutdownNow();
                    setLockReadOnly(lock, false);
                }
            }
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void interruptedSlotWaitsFinishBeforeTheExternalHolderReleases() throws Exception {
        Path directory = temp.resolve("interruptible save slot");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        Path lock = directory.resolve(".save-slot.lock");
        String published = Files.readString(directory.resolve("status"));
        Path coordination = Files.createDirectory(temp.resolve("interruptible lock holder"));
        Path release = coordination.resolve("release");
        var workers = Executors.newFixedThreadPool(3);
        Process holder = startLockHolder(lock, coordination);
        try (var output = holder.getInputStream()) {
            awaitLockHolder(coordination.resolve("ready"), holder, output);
            var writerThread = new AtomicReference<Thread>();
            var writer = startInterruptedSlotAttempt(workers, writerThread, () -> slot.save(List.of(new Payload(8))));
            awaitFileLock(writerThread);

            var sameSlotThread = new AtomicReference<Thread>();
            var sameSlot = startInterruptedSlotAttempt(workers, sameSlotThread, () -> slot.save(List.of(new Payload(9))));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!waitingForSlotMonitor(sameSlotThread.get()) && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertTrue(waitingForSlotMonitor(sameSlotThread.get()), "The second save did not reach the held slot monitor");

            interruptSlotAttempt(workers, sameSlotThread, sameSlot);
            interruptSlotAttempt(workers, writerThread, writer);
            var openingThread = new AtomicReference<Thread>();
            var opening = startInterruptedSlotAttempt(workers, openingThread, () -> open(directory));
            awaitFileLock(openingThread);
            interruptSlotAttempt(workers, openingThread, opening);

            assertTrue(holder.isAlive());
            assertTrue(Files.notExists(release));
            assertEquals(published, Files.readString(directory.resolve("status")));
            try (var files = Files.list(directory)) {
                assertTrue(files.noneMatch(file -> file.getFileName().toString().endsWith(".tmp")));
            }
            Files.createFile(release);
            assertTrue(holder.waitFor(10, TimeUnit.SECONDS), "Holder did not release the slot");
            assertEquals(0, holder.exitValue(), new String(output.readNBytes(WRITER_DIAGNOSTIC_BYTES), StandardCharsets.UTF_8));
        } finally {
            try {
                Files.writeString(release, "");
                stopWriter(holder);
            } finally {
                workers.shutdownNow();
                assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS));
            }
        }

        slot.save(List.of(new Payload(10)));
        assertEquals(1, slot.getNowIndex());
        assertEquals(10, loadValue(slot));
    }

    private static Future<?> startInterruptedSlotAttempt(ExecutorService workers, AtomicReference<Thread> thread,
                                                         Runnable operation) {
        return workers.submit(() -> {
            thread.set(Thread.currentThread());
            var failure = assertThrows(IllegalStateException.class, operation::run);
            assertInstanceOf(FileLockInterruptionException.class, failure.getCause());
            assertTrue(Thread.currentThread().isInterrupted(), "The attempt must preserve the interrupt");
        });
    }

    private static void interruptSlotAttempt(ExecutorService workers, AtomicReference<Thread> thread, Future<?> attempt)
            throws ExecutionException, InterruptedException, TimeoutException {
        workers.submit(() -> thread.get().interrupt()).get(2, TimeUnit.SECONDS);
        attempt.get(2, TimeUnit.SECONDS);
    }

    private static boolean waitingForSlotMonitor(Thread operation) {
        if (operation == null || operation.getState() != Thread.State.WAITING) return false;
        for (StackTraceElement frame : operation.getStackTrace()) {
            if (frame.getMethodName().equals("lockSlotInThisProcess")
                    && frame.getClassName().equals(SaveFileObject.class.getName())) return true;
        }
        return false;
    }

    @Test
    void concurrentWritesWithHardLinkedSlotLocksWaitForTheExternalHolder() throws Exception {
        Path firstDirectory = temp.resolve("slot 0");
        Path secondDirectory = temp.resolve("slot 1");
        SaveFileObject first = open(firstDirectory);
        SaveFileObject second = open(secondDirectory);
        SaveFileObject independent = open(temp.resolve("slot 2"));
        first.save(List.of(new Payload(1)));
        second.save(List.of(new Payload(2)));
        Path lock = firstDirectory.resolve(".save-slot.lock");
        Path alias = secondDirectory.resolve(".save-slot.lock");
        Files.delete(alias);
        Files.createLink(alias, lock);
        assertTrue(Files.isSameFile(lock, alias));

        Path coordination = Files.createDirectory(temp.resolve("aliased lock holder")).toRealPath();
        Path release = coordination.resolve("release");
        Process holder = startLockHolder(lock, coordination);
        var workers = Executors.newFixedThreadPool(3);
        try (var output = holder.getInputStream()) {
            awaitLockHolder(coordination.resolve("ready"), holder, output);
            var firstThread = new AtomicReference<Thread>();
            var firstWrite = workers.submit(() -> {
                firstThread.set(Thread.currentThread());
                first.save(List.of(new Payload(7)));
            });
            awaitFileLock(firstThread);

            var secondWrite = workers.submit(() -> second.save(List.of(new Payload(8))));
            assertThrows(TimeoutException.class, () -> secondWrite.get(1, TimeUnit.SECONDS));
            workers.submit(() -> independent.save(List.of(new Payload(9)))).get(5, TimeUnit.SECONDS);
            Files.createFile(release);
            firstWrite.get(10, TimeUnit.SECONDS);
            secondWrite.get(10, TimeUnit.SECONDS);
            assertTrue(holder.waitFor(10, TimeUnit.SECONDS), "Holder did not release the slot");
            assertEquals(0, holder.exitValue(), new String(output.readNBytes(WRITER_DIAGNOSTIC_BYTES), StandardCharsets.UTF_8));
        } finally {
            try {
                Files.writeString(release, "");
                holder.waitFor(5, TimeUnit.SECONDS);
            } finally {
                try {
                    stopWriter(holder);
                } finally {
                    workers.shutdownNow();
                    assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS));
                }
            }
        }

        assertEquals(7, readGeneration(firstDirectory, 1));
        assertEquals(8, readGeneration(secondDirectory, 1));
        assertEquals(9, loadValue(independent));
    }

    private static void awaitFileLock(AtomicReference<Thread> operation) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!waitingForFileLock(operation.get()) && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertTrue(waitingForFileLock(operation.get()), "The operation did not reach the held file lock");
    }

    private static boolean waitingForFileLock(Thread operation) {
        if (operation != null) {
            for (StackTraceElement frame : operation.getStackTrace()) {
                String owner = frame.getClassName();
                String method = frame.getMethodName();
                if ((method.equals("lock") && (owner.equals(FileChannel.class.getName())
                        || owner.equals(SaveFileObject.class.getName() + "$SlotLockChannel")))
                        || (method.equals("lockSlotFile") && owner.equals(SaveFileObject.class.getName()))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Process startLockHolder(Path lock, Path coordination) throws IOException, URISyntaxException {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Path testClasses = Path.of(SavePublicationTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        ProcessBuilder builder = new ProcessBuilder(java.toString(), "-Djava.io.tmpdir=" + coordination,
                "-cp", testClasses.toString(), SlotLockHolderProcess.class.getName(), lock.toString(), coordination.toString())
                .directory(coordination.toFile()).redirectErrorStream(true);
        for (String variable : List.of("TEMP", "TMP", "TMPDIR")) {
            builder.environment().put(variable, coordination.toString());
        }
        return builder.start();
    }

    private static void awaitLockHolder(Path ready, Process holder, InputStream output)
            throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (Files.notExists(ready) && holder.isAlive() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        if (!Files.isRegularFile(ready)) {
            stopWriter(holder);
            String diagnostics = holder.isAlive() ? "" :
                    new String(output.readNBytes(WRITER_DIAGNOSTIC_BYTES), StandardCharsets.UTF_8);
            throw new AssertionError("Holder did not lock the slot. " + diagnostics);
        }
    }

    private static void setLockReadOnly(Path lock, boolean readOnly) throws IOException {
        if (Files.getFileStore(lock).supportsFileAttributeView("posix")) {
            Files.setPosixFilePermissions(lock, PosixFilePermissions.fromString(readOnly ? "r--r--r--" : "rw-r--r--"));
        } else {
            Files.setAttribute(lock, "dos:readonly", readOnly);
        }
    }

    @Test
    void statusLostDuringSerializationLeavesLatestGenerationReadableAndCanBeRetried() throws Exception {
        Path directory = temp.resolve("publication failure");
        SaveFileObject first = open(directory);
        SaveFileObject second = open(directory);
        first.save(List.of(new Payload(7)));
        Path status = directory.resolve("status");
        Path savedStatus = directory.resolve("previous-status");
        CountDownLatch serializing = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        var worker = Executors.newSingleThreadExecutor();
        try {
            var pending = worker.submit(() -> second.save(List.of(new BlockingPayload(8, serializing, finish))));
            try {
                assertTrue(serializing.await(5, TimeUnit.SECONDS));
                Files.move(status, savedStatus);
                Files.createDirectory(status);
                Files.createFile(status.resolve("blocker"));
            } finally {
                finish.countDown();
            }
            var failure = assertThrows(ExecutionException.class, () -> pending.get(5, TimeUnit.SECONDS));
            assertInstanceOf(IllegalStateException.class, failure.getCause());
        } finally {
            worker.shutdownNow();
        }
        Files.delete(status.resolve("blocker"));
        Files.delete(status);
        Files.move(savedStatus, status);

        assertFalse(Files.exists(directory.resolve("1")));
        assertEquals(0, first.getNowIndex());
        assertEquals(7, loadValue(second));
        second.save(List.of(new Payload(8)));
        assertEquals(1, first.getNowIndex());
        assertEquals(8, loadValue(first));
        try (var files = Files.list(directory)) {
            assertTrue(files.noneMatch(file -> file.getFileName().toString().endsWith(".tmp")));
        }
    }

    @Test
    void oldStatusWithoutAnIndexStillStartsWithAnEmptySlot() throws Exception {
        Path directory = Files.createDirectory(temp.resolve("old slot"));
        Files.writeString(directory.resolve("status"), """
                {"version":"old","lastSaveTime":1,"lastLoadTime":2}
                """);

        SaveFileObject slot = open(directory);
        assertFalse(slot.exist());
        slot.save(List.of(new Payload(7)));
        assertEquals(0, slot.getNowIndex());
        assertEquals(7, readGeneration(directory, 0));
    }

    @Test
    void oldStatusWithoutAnIndexCannotReplaceAnExistingGeneration() throws Exception {
        Path directory = temp.resolve("legacy status with existing generation");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        Path status = directory.resolve("status");
        String completeStatus = Files.readString(status);
        var mapper = DataCenter.getObjectMapper();
        var legacy = (ObjectNode) mapper.readTree(completeStatus);
        legacy.remove("nowIndex");
        String missingIndex = mapper.writeValueAsString(legacy);
        Files.writeString(status, missingIndex);
        Path generation = directory.resolve("0");
        String generationBefore = Files.readString(generation);

        assertThrows(IllegalStateException.class, () -> slot.save(List.of(new Payload(8))));
        assertEquals(missingIndex, Files.readString(status));
        assertEquals(generationBefore, Files.readString(generation));
        assertTrue(Files.notExists(directory.resolve("0.alternate")));

        Files.writeString(status, completeStatus);
        slot.save(List.of(new Payload(8)));
        assertEquals(1, slot.getNowIndex());
        assertEquals(8, loadValue(slot));
        assertEquals(7, readGeneration(directory, 0));
    }

    @Test
    void explicitEmptyStatusCanRetryAnInterruptedFirstPublication() throws Exception {
        Path directory = temp.resolve("interrupted first publication");
        SaveFileObject slot = open(directory);
        var mapper = DataCenter.getObjectMapper();
        var initial = mapper.readTree(directory.resolve("status").toFile());
        assertEquals(-1, initial.get("nowIndex").intValue());
        Path stagedDirectory = temp.resolve("staged generation fixture");
        open(stagedDirectory).save(List.of(new Payload(7)));
        Files.copy(stagedDirectory.resolve("0"), directory.resolve("0"));

        SaveFileObject reopened = open(directory);
        assertFalse(reopened.exist());
        reopened.save(List.of(new Payload(8)));

        assertEquals(0, slot.getNowIndex());
        assertEquals(8, loadValue(slot));
    }

    @Test
    void emptyIndexWithAlternateMaskPreservesThePublishedGeneration() throws Exception {
        Path directory = temp.resolve("empty index with a published alternate");
        SaveFileObject slot = open(directory);
        int latest = 7 + SaveFileObject.SAVE_FILE_OBJECT_NUM;
        for (int value = 7; value <= latest; value++) {
            slot.save(List.of(new Payload(value)));
        }
        assertEquals(latest, loadValue(slot));
        Path status = directory.resolve("status");
        Path alternate = directory.resolve("0.alternate");
        String originalStatus = Files.readString(status);
        String originalGeneration = Files.readString(alternate);
        var mapper = DataCenter.getObjectMapper();
        var invalid = (ObjectNode) mapper.readTree(originalStatus);
        assertEquals(1, invalid.path("alternateGenerationMask").intValue());
        invalid.put("nowIndex", -1);
        String invalidStatus = mapper.writeValueAsString(invalid);
        Files.writeString(status, invalidStatus);

        assertAll(
                () -> assertThrows(IllegalStateException.class, slot::exist),
                () -> assertThrows(IllegalStateException.class, slot::load),
                () -> assertThrows(IllegalStateException.class, () -> open(directory)),
                () -> assertThrows(IllegalStateException.class, () -> slot.save(List.of(new Payload(latest + 1)))),
                () -> assertEquals(invalidStatus, Files.readString(status)),
                () -> assertEquals(originalGeneration, Files.readString(alternate)),
                () -> assertTrue(Files.notExists(directory.resolve("0")))
        );

        Files.writeString(status, originalStatus);
        SaveFileObject reopened = open(directory);
        assertEquals(latest, loadValue(reopened));
        reopened.save(List.of(new Payload(latest + 1)));
        assertEquals(1, reopened.getNowIndex());
        assertEquals(latest + 1, loadValue(reopened));
    }

    @Test
    void missingNumberedGenerationIsUnavailableAndCanBeRestored() throws Exception {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject original = saves.getCurrentSaveFileObject();
        SaveFileObject slot = saves.getSaveFileObject(1);
        slot.save(List.of(new Payload(7)));
        Path generation = temp.resolve("save-test/1/0");
        Path backup = Files.move(generation, temp.resolve("restorable generation"));
        RuntimeManager runtime = manager.getRuntimeManager();
        Payload payload = new Payload(1);
        payload.registerTo(runtime);

        assertFalse(slot.exist());
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> runtime.load(1));
        assertInstanceOf(NoSuchFileException.class, failure.getCause());
        assertSame(original, saves.getCurrentSaveFileObject());
        assertEquals(1, payload.value);

        Files.move(backup, generation);
        assertTrue(slot.exist());
        runtime.load(1);
        assertEquals(7, payload.value);
        assertEquals(slot.getPath(), saves.getCurrentSaveFileObject().getPath());
    }

    @Test
    void missingAlternateGenerationIsUnavailableEvenWithANumberedFile() throws Exception {
        Path directory = temp.resolve("missing alternate file");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(0)));
        Path oldNumbered = Files.copy(directory.resolve("0"), temp.resolve("old numbered generation"));
        for (int value = 1; value <= SaveFileObject.SAVE_FILE_OBJECT_NUM; value++) {
            slot.save(List.of(new Payload(value)));
        }
        Path alternate = directory.resolve("0.alternate");
        Files.copy(oldNumbered, directory.resolve("0"));
        Path backup = Files.move(alternate, temp.resolve("restorable alternate"));

        assertFalse(slot.exist());
        IllegalStateException failure = assertThrows(IllegalStateException.class, slot::load);
        assertInstanceOf(NoSuchFileException.class, failure.getCause());

        Files.move(backup, alternate);
        assertTrue(slot.exist());
        assertEquals(SaveFileObject.SAVE_FILE_OBJECT_NUM, loadValue(slot));
    }

    @Test
    void openingAndSavingPreserveLastLoadTime() throws Exception {
        Path directory = temp.resolve("load time on open and save");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        setLastLoadTime(slot, directory, 123);

        SaveFileObject reopened = open(directory);
        long afterOpen = reopened.getSaveFileObjectStatus().getLastLoadTime();
        setLastLoadTime(reopened, directory, 123);
        reopened.save(List.of(new Payload(8)));

        assertAll(
                () -> assertEquals(123, afterOpen),
                () -> assertEquals(123, reopened.getSaveFileObjectStatus().getLastLoadTime()));
    }

    @Test
    void lastLoadTimeChangesWhenThePublishedGenerationHasBeenRead() throws Exception {
        Path directory = temp.resolve("load time after repairing generation");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        setLastLoadTime(slot, directory, 123);
        long lastSaveTime = slot.getSaveFileObjectStatus().getLastSaveTime();
        Path generation = directory.resolve("0");
        String saved = Files.readString(generation);
        Files.writeString(generation, "{}");

        assertThrows(IllegalStateException.class, slot::load);
        assertEquals(123, slot.getSaveFileObjectStatus().getLastLoadTime());

        Files.writeString(generation, saved);
        assertEquals(7, loadValue(slot));
        assertTrue(slot.getSaveFileObjectStatus().getLastLoadTime() > 123);
        assertEquals(lastSaveTime, slot.getSaveFileObjectStatus().getLastSaveTime());
    }

    private static void setLastLoadTime(SaveFileObject slot, Path directory, long lastLoadTime) throws IOException {
        SaveFileObjectStatus status = slot.getSaveFileObjectStatus();
        status.setLastLoadTime(lastLoadTime);
        DataCenter.getObjectMapper().writeValue(directory.resolve("status").toFile(), status);
    }

    @Test
    void preservesDanglingStatusLinkAndOpensItAfterTheTargetIsRestored() throws Exception {
        Path directory = Files.createDirectory(temp.resolve("linked save status"));
        Path status = directory.resolve("status");
        Path target = temp.resolve("restorable save status");
        try {
            Files.createSymbolicLink(status, target);
        } catch (FileSystemException | UnsupportedOperationException unavailable) {
            assumeTrue(false, () -> "Cannot create symbolic links: " + unavailable.getMessage());
        }

        var failure = assertThrows(IllegalStateException.class, () -> open(directory));
        assertInstanceOf(NoSuchFileException.class, failure.getCause());
        assertEquals(target, Files.readSymbolicLink(status));
        assertTrue(Files.notExists(target));

        Files.createFile(target);
        assertThrows(IllegalStateException.class, () -> open(directory));
        assertEquals(target, Files.readSymbolicLink(status));
        assertEquals(0, Files.size(target));

        String restored = "{\"version\":\"legacy\",\"nowIndex\":-1}";
        Files.writeString(target, restored);
        assertEquals(-1, open(directory).getNowIndex());
        assertEquals(target, Files.readSymbolicLink(status));
        assertEquals(restored, Files.readString(target));
    }

    @Test
    void missingOrEmptyStatusRetainsNumberedGeneration() throws Exception {
        assertMissingOrEmptyStatusRetainsGeneration(false);
    }

    @Test
    void missingOrEmptyStatusRetainsAlternateGeneration() throws Exception {
        assertMissingOrEmptyStatusRetainsGeneration(true);
    }

    @Test
    void newSlotCanInitializeWithAnUnpublishedTemporaryFile() throws Exception {
        Path directory = Files.createDirectory(temp.resolve("interrupted initialization"));
        Path temporary = directory.resolve(".cyan-potion-interrupted.tmp");
        Files.writeString(temporary, "unfinished write");

        SaveFileObject slot = open(directory);
        assertFalse(slot.exist());
        slot.save(List.of(new Payload(7)));

        assertEquals(7, loadValue(slot));
        assertEquals("unfinished write", Files.readString(temporary));
    }

    @Test
    void firstSaveCanRecoverAnEmptySlotWithZeroByteStatus() throws Exception {
        Path directory = Files.createDirectories(temp.resolve("save-test/0"));
        Path status = Files.createFile(directory.resolve("status"));
        GameManager manager = manager();
        manager.getSaveManager().setCurrentSaveFilePath(temp.toString());
        RuntimeManager runtime = manager.getRuntimeManager();
        Payload live = new Payload(8);
        live.registerTo(runtime);

        assertThrows(IllegalStateException.class, () -> runtime.load(0));
        assertEquals(0, Files.size(status));
        assertTrue(Files.notExists(directory.resolve(".save-slot.lock")));

        runtime.save(0);
        assertEquals(8, readGeneration(directory, 0));
        live.value = 0;
        runtime.load(0);
        assertEquals(8, live.value);
    }

    private void assertMissingOrEmptyStatusRetainsGeneration(boolean alternate) throws Exception {
        Path directory = temp.resolve("remaining generation");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        Path status = directory.resolve("status");
        Path generation = directory.resolve("0");
        if (alternate) {
            var mapper = DataCenter.getObjectMapper();
            var alternateStatus = (ObjectNode) mapper.readTree(Files.readString(status));
            alternateStatus.put("alternateGenerationMask", 1);
            generation = Files.move(generation, directory.resolve("0.alternate"));
            Files.writeString(status, mapper.writeValueAsString(alternateStatus));
        }
        String publishedStatus = Files.readString(status);
        assertEquals(7, loadValue(slot));
        Files.delete(status);

        assertThrows(IllegalStateException.class, () -> open(directory));
        assertTrue(Files.notExists(status));
        assertEquals(7, readGeneration(generation));

        Files.createFile(status);
        assertThrows(IllegalStateException.class, () -> open(directory));
        assertEquals(0, Files.size(status));
        assertEquals(7, readGeneration(generation));

        Files.writeString(status, publishedStatus);
        SaveFileObject reopened = open(directory);
        assertEquals(7, loadValue(reopened));
        reopened.save(List.of(new Payload(8)));
        assertEquals(1, reopened.getNowIndex());
        assertEquals(8, loadValue(reopened));
        assertEquals(7, readGeneration(generation));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void failedPublicationPreservesAllTenGenerations() throws Exception {
        Path directory = temp.resolve("full slot");
        SaveFileObject slot = open(directory);
        for (int value = 0; value < SaveFileObject.SAVE_FILE_OBJECT_NUM; value++) {
            slot.save(List.of(new Payload(value)));
        }
        Path status = directory.resolve("status");
        String previousStatus = Files.readString(status);
        try (var ignored = Files.newByteChannel(status, StandardOpenOption.READ, ExtendedOpenOption.NOSHARE_DELETE)) {
            assertThrows(IllegalStateException.class, () -> slot.save(List.of(new Payload(10))));
            assertEquals(previousStatus, Files.readString(status));
            assertEquals(9, loadValue(slot));
            for (int value = 0; value < SaveFileObject.SAVE_FILE_OBJECT_NUM; value++) {
                assertEquals(value, readGeneration(directory, value));
            }
        }

        for (int value = 10; value < 35; value++) {
            slot.save(List.of(new Payload(value)));
            assertEquals(value % SaveFileObject.SAVE_FILE_OBJECT_NUM, slot.getNowIndex());
            assertEquals(value, loadValue(slot));
        }
        SaveFileObject reopened = open(directory);
        assertEquals(34, loadValue(reopened));
        int mask = reopened.getSaveFileObjectStatus().getAlternateGenerationMask();
        for (int value = 25; value < 35; value++) {
            int index = value % SaveFileObject.SAVE_FILE_OBJECT_NUM;
            String name = (mask & (1 << index)) == 0 ? Integer.toString(index) : index + ".alternate";
            assertEquals(value, readGeneration(directory.resolve(name)));
        }
        try (var files = Files.list(directory)) {
            assertEquals(SaveFileObject.SAVE_FILE_OBJECT_NUM + 2, files.count());
        }
    }

    @Test
    void nestedSerializationPublishesDistinctGenerations() throws Exception {
        Path directory = temp.resolve("nested slot");
        SaveFileObject outer = open(directory);
        SaveFileObject inner = open(directory.toUri().toString());

        outer.save(List.of(new ReentrantPayload(8, inner)));

        assertEquals(1, outer.getNowIndex());
        assertEquals(7, readGeneration(directory, 0));
        assertEquals(8, loadValue(inner));
    }

    @Test
    void deserializationCallbackCanPublishWhileReadingAnOpenedGeneration() {
        Path directory = temp.resolve("save during read");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new SavingReadPayload(7)));

        SavingReadPayload.ON_READ.set(() -> slot.save(List.of(new Payload(8))));
        try {
            assertEquals(7, loadValue(slot));
        } finally {
            SavingReadPayload.ON_READ.remove();
        }

        assertEquals(1, slot.getNowIndex());
        assertEquals(8, loadValue(slot));
    }

    @Test
    void rejectsInvalidGenerationEnvelopeBeforeInvokingRuntimeDecoders() throws Exception {
        Path directory = temp.resolve("malformed generation");
        Path independentDirectory = temp.resolve("independent publication");
        SaveFileObject slot = open(directory);
        SaveFileObject independent = open(independentDirectory);
        slot.save(List.of(new SavingReadPayload(7), new Payload(8)));
        independent.save(List.of(new Payload(42)));
        Path status = independentDirectory.resolve("status");
        String published = Files.readString(status);
        Path generation = directory.resolve("0");
        String original = Files.readString(generation);
        var mapper = DataCenter.getObjectMapper();
        JsonNode invalidMetadata = mapper.readTree(original);
        ((ObjectNode) invalidMetadata.path("runtimeVariableStructList").get(1)).put("className", false);

        SavingReadPayload.ON_READ.set(() -> independent.save(List.of(new Payload(17))));
        try {
            assertAll(
                    () -> {
                        Files.writeString(generation, original + " {}");
                        assertThrows(IllegalStateException.class, slot::load);
                    },
                    () -> {
                        mapper.writeValue(generation.toFile(), invalidMetadata);
                        assertThrows(IllegalStateException.class, slot::load);
                    },
                    () -> assertEquals(published, Files.readString(status)),
                    () -> assertTrue(Files.notExists(independentDirectory.resolve("1"))),
                    () -> assertEquals(42, loadValue(independent))
            );
            Files.writeString(generation, original);
            assertEquals(7, loadValue(slot));
        } finally {
            SavingReadPayload.ON_READ.remove();
        }
        assertEquals(17, readGeneration(independentDirectory, 1));
    }

    @Test
    void largeGenerationPreservesLegacyEncodingAndValidatesTheEnvelopeBeforeCallbacks() throws Exception {
        Path directory = temp.resolve("large legacy generation");
        SaveFileObject slot = open(directory);
        String text = "\u6c34\uD83D\uDD25\n\\\"".repeat(24_000);
        List<RuntimeVariableStruct> documents = new ArrayList<>();
        documents.add(new SavingReadPayload(7));
        for (int index = 0; index < 8; index++) {
            var payload = new TextPayload();
            payload.text = text + index;
            documents.add(payload);
        }
        slot.save(documents);
        Path generation = directory.resolve("0");
        assertTrue(Files.size(generation) >= 2L * 1024 * 1024);
        var entries = DataCenter.getObjectMapper().readTree(Files.readString(generation))
                .path(SaveFileContent.STRING_RUNTIME_VARIABLE_STRUCT_LIST);
        var callbackEntry = (ObjectNode) entries.get(0);
        callbackEntry.put(SaveFileContent.STRING_RUNTIME_VARIABLE_STRUCT, " ".repeat(64 * 1024)
                + callbackEntry.path(SaveFileContent.STRING_RUNTIME_VARIABLE_STRUCT).textValue());
        String legacy = "{\"extension\":{\"flags\":[true,null]},\"runtimeVariableStructList\":"
                + entries + ",\"saveTime\":\"42\"}";
        var nested = open(temp.resolve("nested large generation"));
        nested.save(documents.subList(1, documents.size()));
        var decodes = new AtomicInteger();
        SavingReadPayload.ON_READ.set(() -> {
            assertEquals(text + 7, ((TextPayload) nested.load().get(7)).text);
            decodes.incrementAndGet();
        });
        try {
            Files.writeString(generation, legacy + " {}", StandardCharsets.UTF_16);
            assertThrows(IllegalStateException.class, slot::load);
            assertEquals(0, decodes.get());

            Files.writeString(generation, legacy, StandardCharsets.UTF_16);
            var loaded = slot.load();
            assertEquals(1, decodes.get());
            assertEquals(documents.size(), loaded.size());
            assertEquals(7, ((SavingReadPayload) loaded.get(0)).value);
            for (int index = 0; index < 8; index++) {
                assertEquals(text + index, ((TextPayload) loaded.get(index + 1)).text);
            }
        } finally {
            SavingReadPayload.ON_READ.remove();
        }
    }

    @Test
    void deserializationCallbackCanWaitForAConcurrentSaveThroughARotation() throws Exception {
        Path directory = temp.resolve("concurrent publication during decode");
        SaveFileObject slot = open(directory);
        int original = 7;
        int latest = original + SaveFileObject.SAVE_FILE_OBJECT_NUM;
        slot.save(List.of(new SavingReadPayload(original)));

        var worker = Executors.newSingleThreadExecutor();
        SavingReadPayload.ON_READ.set(() -> {
            var published = worker.submit(() -> {
                for (int value = original + 1; value <= latest; value++) {
                    slot.save(List.of(new Payload(value)));
                }
            });
            try {
                published.get(5, TimeUnit.SECONDS);
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for a concurrent save", failure);
            } catch (ExecutionException | TimeoutException failure) {
                throw new IllegalStateException("The concurrent save could not finish during deserialization", failure);
            }
        });
        try {
            assertEquals(original, loadValue(slot));
        } finally {
            SavingReadPayload.ON_READ.remove();
            worker.shutdownNow();
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
        }

        var status = slot.getSaveFileObjectStatus();
        assertEquals(0, status.getNowIndex());
        assertEquals(1, status.getAlternateGenerationMask());
        assertTrue(status.getLastLoadTime() > 0);
        assertTrue(Files.isRegularFile(directory.resolve("0.alternate")));
        assertEquals(latest, loadValue(slot));
    }

    @Test
    void rejectsTrailingContentInStatusGenerationAndEmbeddedRuntime() throws Exception {
        Path directory = temp.resolve("trailing JSON");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        Path status = directory.resolve("status");
        Path generation = directory.resolve("0");
        String statusJson = Files.readString(status);
        String generationJson = Files.readString(generation);

        Files.writeString(status, statusJson + " {} ");
        assertThrows(IllegalStateException.class, slot::load);
        Files.writeString(status, statusJson);
        Files.writeString(generation, generationJson + " {} ");
        assertThrows(IllegalStateException.class, slot::load);
        var mapper = DataCenter.getObjectMapper();
        var json = mapper.readTree(generationJson);
        var entry = (ObjectNode) json.path("runtimeVariableStructList").get(0);
        entry.put("runtimeVariableStruct", "{\"value\":7} {}");
        Files.writeString(generation, mapper.writeValueAsString(json));
        assertThrows(IllegalStateException.class, slot::load);

        ((ObjectNode) json).remove("saveTime");
        entry.put("runtimeVariableStruct", "{\"value\":7} \n");
        Files.writeString(generation, mapper.writeValueAsString(json) + " \n");
        assertEquals(7, loadValue(slot));
    }

    @Test
    void duplicateStatusIndexIsRejectedWithoutRewritingStatus() throws Exception {
        Path directory = temp.resolve("duplicate status field");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        slot.save(List.of(new Payload(8)));
        Path status = directory.resolve("status");
        String valid = Files.readString(status);
        String duplicate = appendField(valid, "\"nowIndex\":0");
        Files.writeString(status, duplicate);

        assertThrows(IllegalStateException.class, slot::load);
        assertThrows(IllegalStateException.class, () -> open(directory));
        assertEquals(duplicate, Files.readString(status));

        Files.writeString(status, valid);
        assertEquals(8, loadValue(open(directory)));
    }

    @Test
    void duplicateRuntimeVariableListIsRejectedWithoutReplacingTheSave() throws Exception {
        Path directory = temp.resolve("duplicate runtime list");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        Path generation = directory.resolve("0");
        String valid = Files.readString(generation);
        String duplicate = appendField(valid, "\"runtimeVariableStructList\":[]");
        Files.writeString(generation, duplicate);

        assertThrows(IllegalStateException.class, slot::load);
        assertEquals(duplicate, Files.readString(generation));

        Files.writeString(generation, valid);
        assertEquals(7, loadValue(slot));
    }

    @Test
    void duplicateEmbeddedRuntimeFieldIsRejected() throws Exception {
        Path directory = temp.resolve("duplicate embedded field");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        Path generation = directory.resolve("0");
        String valid = Files.readString(generation);
        var mapper = DataCenter.getObjectMapper();
        var saved = mapper.readTree(valid);
        var entry = (ObjectNode) saved.path("runtimeVariableStructList").get(0);
        entry.put("runtimeVariableStruct", "{\"value\":7,\"value\":8}");
        Files.writeString(generation, mapper.writeValueAsString(saved));

        assertThrows(IllegalStateException.class, slot::load);

        Files.writeString(generation, valid);
        assertEquals(7, loadValue(slot));
    }

    @Test
    void serializerWritingDuplicateFieldsCannotPublishGeneration() throws Exception {
        Path directory = temp.resolve("duplicate generated field");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        Path status = directory.resolve("status");
        String published = Files.readString(status);

        assertThrows(IllegalStateException.class, () -> slot.save(List.of(new DuplicatePayload())));
        assertEquals(published, Files.readString(status));
        assertEquals(7, loadValue(slot));
        assertTrue(Files.notExists(directory.resolve("1")));
    }

    @Test
    void largeGenerationPreservesWriterOutputAndRejectsInvalidLaterDocuments() throws Exception {
        Path directory = temp.resolve("large generation");
        SaveFileObject slot = open(directory);
        TextPayload first = new TextPayload();
        first.text = "01234567".repeat(4096);
        TextPayload second = new TextPayload();
        second.text = "\u6c34\uD83D\uDD25\n\\\"".repeat(4096);
        var custom = new WriterAwarePayload();
        custom.value = 41;
        TextPayload larger = new TextPayload();
        larger.text = "b".repeat(300_000);
        var documents = List.<RuntimeVariableStruct>of(first, second, custom, larger, new Payload(42));

        slot.save(documents);
        var writer = SaveFileContent.runtimeDocumentWriter();
        var saved = DataCenter.getObjectMapper().readTree(Files.readString(directory.resolve("0")))
                .path(SaveFileContent.STRING_RUNTIME_VARIABLE_STRUCT_LIST);
        assertEquals(documents.size(), saved.size());
        for (int index = 0; index < documents.size(); index++) {
            assertEquals(writer.writeValueAsString(documents.get(index)),
                    saved.get(index).path(SaveFileContent.STRING_RUNTIME_VARIABLE_STRUCT).textValue());
        }
        var loaded = slot.load();
        assertEquals(second.text, ((TextPayload) loaded.get(1)).text);
        assertEquals(41, ((WriterAwarePayload) loaded.get(2)).value);
        assertEquals(larger.text, ((TextPayload) loaded.get(3)).text);
        assertEquals(42, ((Payload) loaded.get(4)).value);

        Path status = directory.resolve("status");
        String published = Files.readString(status);
        assertThrows(IllegalStateException.class, () -> slot.save(List.of(first, second, new RawPayload("null"))));
        assertEquals(published, Files.readString(status));
        assertTrue(Files.notExists(directory.resolve("1")));
    }

    @Test
    void serializerWritingNullCannotPublishGeneration() throws Exception {
        assertInvalidSerializedRuntimeCannotPublish("null");
    }

    @Test
    void serializerWritingMoreThanOneRootCannotPublishGeneration() throws Exception {
        assertInvalidSerializedRuntimeCannotPublish("8 9");
    }

    @Test
    void serializerWritingIncompleteJsonCannotPublishGeneration() throws Exception {
        assertInvalidSerializedRuntimeCannotPublish("{\"value\":");
    }

    @Test
    void oversizedRuntimeDocumentKeepsThePreviousGenerationReadable() throws Exception {
        GameManager game = manager();
        game.getSaveManager().setCurrentSaveFilePath(temp.toString());
        game.getSaveManager().init();
        RuntimeManager runtime = game.getRuntimeManager();
        TextPayload live = new TextPayload();
        live.text = "previous generation";
        live.registerTo(runtime);
        runtime.save();
        Path slot = temp.resolve("save-test/0");
        Path status = slot.resolve("status");
        String published = Files.readString(status);

        int maximum = DataCenter.getObjectMapper().getFactory().streamReadConstraints().getMaxStringLength();
        live.text = "x".repeat(maximum + 100_000);
        assertAll(
                () -> assertThrows(IllegalStateException.class, runtime::save),
                () -> assertEquals(published, Files.readString(status)),
                () -> assertTrue(Files.notExists(slot.resolve("1")))
        );

        live.text = "unsaved";
        runtime.load();
        assertEquals("previous generation", live.text);
        live.text = "retry";
        runtime.save();
        assertTrue(Files.isRegularFile(slot.resolve("1")));
        live.text = "unsaved";
        runtime.load();
        assertEquals("retry", live.text);
    }

    @Test
    void duplicateStandaloneBackupCannotChangeTheNextGeneration() throws Exception {
        GameManager game = manager();
        game.getSaveManager().setCurrentSaveFilePath(temp.toString());
        game.getSaveManager().init();
        RuntimeManager runtime = game.getRuntimeManager();
        Payload live = new Payload(7);
        live.registerTo(runtime);
        runtime.save();
        Path slot = temp.resolve("save-test/0");
        Path backup = Files.writeString(temp.resolve("runtime-backup.json"), "{\"value\":8,\"value\":9}");
        String ambiguous = Files.readString(backup);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> live.loadFrom(ambiguous)),
                () -> assertEquals(7, live.value),
                () -> assertNull(RuntimeVariableStruct.loadFromString(ambiguous, Payload.class)),
                () -> assertEquals(7, readGeneration(slot, 0)),
                () -> assertTrue(Files.notExists(slot.resolve("1")))
        );

        Files.writeString(backup, "{\"value\":8}");
        live.loadFrom(Files.readString(backup));
        runtime.save();
        assertEquals(8, readGeneration(slot, 1));
        live.value = 0;
        runtime.load();
        assertEquals(8, live.value);
    }

    @Test
    void malformedStandaloneExportsCannotReplaceAReadableBackup() throws Exception {
        Path backup = Files.writeString(temp.resolve("runtime-backup.json"), new RawPayload(7).saveToString());
        List<String> exports = List.of(
                new RawPayload("null").saveToString(),
                RuntimeVariableStruct.saveToString(new RawPayload("8 9")),
                new RawPayload("{\"value\":").saveToString()
        );
        for (String document : exports) {
            if (!document.isEmpty()) {
                Files.writeString(backup, document);
            }
        }

        assertAll(
                () -> assertEquals(List.of("", "", ""), exports),
                () -> assertEquals("7", Files.readString(backup)),
                () -> {
                    RawPayload restored = RuntimeVariableStruct.loadFromString(Files.readString(backup), RawPayload.class);
                    assertNotNull(restored);
                    assertEquals(7, restored.value);
                }
        );

        Files.writeString(backup, new RawPayload(8).saveToString());
        RawPayload live = new RawPayload(0);
        live.loadFrom(Files.readString(backup));
        assertEquals(8, live.value);
    }

    private void assertInvalidSerializedRuntimeCannotPublish(String document) throws Exception {
        Path directory = temp.resolve("custom runtime serializer");
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        Path status = directory.resolve("status");
        String published = Files.readString(status);

        assertAll(
                () -> assertThrows(IllegalStateException.class, () -> slot.save(List.of(new RawPayload(document)))),
                () -> assertEquals(published, Files.readString(status)),
                () -> assertTrue(Files.notExists(directory.resolve("1"))),
                () -> assertEquals(7, loadValue(slot))
        );

        slot.save(List.of(new RawPayload(8)));
        assertEquals(1, slot.getNowIndex());
        assertEquals(8, loadValue(slot));
    }

    private static String appendField(String document, String field) {
        return document.substring(0, document.lastIndexOf('}')) + "," + field + "}";
    }

    @Test
    void rejectsFractionalRotationSelectors() throws Exception {
        assertInvalidRotationSelector("nowIndex", DoubleNode.valueOf(0.9));
        assertInvalidRotationSelector("alternateGenerationMask", DoubleNode.valueOf(0.9));
    }

    @Test
    void rejectsNullRotationSelectors() throws Exception {
        assertInvalidRotationSelector("nowIndex", NullNode.getInstance());
        assertInvalidRotationSelector("alternateGenerationMask", NullNode.getInstance());
    }

    private void assertInvalidRotationSelector(String field, JsonNode value) throws Exception {
        Path directory = temp.resolve(field);
        SaveFileObject slot = open(directory);
        slot.save(List.of(new Payload(7)));
        Path status = directory.resolve("status");
        String valid = Files.readString(status);
        var mapper = DataCenter.getObjectMapper();
        var malformed = (ObjectNode) mapper.readTree(valid);
        malformed.set(field, value);
        String invalid = mapper.writeValueAsString(malformed);
        Files.writeString(status, invalid);

        assertThrows(IllegalStateException.class, slot::load);
        assertThrows(IllegalStateException.class, () -> open(directory));
        assertEquals(invalid, Files.readString(status));

        Files.writeString(status, valid);
        assertEquals(7, loadValue(slot));
    }

    @Test
    void runtimeSaveContinuesAfterAnInvalidRegistration() throws Exception {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject slot = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();
        Payload first = new Payload(7);
        first.registerTo(runtime);
        runtime.save();

        assertAll(
                () -> assertThrows(NullPointerException.class, () -> runtime.registerRuntimeVariableStruct(null)),
                () -> {
                    first.value = 8;
                    new Payload(9).registerTo(runtime);
                    runtime.save();
                }
        );

        assertEquals(1, slot.getNowIndex());
        assertEquals(7, readGeneration(temp.resolve("save-test/0"), 0));
        GameManager reopened = manager();
        reopened.getSaveManager().setCurrentSaveFilePath(temp + "/");
        RuntimeManager restoredRuntime = reopened.getRuntimeManager();
        Payload restoredFirst = new Payload();
        Payload restoredSecond = new Payload();
        restoredFirst.registerTo(restoredRuntime);
        restoredSecond.registerTo(restoredRuntime);
        restoredRuntime.load(0);
        assertEquals(List.of(8, 9), List.of(restoredFirst.value, restoredSecond.value));
    }

    @Test
    void runtimeLoadRestoresAStoredCustomScalar() {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        RuntimeManager runtime = manager.getRuntimeManager();
        RawPayload live = new RawPayload(8);
        live.registerTo(runtime);
        runtime.save();
        assertEquals(8, loadValue(saves.getCurrentSaveFileObject()));

        live.value = 1;
        runtime.load();

        assertEquals(8, live.value);
        assertEquals(List.of(8), live.restoredValues);
    }

    @Test
    void runtimeLoadRollsBackCustomScalarAfterALaterCallbackFails() {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject current = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();
        RawPayload first = new RawPayload(1);
        FailingLoadPayload second = new FailingLoadPayload();
        second.value = 2;
        first.registerTo(runtime);
        second.registerTo(runtime);
        runtime.save();
        FailingLoadPayload rejected = new FailingLoadPayload();
        rejected.value = -1;
        SaveFileObject target = saves.getSaveFileObject(1);
        target.save(List.of(new RawPayload(7), rejected));
        assertEquals(7, loadValue(target));

        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, () -> runtime.load(1));

        assertAll(
                () -> assertEquals("Cannot restore a negative value", failure.getMessage()),
                () -> assertEquals(List.of(7, 1), first.restoredValues),
                () -> assertEquals(1, first.value),
                () -> assertEquals(2, second.value),
                () -> assertSame(current, saves.getCurrentSaveFileObject())
        );
    }

    @Test
    void runtimeLoadRestoresLargeSnapshotsAfterALaterCallbackFails() {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject current = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();
        String previous = "\u6c34\uD83D\uDD25\n\\\"".repeat(16_384);
        List<String> previousTexts = List.of(previous + "0", previous + "1", previous.repeat(3) + "2",
                previous + "3");
        List<TextPayload> live = new ArrayList<>();
        List<RuntimeVariableStruct> incoming = new ArrayList<>();
        for (int index = 0; index < previousTexts.size(); index++) {
            var text = new TextPayload();
            text.text = previousTexts.get(index);
            text.registerTo(runtime);
            live.add(text);
            var replacement = new TextPayload();
            replacement.text = "new " + index;
            incoming.add(replacement);
        }
        var aware = new WriterAwarePayload();
        aware.value = 41;
        aware.registerTo(runtime);
        incoming.add(new WriterAwarePayload());
        var last = new FailingLoadPayload();
        last.value = 2;
        last.registerTo(runtime);
        var rejected = new FailingLoadPayload();
        rejected.value = -1;
        incoming.add(rejected);
        var slot = saves.getSaveFileObject(1);
        slot.save(incoming);

        assertThrows(IllegalArgumentException.class, () -> runtime.load(1));

        for (int index = 0; index < live.size(); index++) {
            assertEquals(previousTexts.get(index), live.get(index).text);
        }
        assertEquals(41, aware.value);
        assertEquals(2, last.value);
        assertSame(current, saves.getCurrentSaveFileObject());

        rejected.value = 7;
        slot.save(incoming);
        runtime.load(1);
        assertEquals("new 3", live.get(3).text);
        assertEquals(7, last.value);
        assertEquals(slot.getPath(), saves.getCurrentSaveFileObject().getPath());
    }

    @Test
    void failedLoadKeepsSelectedSlotAndRuntimeValues() throws Exception {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject current = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();
        Payload first = new Payload(1);
        FailingLoadPayload second = new FailingLoadPayload();
        second.value = 2;
        first.registerTo(runtime);
        second.registerTo(runtime);
        SaveFileObject next = saves.getSaveFileObject(1);
        FailingLoadPayload failure = new FailingLoadPayload();
        failure.value = -1;

        next.save(List.of(new Payload(7), failure));
        assertThrows(IllegalArgumentException.class, () -> runtime.load(1));
        assertEquals(1, first.value);
        assertEquals(2, second.value);
        assertSame(current, saves.getCurrentSaveFileObject());

        next.save(List.of(new Payload(7), new Payload(8)));
        assertThrows(IllegalStateException.class, () -> runtime.load(1));
        assertEquals(1, first.value);
        assertEquals(2, second.value);
        assertSame(current, saves.getCurrentSaveFileObject());

        next.save(List.of(new Payload(7), second, new Payload(9)));
        assertThrows(IllegalStateException.class, () -> runtime.load(1));
        assertEquals(1, first.value);
        assertEquals(2, second.value);
        assertSame(current, saves.getCurrentSaveFileObject());

        next.save(List.of(new Payload(7)));
        runtime.load(1);
        assertEquals(7, first.value);
        assertEquals(2, second.value);
        assertEquals(next.getPath(), saves.getCurrentSaveFileObject().getPath());
    }

    @Test
    void failedRestoreCannotPublishPartialRuntimeOrSwitchSlotsFromACallback() throws Exception {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject current = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();
        Payload first = new Payload(1);
        ReentrantRestorePayload second = new ReentrantRestorePayload(2);
        second.runtime = runtime;
        SaveFileObject independent = open(temp.resolve("independent session"));
        second.directSave = () -> {
            try {
                current.save(List.of(first));
            } finally {
                independent.save(List.of(new Payload(17)));
            }
        };
        first.registerTo(runtime);
        second.registerTo(runtime);
        runtime.save();
        Path directory = temp.resolve("save-test/0");
        String published = Files.readString(directory.resolve("status"));
        saves.getSaveFileObject(1).save(List.of(new Payload(7), new ReentrantRestorePayload(-1)));
        SaveFileObject other = saves.getSaveFileObject(2);
        other.save(List.of(new Payload(42)));

        assertThrows(IllegalArgumentException.class, () -> runtime.load(1));

        assertAll(
                () -> assertEquals(1, first.value),
                () -> assertEquals(2, second.value),
                () -> assertEquals(published, Files.readString(directory.resolve("status"))),
                () -> assertTrue(Files.notExists(directory.resolve("1"))),
                () -> assertEquals(0, current.getNowIndex()),
                () -> assertEquals(1, loadValue(current)),
                () -> assertTrue(current == saves.getCurrentSaveFileObject(), "The selected save slot changed"),
                () -> assertNotNull(second.saveRejected),
                () -> assertNotNull(second.directSaveRejected),
                () -> assertNotNull(second.loadRejected),
                () -> assertNotNull(second.selectionRejected),
                () -> {
                    first.value = 9;
                    runtime.save();
                    assertEquals(9, loadValue(current));
                },
                () -> assertEquals(42, loadValue(other)),
                () -> assertEquals(17, loadValue(independent)));

        assertSame(saves.pickCurrentSaveFileObject(2), saves.getCurrentSaveFileObject());
        runtime.load(2);
        assertEquals(42, first.value);
        assertEquals(other.getPath(), saves.getCurrentSaveFileObject().getPath());
    }

    @Test
    void failedRestoreDiscardsRegistrationsBeforeSavingAgain() {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject current = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();
        RegisteringRestorePayload original = new RegisteringRestorePayload(1);
        original.runtime = runtime;
        original.rejectRestore = true;
        original.registerTo(runtime);
        runtime.save();
        saves.getSaveFileObject(1).save(List.of(new RegisteringRestorePayload(7)));

        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, () -> runtime.load(1));
        assertEquals("The restore callback rejects the new value", failure.getMessage());
        assertEquals(1, original.value);
        assertSame(current, saves.getCurrentSaveFileObject());
        runtime.save();

        GameManager reopened = manager();
        reopened.getSaveManager().setCurrentSaveFilePath(temp + "/");
        RegisteringRestorePayload restored = new RegisteringRestorePayload();
        restored.registerTo(reopened.getRuntimeManager());
        List<Integer> written = current.load().stream().map(Payload.class::cast).map(value -> value.value).toList();
        assertAll(
                () -> assertEquals(List.of(1), written),
                () -> {
                    reopened.getRuntimeManager().load(0);
                    assertEquals(1, restored.value);
                }
        );

        original.rejectRestore = false;
        runtime.load(1);
        runtime.save();
        List<Integer> successful = saves.getCurrentSaveFileObject().load().stream()
                .map(Payload.class::cast).map(value -> value.value).toList();
        assertEquals(List.of(7, 9), successful);
    }

    @Test
    void failedSerializationKeepsTheSelectedSlotForTheNextSave() throws Exception {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject original = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();
        SelectingWritePayload live = new SelectingWritePayload();
        live.value = 1;
        live.saves = saves;
        live.registerTo(runtime);
        runtime.save();
        SaveFileObject other = saves.getSaveFileObject(2);
        other.save(List.of(new Payload(42)));
        Path originalDirectory = temp.resolve("save-test/0");
        Path statusPath = originalDirectory.resolve("status");
        Path otherStatusPath = temp.resolve("save-test/2/status");
        String status = Files.readString(statusPath);
        String otherStatus = Files.readString(otherStatusPath);

        live.rejectSave = true;
        var failure = assertThrows(IllegalStateException.class, runtime::save);
        assertTrue(failure.getCause().getMessage().contains("The serializer rejects this save"));
        assertEquals(status, Files.readString(statusPath));
        assertEquals(otherStatus, Files.readString(otherStatusPath));
        try (var entries = Files.list(originalDirectory)) {
            assertTrue(entries.noneMatch(file -> file.getFileName().toString().endsWith(".tmp")));
        }
        boolean retainedSelection = original == saves.getCurrentSaveFileObject();

        live.rejectSave = false;
        live.value = 8;
        runtime.save();

        assertAll(
                () -> assertTrue(retainedSelection),
                () -> assertNotNull(live.selectionRejected),
                () -> assertEquals(8, loadValue(original)),
                () -> assertEquals(42, loadValue(other))
        );
        assertEquals(42, loadValue(saves.pickCurrentSaveFileObject(2)));
    }

    @Test
    void nestedSaveKeepsAnOuterSaveProtectedFromLoadingOtherRuntimeValues() {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject original = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();
        Payload first = new Payload(1);
        LoadDuringWritePayload second = new LoadDuringWritePayload(2);
        Payload third = new Payload(3);
        first.registerTo(runtime);
        second.registerTo(runtime);
        third.registerTo(runtime);
        SaveFileObject other = saves.getSaveFileObject(1);
        other.save(List.of(new Payload(71), new LoadDuringWritePayload(72), new Payload(73)));
        second.runtime = runtime;
        second.attemptLoad = true;

        runtime.save();

        List<Integer> written = original.load().stream().map(Payload.class::cast).map(value -> value.value).toList();
        assertAll(
                () -> assertEquals(List.of(1, 2, 3), written),
                () -> assertEquals(1, original.getNowIndex()),
                () -> assertEquals(1, readGeneration(temp.resolve("save-test/0"), 0)),
                () -> assertEquals(1, first.value),
                () -> assertEquals(3, third.value),
                () -> assertNotNull(second.loadRejected),
                () -> assertSame(original, saves.getCurrentSaveFileObject()));

        runtime.load(1);
        assertEquals(71, first.value);
        assertEquals(73, third.value);
        assertEquals(other.getPath(), saves.getCurrentSaveFileObject().getPath());
    }

    @Test
    void loadingUnpublishedSlotKeepsThePreviousSlotForTheNextSave() throws Exception {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject original = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();
        Payload payload = new Payload(7);
        payload.registerTo(runtime);
        runtime.save();
        Path legacySlot = Files.createDirectories(temp.resolve("save-test").resolve("1"));
        Files.writeString(legacySlot.resolve("status"), "{\"version\":\"old\"}");

        IllegalStateException rejected = null;
        try {
            runtime.load(1);
        } catch (IllegalStateException failure) {
            rejected = failure;
        }
        payload.value = 8;
        runtime.save();

        assertEquals(8, loadValue(original));
        assertNotNull(rejected);
        assertSame(original, saves.getCurrentSaveFileObject());
        assertTrue(Files.notExists(legacySlot.resolve(".save-slot.lock")));
        assertFalse(saves.getSaveFileObject(1).exist());
    }

    @Test
    void indexedLoadUsesTheGenerationAvailableAfterAcquiringTheSlotLock() throws Exception {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp.toString());
        saves.init();
        SaveFileObject original = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();
        Payload live = new Payload(42);
        live.registerTo(runtime);
        runtime.save();
        saves.getSaveFileObject(1).save(List.of(new Payload(7)));
        saves.getSaveFileObject(2);

        Path target = temp.resolve("save-test/1");
        String emptyStatus = Files.readString(temp.resolve("save-test/2/status"));
        Path coordination = Files.createDirectory(temp.resolve("restore holder")).toRealPath();
        Path release = coordination.resolve("release");
        var worker = Executors.newSingleThreadExecutor();
        Process holder = startLockHolder(target.resolve(".save-slot.lock"), coordination);
        try (var output = holder.getInputStream()) {
            awaitLockHolder(coordination.resolve("ready"), holder, output);
            var readerThread = new AtomicReference<Thread>();
            var pending = worker.submit(() -> {
                readerThread.set(Thread.currentThread());
                runtime.load(1);
            });
            awaitFileLock(readerThread);
            Files.delete(target.resolve("0"));
            Files.writeString(target.resolve("status"), emptyStatus);
            Files.createFile(release);

            var failure = assertThrows(ExecutionException.class, () -> pending.get(10, TimeUnit.SECONDS));
            assertInstanceOf(IllegalStateException.class, failure.getCause());
            assertTrue(holder.waitFor(10, TimeUnit.SECONDS), "Holder did not release the slot");
            assertEquals(0, holder.exitValue(),
                    new String(output.readNBytes(WRITER_DIAGNOSTIC_BYTES), StandardCharsets.UTF_8));
        } finally {
            try {
                Files.writeString(release, "");
                holder.waitFor(5, TimeUnit.SECONDS);
            } finally {
                try {
                    stopWriter(holder);
                } finally {
                    worker.shutdownNow();
                    assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
                }
            }
        }

        assertSame(original, saves.getCurrentSaveFileObject());
        assertEquals(42, live.value);
        live.value = 8;
        runtime.save();
        assertEquals(8, readGeneration(temp.resolve("save-test/0"), 1));
        assertEquals(emptyStatus, Files.readString(target.resolve("status")));
        assertTrue(Files.notExists(target.resolve("0")));
    }

    @Test
    void loadingAnAbsentOrIncompleteSlotLeavesItsFilesUntouched() throws Exception {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject original = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();
        Payload payload = new Payload(7);
        payload.registerTo(runtime);
        runtime.save();

        Path absent = temp.resolve("save-test/1");
        Path empty = Files.createDirectories(temp.resolve("save-test/2"));
        Path orphaned = Files.createDirectories(temp.resolve("save-test/3"));
        Files.copy(temp.resolve("save-test/0/0"), orphaned.resolve("0"));

        assertAll(
                () -> assertThrows(IllegalStateException.class, () -> runtime.load(1)),
                () -> assertTrue(Files.notExists(absent)),
                () -> assertThrows(IllegalStateException.class, () -> runtime.load(2)),
                () -> {
                    try (var entries = Files.list(empty)) {
                        assertEquals(0, entries.count());
                    }
                },
                () -> {
                    var failure = assertThrows(IllegalStateException.class, () -> runtime.load(3));
                    assertTrue(failure.getCause().getMessage().contains("Save status is missing"));
                },
                () -> assertTrue(Files.notExists(orphaned.resolve(".save-slot.lock"))),
                () -> assertEquals(7, readGeneration(orphaned, 0)),
                () -> assertEquals(7, payload.value),
                () -> assertSame(original, saves.getCurrentSaveFileObject())
        );

        payload.value = 8;
        runtime.save(1);
        assertTrue(Files.isRegularFile(absent.resolve("status")));
        payload.value = 9;
        runtime.load(1);
        assertEquals(8, payload.value);
        assertEquals(7, loadValue(original));
    }

    @Test
    void publishedEmptySnapshotCanBeSelectedAndCurrentEmptySlotCanBeRead() {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(temp + "/");
        saves.init();
        SaveFileObject initial = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();

        runtime.load();
        assertSame(initial, saves.getCurrentSaveFileObject());

        SaveFileObject published = saves.getSaveFileObject(1);
        published.save(List.of());
        runtime.load(1);

        assertEquals(published.getPath(), saves.getCurrentSaveFileObject().getPath());
        assertTrue(saves.getCurrentSaveFileObject().exist());
    }

    @Test
    void rejectingANullRootPreservesTheConfiguredSlot() throws Exception {
        GameManager manager = manager();
        SaveManager saves = manager.getSaveManager();
        Path root = temp.resolve("configured root");
        saves.setCurrentSaveFilePath(root.toString());
        saves.init();
        SaveFileObject original = saves.getCurrentSaveFileObject();
        RuntimeManager runtime = manager.getRuntimeManager();
        Payload live = new Payload(7);
        live.registerTo(runtime);
        runtime.save();

        Path otherRoot = temp.resolve("independent root");
        SaveFileObject independent = openSaveRoot(otherRoot.toString());
        independent.save(List.of(new Payload(42)));
        Path otherStatus = otherRoot.resolve("save-test/0/status");
        String untouched = Files.readString(otherStatus);

        assertAll(
                () -> assertThrows(NullPointerException.class, () -> new SaveManager(manager, null)),
                () -> assertThrows(NullPointerException.class, () -> saves.setCurrentSaveFilePath(null)),
                () -> assertEquals(root.toString(), saves.getCurrentSaveFilePath()),
                () -> assertSame(original, saves.getCurrentSaveFileObject()),
                () -> assertEquals("", new SaveManager(manager, "").getCurrentSaveFilePath())
        );

        live.value = 8;
        runtime.save(0);
        assertEquals(8, readGeneration(root.resolve("save-test/0"), 1));
        assertEquals(untouched, Files.readString(otherStatus));
        assertEquals(42, loadValue(independent));
    }

    @Test
    void unsetGameNameCannotAccessTheGameNamedNull() throws Exception {
        Path root = temp.resolve("shared root");
        SaveFileObject named = openSaveRoot(root.toString(), "null");
        named.save(List.of(new Payload(42)));
        Path namedSlot = root.resolve("null/0");
        Path status = namedSlot.resolve("status");
        String published = Files.readString(status);

        GameManager unnamed = manager();
        GameSettings settings = new GameSettings(null);
        settings.setGameVersion("test");
        unnamed.getDataCenter().setGameSettings(settings);
        SaveManager saves = unnamed.getSaveManager();
        saves.setCurrentSaveFilePath(root.toString());
        RuntimeManager runtime = unnamed.getRuntimeManager();
        Payload live = new Payload(8);
        live.registerTo(runtime);

        assertAll(
                () -> assertThrows(IllegalStateException.class, () -> runtime.load(0)),
                () -> assertEquals(8, live.value),
                () -> {
                    live.value = 8;
                    assertThrows(IllegalStateException.class, () -> runtime.save(0));
                },
                () -> assertThrows(IllegalStateException.class, saves::init),
                () -> assertNull(saves.getCurrentSaveFileObject()),
                () -> assertEquals(published, Files.readString(status)),
                () -> assertTrue(Files.notExists(namedSlot.resolve("1")))
        );

        settings.setGameName("configured");
        runtime.save(0);
        assertEquals(8, readGeneration(root.resolve("configured/0"), 0));
        live.value = 0;
        runtime.load(0);
        assertEquals(8, live.value);
        assertEquals(42, loadValue(named));
    }

    @Test
    void saveRootWithoutSeparatorIsSharedAcrossPathAndUriSessions() throws Exception {
        Path saveRoot = Files.createDirectory(temp.resolve("custom save directory"));
        openSaveRoot(saveRoot.toString()).save(List.of(new Payload(7)));

        assertTrue(Files.isRegularFile(saveRoot.resolve("save-test/0/status")));
        assertTrue(Files.notExists(temp.resolve("custom save directorysave-test")));
        String rootUri = saveRoot.toUri().toString();
        assertEquals(7, loadValue(openSaveRoot(rootUri.substring(0, rootUri.length() - 1))));
        assertEquals(7, loadValue(openSaveRoot(saveRoot.toString() + File.separator)));
    }

    @Test
    void fileUriPreservesGameNameCharactersInTheSaveSlot() throws Exception {
        Path root = Files.createDirectory(temp.resolve("game root%20name"));
        assertAll(
                () -> saveAndReopenGame(root, "winter%20town", 7),
                () -> saveAndReopenGame(root, "town[west]", 9),
                () -> saveAndReopenGame(root, "town 20% ready", 11)
        );
        assertTrue(Files.notExists(root.resolve("winter town")));
    }

    private static void saveAndReopenGame(Path root, String gameName, int value) throws Exception {
        openSaveRoot(root.toString() + File.separator, gameName).save(List.of(new Payload(value)));
        Path directory = root.resolve(gameName).resolve("0");
        assertEquals(value, readGeneration(directory, 0));

        String uri = root.toUri().toString();
        SaveFileObject reopened = openSaveRoot(uri, gameName);
        assertEquals(value, loadValue(reopened));
        reopened.save(List.of(new Payload(value + 1)));

        assertEquals(value + 1, readGeneration(directory, 1));
        assertEquals(value + 1, loadValue(openSaveRoot(uri.substring(0, uri.length() - 1), gameName)));
    }

    @Test
    void legacyDecodedGameSlotRemainsUsableUntilTheLiteralSlotExists() throws Exception {
        Path root = Files.createDirectory(temp.resolve("old URI game"));
        SaveFileObject legacy = openSaveRoot(root.toString(), "winter town");
        legacy.save(List.of(new Payload(7)));

        String uri = root.toUri().toString();
        SaveFileObject reopened = openSaveRoot(uri, "winter%20town");
        assertEquals(7, loadValue(reopened));
        reopened.save(List.of(new Payload(8)));
        assertEquals(8, loadValue(legacy));

        Path literal = Files.createDirectories(root.resolve("winter%20town/0"));
        open(literal.toUri().toString()).save(List.of(new Payload(9)));
        assertEquals(9, loadValue(openSaveRoot(uri, "winter%20town")));
        assertEquals(8, loadValue(legacy));
    }

    @Test
    void missingLegacyDecodedGameSlotCreatesOnlyTheLiteralSlot() throws Exception {
        Path root = Files.createDirectory(temp.resolve("new URI game"));
        SaveFileObject literal = openSaveRoot(root.toUri().toString(), "winter%20town");
        literal.save(List.of(new Payload(7)));

        assertEquals(7, readGeneration(root.resolve("winter%20town/0"), 0));
        assertTrue(Files.notExists(root.resolve("winter town")));
        assertEquals(7, loadValue(openSaveRoot(root.toUri().toString(), "winter%20town")));
    }

    @Test
    void emptyLegacyDecodedGameSlotLeavesNewSaveInTheLiteralDirectory() throws Exception {
        Path root = Files.createDirectory(temp.resolve("empty old URI game"));
        SaveFileObject empty = openSaveRoot(root.toString(), "winter town");
        Path oldStatus = root.resolve("winter town/0/status");
        String untouched = Files.readString(oldStatus);

        openSaveRoot(root.toUri().toString(), "winter%20town").save(List.of(new Payload(7)));

        assertEquals(7, readGeneration(root.resolve("winter%20town/0"), 0));
        assertFalse(empty.exist());
        assertEquals(untouched, Files.readString(oldStatus));
    }

    @Test
    void decodedUriSelectionWaitsForTheFirstLegacyPublication() throws Exception {
        Path root = Files.createDirectory(temp.resolve("URI publication"));
        assertLegacySelectionWaitsForPublication(root.toUri().toString(), "winter%20town",
                root.resolve("winter town/0"), root.resolve("winter%20town/0"), false);
    }

    @Test
    void concatenatedSelectionWaitsForTheFirstLegacyPublication() throws Exception {
        Path root = Files.createDirectory(temp.resolve("concatenated publication"));
        assertLegacySelectionWaitsForPublication(root.toString(), "save-test",
                temp.resolve("concatenated publicationsave-test/0"), root.resolve("save-test/0"), false);
    }

    @Test
    void decodedNativeRootSelectionWaitsForTheFirstLegacyPublication() throws Exception {
        Path literalRoot = Files.createDirectory(temp.resolve("native%20publication"));
        assertLegacySelectionWaitsForPublication(literalRoot + File.separator, "save-test",
                temp.resolve("native publication/save-test/0"), literalRoot.resolve("save-test/0"), false);
    }

    @Test
    void literalUriSlotCreatedDuringLegacyPublicationTakesPriority() throws Exception {
        Path root = Files.createDirectory(temp.resolve("URI publication and new slot"));
        assertLegacySelectionWaitsForPublication(root.toUri().toString(), "winter%20town",
                root.resolve("winter town/0"), root.resolve("winter%20town/0"), true);
    }

    private void assertLegacySelectionWaitsForPublication(String root, String gameName, Path legacy,
                                                         Path configured, boolean createConfigured) throws Exception {
        open(legacy);
        Path donor = temp.resolve("published donor");
        open(donor).save(List.of(new Payload(7)));
        Path coordination = Files.createDirectory(temp.resolve("legacy publication holder")).toRealPath();
        Path release = coordination.resolve("release");
        Process holder = startLockHolder(legacy.resolve(".save-slot.lock"), coordination);
        var reader = Executors.newSingleThreadExecutor();
        try (var output = holder.getInputStream()) {
            awaitLockHolder(coordination.resolve("ready"), holder, output);
            var readerThread = new AtomicReference<Thread>();
            var opening = reader.submit(() -> {
                readerThread.set(Thread.currentThread());
                return openSaveRoot(root, gameName);
            });
            assertThrows(TimeoutException.class, () -> opening.get(1, TimeUnit.SECONDS));
            awaitFileLock(readerThread);
            assertTrue(Files.notExists(configured));
            if (createConfigured) {
                open(configured.toUri().toString()).save(List.of(new Payload(9)));
            }
            Files.copy(donor.resolve("0"), legacy.resolve("0"));
            AtomicFile.replace(legacy.resolve("status"), stream -> Files.copy(donor.resolve("status"), stream));
            Files.createFile(release);
            assertEquals(createConfigured ? 9 : 7, loadValue(opening.get(10, TimeUnit.SECONDS)));
            if (!createConfigured) {
                assertTrue(Files.notExists(configured));
            }
            assertTrue(holder.waitFor(10, TimeUnit.SECONDS), "Holder did not release the slot");
            assertEquals(0, holder.exitValue(),
                    new String(output.readNBytes(WRITER_DIAGNOSTIC_BYTES), StandardCharsets.UTF_8));
        } finally {
            try {
                Files.writeString(release, "");
                stopWriter(holder);
            } finally {
                reader.shutdownNow();
                assertTrue(reader.awaitTermination(5, TimeUnit.SECONDS));
            }
        }
        assertEquals(7, loadValue(open(legacy)));
    }

    @Test
    void zeroByteLegacyDecodedGameStatusLeavesNewSaveInTheLiteralDirectory() throws Exception {
        Path root = Files.createDirectory(temp.resolve("legacy URI blank status"));
        Path legacy = Files.createDirectories(root.resolve("winter town/0"));
        Path status = Files.createFile(legacy.resolve("status"));

        openSaveRoot(root.toUri().toString(), "winter%20town").save(List.of(new Payload(7)));
        assertEquals(7, readGeneration(root.resolve("winter%20town/0"), 0));
        assertEquals(0, Files.size(status));
        assertTrue(Files.notExists(legacy.resolve("0")));
    }

    @Test
    void unlockedLegacyEmptyStatusStillRecognizesAnAlternateGeneration() throws Exception {
        Path root = Files.createDirectory(temp.resolve("legacy URI alternate generation"));
        Path legacy = Files.createDirectories(root.resolve("winter town/0"));
        Path status = Files.writeString(legacy.resolve("status"), "{\"nowIndex\":-1}");
        Path alternate = Files.writeString(legacy.resolve("9.alternate"), "orphaned generation");

        assertTrue(SaveFileObject.hasSaveFilesForLegacyUri(legacy));
        SaveFileObject reopened = openSaveRoot(root.toUri().toString(), "winter%20town");

        assertFalse(reopened.exist());
        assertTrue(Files.notExists(root.resolve("winter%20town/0")));
        assertEquals("{\"nowIndex\":-1}", Files.readString(status));
        assertEquals("orphaned generation", Files.readString(alternate));
    }

    @Test
    void legacyDecodedGameSlotCanBeRepairedWithoutCreatingALiteralSlot() throws Exception {
        Path root = Files.createDirectory(temp.resolve("legacy URI repair"));
        openSaveRoot(root.toString(), "winter town").save(List.of(new Payload(7)));
        Path legacy = root.resolve("winter town/0");
        Path literal = root.resolve("winter%20town/0");
        Path generation = legacy.resolve("0");
        Path backup = Files.move(generation, temp.resolve("generation awaiting restore"));
        String status = Files.readString(legacy.resolve("status"));
        String uri = root.toUri().toString();

        SaveFileObject reopened = openSaveRoot(uri, "winter%20town");
        assertTrue(Files.notExists(literal));
        assertFalse(reopened.exist());
        assertThrows(IllegalStateException.class, () -> loadValue(reopened));
        assertEquals(status, Files.readString(legacy.resolve("status")));

        Files.move(backup, generation);
        SaveFileObject repaired = openSaveRoot(uri, "winter%20town");
        assertEquals(7, loadValue(repaired));
        repaired.save(List.of(new Payload(8)));
        assertEquals(8, readGeneration(legacy, 1));
        assertTrue(Files.notExists(literal));
    }

    @Test
    void corruptLegacyDecodedGameStatusIsReportedBeforeCreatingALiteralSlot() throws Exception {
        Path root = Files.createDirectory(temp.resolve("legacy URI damaged status"));
        Path legacy = Files.createDirectories(root.resolve("winter town/0"));
        Path status = Files.writeString(legacy.resolve("status"), "{");

        assertThrows(IllegalStateException.class, () -> openSaveRoot(root.toUri().toString(), "winter%20town"));
        assertEquals("{", Files.readString(status));
        assertTrue(Files.notExists(root.resolve("winter%20town/0")));
    }

    @Test
    void nativeRootKeepsLiteralPercentEscapeAndReopensThroughUri() throws Exception {
        Path literal = Files.createDirectory(temp.resolve("save%20point"));
        Path decoded = Files.createDirectory(temp.resolve("save point"));
        openSaveRoot(literal.toString()).save(List.of(new Payload(7)));

        assertAll(
                () -> assertEquals(7, readGeneration(literal.resolve("save-test/0"), 0)),
                () -> assertTrue(Files.notExists(decoded.resolve("save-test/0"))),
                () -> assertEquals(7, loadValue(openSaveRoot(literal.toUri().toString())))
        );
    }

    @Test
    void rootsWithOrdinaryPercentAndBracketsWorkThroughPathAndUri() throws Exception {
        Path percent = Files.createDirectory(temp.resolve("save 20% ready"));
        Path brackets = Files.createDirectory(temp.resolve("save[ready]"));
        assertAll(() -> saveAndReopenRoot(percent.toString(), percent, 7),
                () -> saveAndReopenRoot(brackets.toString(), brackets, 8));
    }

    @Test
    void relativeRootsPreserveLiteralNamesAndReopenThroughFileUri(
            @TempDir(factory = RelativeSaveTempDirFactory.class) Path fixture) throws Exception {
        Path relative = relativeFixturePath(fixture);
        Path decoded = Files.createDirectory(fixture.resolve("save point"));
        assertAll(
                () -> saveAndReopenRoot(relative.resolve("save%20point").toString(), fixture.resolve("save%20point"), 7),
                () -> saveAndReopenRoot(relative.resolve("save 20% ready").toString(), fixture.resolve("save 20% ready"), 8),
                () -> saveAndReopenRoot(relative.resolve("save[ready]").toString(), fixture.resolve("save[ready]"), 9),
                () -> assertTrue(Files.notExists(decoded.resolve("save-test/0")))
        );
    }

    @Test
    void relativeRootsOpenOldDecodedSavesUntilLiteralSlotsExist(
            @TempDir(factory = RelativeSaveTempDirFactory.class) Path fixture) throws Exception {
        String relative = relativeFixturePath(fixture).resolve("save%20point").toString();
        Path literal = fixture.resolve("save%20point");
        Path decoded = fixture.resolve("save point");
        openSaveRoot(decoded.toString()).save(List.of(new Payload(7)));

        SaveFileObject reopened = openSaveRoot(relative);
        assertEquals(7, loadValue(reopened));
        assertTrue(Files.notExists(literal.resolve("save-test/0")));
        reopened.save(List.of(new Payload(8)));
        Path decodedSlot = decoded.resolve("save-test/0");
        Path decodedStatus = decodedSlot.resolve("status");
        String untouched = Files.readString(decodedStatus);

        openSaveRoot(literal.toUri().toString()).save(List.of(new Payload(9)));
        SaveFileObject preferred = openSaveRoot(relative);
        assertEquals(9, loadValue(preferred));
        preferred.save(List.of(new Payload(10)));
        assertEquals(10, readGeneration(literal.resolve("save-test/0"), 1));
        assertEquals(8, readGeneration(decodedSlot, 1));
        assertEquals(untouched, Files.readString(decodedStatus));
    }

    @Test
    void oldDecodedSlotRemainsUsableUntilLiteralSlotExists() throws Exception {
        Path literal = Files.createDirectory(temp.resolve("save%20point"));
        Path decoded = Files.createDirectory(temp.resolve("save point"));
        SaveFileObject old = openSaveRoot(decoded.toString());
        old.save(List.of(new Payload(7)));

        SaveFileObject reopened = openSaveRoot(literal.toString());
        assertEquals(7, loadValue(reopened));
        assertTrue(Files.notExists(literal.resolve("save-test/0")));
        reopened.save(List.of(new Payload(8)));
        assertEquals(8, readGeneration(decoded.resolve("save-test/0"), 1));

        openSaveRoot(literal.toUri().toString()).save(List.of(new Payload(9)));
        assertEquals(9, loadValue(openSaveRoot(literal.toString())));
        assertEquals(8, loadValue(old));
    }

    private static Path relativeFixturePath(Path fixture) throws IOException {
        Path base = Path.of(System.getProperty("user.dir")).toRealPath();
        return base.relativize(fixture.toRealPath());
    }

    static final class RelativeSaveTempDirFactory implements TempDirFactory {
        @Override
        public Path createTempDirectory(AnnotatedElementContext elementContext, ExtensionContext extensionContext)
                throws IOException {
            Path target = Files.createDirectories(Path.of(System.getProperty("user.dir"), "target"));
            return Files.createTempDirectory(target, "relative-save-test-");
        }
    }

    private static void saveAndReopenRoot(String configuredRoot, Path root, int value) throws Exception {
        openSaveRoot(configuredRoot).save(List.of(new Payload(value)));
        assertEquals(value, readGeneration(root.resolve("save-test/0"), 0));
        assertEquals(value, loadValue(openSaveRoot(root.toUri().toString())));
    }

    @Test
    void oldConcatenatedSlotRemainsUsableUntilConfiguredSlotExists() throws Exception {
        Path saveRoot = Files.createDirectory(temp.resolve("legacy root"));
        SaveFileObject legacy = open(temp.resolve("legacy rootsave-test/0"));
        legacy.save(List.of(new Payload(7)));

        SaveFileObject reopened = openSaveRoot(saveRoot.toString());
        assertEquals(7, loadValue(reopened));
        assertTrue(Files.notExists(saveRoot.resolve("save-test/0")));
        reopened.save(List.of(new Payload(8)));
        assertEquals(8, loadValue(legacy));

        SaveFileObject intended = open(saveRoot.resolve("save-test/0"));
        intended.save(List.of(new Payload(9)));

        assertEquals(9, loadValue(openSaveRoot(saveRoot.toString())));
        assertEquals(8, loadValue(legacy));
    }

    @Test
    void emptyLegacySlotsLeaveTheFirstSaveAtTheConfiguredPath() throws Exception {
        assertAll(
                () -> assertFirstSaveKeepsLegacySlotEmpty(
                        temp.resolve("configured"), temp.resolve("configuredsave-test/0"), 8),
                () -> assertFirstSaveKeepsLegacySlotEmpty(
                        temp.resolve("save%20point"), temp.resolve("save point/save-test/0"), 9)
        );
    }

    private static void assertFirstSaveKeepsLegacySlotEmpty(Path root, Path legacy, int value) throws Exception {
        open(legacy);
        Path status = legacy.resolve("status");
        String untouched = Files.readString(status);
        openSaveRoot(root.toString()).save(List.of(new Payload(value)));

        assertAll(
                () -> assertEquals(value, readGeneration(root.resolve("save-test/0"), 0)),
                () -> assertTrue(Files.notExists(legacy.resolve("0"))),
                () -> assertEquals(untouched, Files.readString(status)),
                () -> assertEquals(value, loadValue(openSaveRoot(root.toUri().toString())))
        );
    }

    @Test
    void corruptLegacyStatusRemainsVisibleBeforeTheConfiguredSlotExists() throws Exception {
        Path root = temp.resolve("invalid old status");
        Path legacy = Files.createDirectories(temp.resolve("invalid old statussave-test/0"));
        Path status = Files.writeString(legacy.resolve("status"), "{");

        assertThrows(IllegalStateException.class, () -> openSaveRoot(root.toString()));
        assertEquals("{", Files.readString(status));
        assertTrue(Files.notExists(root.resolve("save-test/0")));
    }

    @Test
    void anEmptyConfiguredDirectoryCanReopenTheOldConcatenatedSlot() throws Exception {
        Path saveRoot = Files.createDirectory(temp.resolve("placeholder root"));
        SaveFileObject legacy = open(temp.resolve("placeholder rootsave-test/0"));
        legacy.save(List.of(new Payload(7)));
        Path configured = Files.createDirectories(saveRoot.resolve("save-test/0"));

        SaveFileObject reopened = openSaveRoot(saveRoot.toString());
        assertAll(
                () -> assertEquals(7, loadValue(reopened)),
                () -> assertTrue(Files.notExists(configured.resolve("status"))),
                () -> assertTrue(Files.notExists(configured.resolve(".save-slot.lock"))),
                () -> {
                    reopened.save(List.of(new Payload(8)));
                    assertEquals(8, loadValue(legacy));
                }
        );
        try (var entries = Files.list(configured)) {
            assertEquals(0, entries.count());
        }

        Files.createFile(configured.resolve(".save-slot.lock"));
        SaveFileObject intended = openSaveRoot(saveRoot.toString());
        assertFalse(intended.exist());
        intended.save(List.of(new Payload(9)));
        assertEquals(9, loadValue(openSaveRoot(saveRoot.toString())));
        assertEquals(8, loadValue(legacy));
    }

    @Test
    void missingStatusInTheOldLocationDoesNotCreateAnEmptyConfiguredSlot() throws Exception {
        Path configuredRoot = Files.createDirectory(temp.resolve("old root"));
        Path legacyDirectory = temp.resolve("old rootsave-test/0");
        SaveFileObject legacy = open(legacyDirectory);
        legacy.save(List.of(new Payload(7)));
        Path alternate = Files.move(legacyDirectory.resolve("0"), legacyDirectory.resolve("0.alternate"));
        Path status = legacyDirectory.resolve("status");
        var mapper = DataCenter.getObjectMapper();
        var published = (ObjectNode) mapper.readTree(status.toFile());
        published.put("alternateGenerationMask", 1);
        String restorableStatus = mapper.writeValueAsString(published);
        Files.writeString(status, restorableStatus);
        assertEquals(7, loadValue(legacy));
        Files.delete(status);

        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> openSaveRoot(configuredRoot.toString()));
        assertTrue(failure.getCause().getMessage().contains("Save status is missing"));
        assertTrue(Files.notExists(configuredRoot.resolve("save-test/0")));
        assertTrue(Files.notExists(status));
        assertEquals(7, readGeneration(alternate));

        Files.writeString(status, restorableStatus);
        SaveFileObject reopened = openSaveRoot(configuredRoot.toString());
        assertEquals(7, loadValue(reopened));
        reopened.save(List.of(new Payload(8)));
        assertEquals(1, reopened.getNowIndex());
        assertEquals(8, loadValue(legacy));
    }

    @Test
    void loadUsesRegisteredRuntimeTypeFromTheNewGameSession() throws Exception {
        String source = """
                package gameextension
                import com.fasterxml.jackson.annotation.JsonIgnoreProperties
                import com.xenoamess.cyan_potion.base.runtime.RuntimeVariableStruct

                @JsonIgnoreProperties(['metaClass'])
                class PluginRuntime extends RuntimeVariableStruct {
                    int storedValue

                    @Override
                    void loadFrom(Object source) {
                        storedValue = ((PluginRuntime) source).storedValue
                    }
                }
                """;

        ClassLoader parent = getClass().getClassLoader();
        try (var firstLoader = new GroovyClassLoader(parent); var secondLoader = new GroovyClassLoader(parent)) {
            Class<?> firstClass = firstLoader.parseClass(source);
            Class<?> secondClass = secondLoader.parseClass(source);
            var firstType = firstClass.asSubclass(RuntimeVariableStruct.class);
            var secondType = secondClass.asSubclass(RuntimeVariableStruct.class);
            assertEquals(firstType.getName(), secondType.getName());
            assertNotSame(firstType, secondType);

            var first = firstType.getDeclaredConstructor().newInstance();
            ((GroovyObject) first).setProperty("storedValue", 37);
            GameManager writer = manager();
            writer.getSaveManager().setCurrentSaveFilePath(temp + "/");
            first.registerTo(writer.getRuntimeManager());
            writer.getRuntimeManager().save(1);

            var second = secondType.getDeclaredConstructor().newInstance();
            GameManager reader = manager();
            SaveManager saves = reader.getSaveManager();
            saves.setCurrentSaveFilePath(temp + "/");
            saves.init();
            second.registerTo(reader.getRuntimeManager());

            reader.getRuntimeManager().load(1);

            assertEquals(37, ((GroovyObject) second).getProperty("storedValue"));
            assertSame(secondType, saves.getCurrentSaveFileObject().load().get(0).getClass());
            assertEquals(saves.getSaveFileObject(1).getPath(), saves.getCurrentSaveFileObject().getPath());
        }
    }

    private static int readGeneration(Path directory, int index) throws Exception {
        return readGeneration(directory.resolve(Integer.toString(index)));
    }

    private static int readGeneration(Path path) throws Exception {
        try (var input = Files.newInputStream(path)) {
            SaveFileContent content = SaveFileContent.readGeneration(input, null);
            return ((Payload) content.getRuntimeVariableStructList().get(0)).value;
        }
    }

    private static int loadValue(SaveFileObject slot) {
        return ((Payload) slot.load().get(0)).value;
    }

    private static Void saveAfterStart(SaveFileObject slot, int value, CountDownLatch ready, CountDownLatch start)
            throws InterruptedException {
        ready.countDown();
        assertTrue(start.await(5, TimeUnit.SECONDS));
        slot.save(List.of(new Payload(value)));
        return null;
    }

    private static Process startWriter(String slot, Path coordination, Path arguments, int writer) throws IOException {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Path work = Files.createDirectory(writerDirectory(coordination, writer)).toRealPath();
        Path nativeCache = Files.createDirectories(Path.of(System.getProperty("java.io.tmpdir"),
                "cyan-potion-save-writers-" + System.getProperty("user.name"), Version.getVersion(),
                Platform.getArchitecture().name(), "writer-" + writer)).toRealPath();
        ProcessBuilder builder = new ProcessBuilder(java.toString(), "-Djava.awt.headless=true", "-Djava.io.tmpdir=" + work,
                "-D" + Configuration.SHARED_LIBRARY_EXTRACT_PATH.getProperty() + "=" + nativeCache,
                "@" + arguments, SaveWriterProcess.class.getName(), slot, coordination.toString(), Integer.toString(writer))
                .directory(work.toFile())
                .redirectErrorStream(true)
                .redirectOutput(coordination.resolve("writer-" + writer + ".log").toFile());
        for (String variable : List.of("TEMP", "TMP", "TMPDIR")) {
            builder.environment().put(variable, work.toString());
        }
        return builder.start();
    }

    private static Path writerDirectory(Path coordination, int writer) {
        return coordination.resolve("writer-" + writer);
    }

    private static void stopWriter(Process process) throws InterruptedException {
        if (process != null && process.isAlive()) {
            process.destroyForcibly();
            process.waitFor(5, TimeUnit.SECONDS);
        }
    }

    private static String writerDiagnostics(Path coordination) {
        StringBuilder diagnostics = new StringBuilder();
        for (int writer = 0; writer < 2; writer++) {
            Path log = coordination.resolve("writer-" + writer + ".log");
            diagnostics.append(System.lineSeparator()).append(log.getFileName()).append(System.lineSeparator());
            try (var input = Files.newInputStream(log)) {
                input.skipNBytes(Math.max(0, Files.size(log) - WRITER_DIAGNOSTIC_BYTES));
                diagnostics.append(new String(input.readNBytes(WRITER_DIAGNOSTIC_BYTES), StandardCharsets.UTF_8));
            } catch (IOException failure) {
                diagnostics.append(failure);
            }
            try (var crashes = Files.newDirectoryStream(writerDirectory(coordination, writer), "hs_err_pid*.log")) {
                for (Path crash : crashes) {
                    diagnostics.append(System.lineSeparator()).append(crash.getFileName()).append(System.lineSeparator());
                    try (var input = Files.newInputStream(crash)) {
                        diagnostics.append(new String(input.readNBytes(WRITER_DIAGNOSTIC_BYTES), StandardCharsets.UTF_8));
                    }
                }
            } catch (IOException failure) {
                diagnostics.append(System.lineSeparator()).append(failure);
            }
        }
        return diagnostics.toString();
    }

    private static SaveFileObject open(Path directory) {
        return open(directory.toString());
    }

    private static SaveFileObject open(String location) {
        return new SaveFileObject(manager().getSaveManager(), location);
    }

    private static SaveFileObject openSaveRoot(String root) {
        return openSaveRoot(root, "save-test");
    }

    private static SaveFileObject openSaveRoot(String root, String gameName) {
        GameManager manager = manager();
        manager.getDataCenter().getGameSettings().setGameName(gameName);
        SaveManager saves = manager.getSaveManager();
        saves.setCurrentSaveFilePath(root);
        saves.init();
        return saves.getCurrentSaveFileObject();
    }

    private static GameManager manager() {
        GameManager manager = new GameManager();
        GameSettings settings = new GameSettings(null);
        settings.setGameName("save-test");
        settings.setGameVersion("test");
        manager.getDataCenter().setGameSettings(settings);
        return manager;
    }

    public static class Payload extends RuntimeVariableStruct {
        public int value;

        public Payload() {
        }

        Payload(int value) {
            this.value = value;
        }

        @Override
        public void loadFrom(Object source) {
            value = ((Payload) source).value;
        }
    }

    public static final class BrokenPayload extends Payload {
        public int getBroken() {
            throw new IllegalStateException("Serialization failed");
        }
    }

    public static final class TextPayload extends Payload {
        public String text;

        @Override
        public void loadFrom(Object source) {
            super.loadFrom(source);
            text = ((TextPayload) source).text;
        }
    }

    @JsonSerialize(using = DuplicatePayloadSerializer.class)
    public static final class DuplicatePayload extends Payload {
    }

    public static final class DuplicatePayloadSerializer extends JsonSerializer<DuplicatePayload> {
        @Override
        public void serialize(DuplicatePayload value, JsonGenerator generator, SerializerProvider serializers)
                throws IOException {
            generator.writeStartObject();
            generator.writeNumberField("value", value.value);
            generator.writeNumberField("value", 8);
            generator.writeEndObject();
        }
    }

    @JsonSerialize(using = WriterAwarePayloadSerializer.class)
    public static final class WriterAwarePayload extends Payload {
    }

    public static final class WriterAwarePayloadSerializer extends JsonSerializer<WriterAwarePayload> {
        @Override
        public void serialize(WriterAwarePayload value, JsonGenerator generator, SerializerProvider serializers)
                throws IOException {
            if (generator.getOutputTarget().getClass() != SegmentedStringWriter.class
                    || generator.getCodec() != DataCenter.getObjectMapper()
                    || !generator.isEnabled(JsonGenerator.Feature.STRICT_DUPLICATE_DETECTION)) {
                throw new IOException("Unexpected runtime document generator configuration");
            }
            generator.writeStartObject();
            generator.writeNumberField("value", value.value);
            generator.writeEndObject();
        }
    }

    @JsonSerialize(using = RawPayloadSerializer.class)
    public static final class RawPayload extends Payload {
        private final String rawDocument;
        private final List<Integer> restoredValues = new ArrayList<>();

        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        public RawPayload(int value) {
            super(value);
            rawDocument = null;
        }

        private RawPayload(String document) {
            rawDocument = document;
        }

        @Override
        public void loadFrom(Object source) {
            super.loadFrom(source);
            restoredValues.add(value);
        }
    }

    public static final class RawPayloadSerializer extends JsonSerializer<RawPayload> {
        @Override
        public void serialize(RawPayload value, JsonGenerator generator, SerializerProvider serializers)
                throws IOException {
            generator.writeRawValue(value.rawDocument == null ? Integer.toString(value.value) : value.rawDocument);
        }
    }

    public static final class ReentrantPayload extends Payload {
        private SaveFileObject nestedSlot;

        public ReentrantPayload() {
        }

        ReentrantPayload(int value, SaveFileObject nestedSlot) {
            super(value);
            this.nestedSlot = nestedSlot;
        }

        @JsonProperty(access = JsonProperty.Access.READ_ONLY)
        public int getNestedValue() {
            nestedSlot.save(List.of(new Payload(7)));
            return 7;
        }
    }

    public static final class SavingReadPayload extends Payload {
        private static final ThreadLocal<Runnable> ON_READ = new ThreadLocal<>();

        public SavingReadPayload() {
        }

        SavingReadPayload(int value) {
            super(value);
        }

        @JsonProperty("value")
        public void setValue(int value) {
            this.value = value;
            Runnable onRead = ON_READ.get();
            if (onRead != null) {
                onRead.run();
            }
        }
    }

    public static final class SaveWriterProcess {
        public static void main(String[] args) {
            SaveFileObject slot = open(args[0]);
            Path coordination = Path.of(args[1]);
            int writer = Integer.parseInt(args[2]);
            for (int attempt = 0; attempt < SAVES_PER_PROCESS; attempt++) {
                int value = 1 + writer * SAVES_PER_PROCESS + attempt;
                slot.save(List.of(new ProcessPayload(value, coordination, writer, attempt)));
            }
        }
    }

    public static final class SlotLockHolderProcess {
        public static void main(String[] args) throws Exception {
            Path coordination = Path.of(args[1]);
            try (FileChannel channel = FileChannel.open(Path.of(args[0]), StandardOpenOption.WRITE);
                 var access = channel.lock()) {
                Files.createFile(coordination.resolve("ready"));
                Path release = coordination.resolve("release");
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
                while (Files.notExists(release) && System.nanoTime() < deadline) {
                    Thread.sleep(10);
                }
                if (Files.notExists(release)) {
                    throw new IOException("Timed out waiting to release the slot lock");
                }
            }
        }
    }

    public static final class ProcessPayload extends Payload {
        private Path coordination;
        private int writer;
        private int attempt;

        public ProcessPayload() {
        }

        ProcessPayload(int value, Path coordination, int writer, int attempt) {
            super(value);
            this.coordination = coordination;
            this.writer = writer;
            this.attempt = attempt;
        }

        @JsonProperty(access = JsonProperty.Access.READ_ONLY)
        public int getWriteBarrier() throws IOException, InterruptedException {
            Path own = Files.createFile(coordination.resolve(attempt + "-ready-" + writer));
            Path other = coordination.resolve(attempt + "-ready-" + (1 - writer));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (Files.notExists(other)) {
                if (System.nanoTime() >= deadline) {
                    throw new IOException("The other writer did not finish staging " + attempt);
                }
                Thread.sleep(1);
            }
            long release = Math.max(Files.getLastModifiedTime(own).toMillis(), Files.getLastModifiedTime(other).toMillis())
                    + 30;
            while (System.currentTimeMillis() < release) {
                Thread.onSpinWait();
            }
            return 0;
        }
    }

    public static final class FailingLoadPayload extends Payload {
        @Override
        public void loadFrom(Object source) {
            super.loadFrom(source);
            if (value < 0) {
                throw new IllegalArgumentException("Cannot restore a negative value");
            }
        }
    }

    public static final class ReentrantRestorePayload extends Payload {
        private RuntimeManager runtime;
        private Runnable directSave;
        private IllegalStateException saveRejected;
        private IllegalStateException directSaveRejected;
        private IllegalStateException loadRejected;
        private IllegalStateException selectionRejected;

        public ReentrantRestorePayload() {
        }

        ReentrantRestorePayload(int value) {
            super(value);
        }

        @Override
        public void loadFrom(Object source) {
            super.loadFrom(source);
            if (value < 0) {
                try {
                    runtime.save();
                } catch (IllegalStateException failure) {
                    saveRejected = failure;
                }
                try {
                    directSave.run();
                } catch (IllegalStateException failure) {
                    directSaveRejected = failure;
                }
                try {
                    runtime.load(2);
                } catch (IllegalStateException failure) {
                    loadRejected = failure;
                }
                try {
                    runtime.getGameManager().getSaveManager().pickCurrentSaveFileObject(2);
                } catch (IllegalStateException failure) {
                    selectionRejected = failure;
                }
                throw new IllegalArgumentException("The restore callback rejects the negative value");
            }
        }
    }

    public static final class RegisteringRestorePayload extends Payload {
        private RuntimeManager runtime;
        private boolean rejectRestore;

        public RegisteringRestorePayload() {
        }

        RegisteringRestorePayload(int value) {
            super(value);
        }

        @Override
        public void loadFrom(Object source) {
            super.loadFrom(source);
            if (runtime != null) {
                new Payload(9).registerTo(runtime);
                if (rejectRestore && value == 7) {
                    throw new IllegalArgumentException("The restore callback rejects the new value");
                }
            }
        }
    }

    public static final class LoadDuringWritePayload extends Payload {
        private RuntimeManager runtime;
        private boolean attemptLoad;
        private IllegalStateException loadRejected;

        public LoadDuringWritePayload() {
        }

        LoadDuringWritePayload(int value) {
            super(value);
        }

        @JsonProperty(access = JsonProperty.Access.READ_ONLY)
        public int getWriteCallback() {
            if (attemptLoad) {
                attemptLoad = false;
                runtime.save();
                try {
                    runtime.load(1);
                } catch (IllegalStateException failure) {
                    loadRejected = failure;
                }
            }
            return 0;
        }
    }

    public static final class SelectingWritePayload extends Payload {
        private SaveManager saves;
        private boolean rejectSave;
        private IllegalStateException selectionRejected;

        @JsonProperty(access = JsonProperty.Access.READ_ONLY)
        public int getWriteCallback() {
            if (rejectSave) {
                try {
                    saves.pickCurrentSaveFileObject(2);
                } catch (IllegalStateException failure) {
                    selectionRejected = failure;
                }
                throw new IllegalArgumentException("The serializer rejects this save");
            }
            return value;
        }
    }

    public static final class BlockingPayload extends Payload {
        private final CountDownLatch serializing;
        private final CountDownLatch finish;

        public BlockingPayload() {
            this(0, new CountDownLatch(0), new CountDownLatch(0));
        }

        BlockingPayload(int value, CountDownLatch serializing, CountDownLatch finish) {
            super(value);
            this.serializing = serializing;
            this.finish = finish;
        }

        @JsonProperty(access = JsonProperty.Access.READ_ONLY)
        public int getBlockingValue() throws InterruptedException {
            serializing.countDown();
            if (!finish.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Serialization was not released");
            }
            return value;
        }
    }
}
