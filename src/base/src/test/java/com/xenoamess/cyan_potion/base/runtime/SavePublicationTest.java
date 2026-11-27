package com.xenoamess.cyan_potion.base.runtime;

import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SavePublicationTest {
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
        assertFalse(Files.exists(directory.resolve("1")));

        Path blocked = Files.createDirectory(directory.resolve("1"));
        assertThrows(IllegalStateException.class, () -> slot.save(List.of(new Payload(8))));
        assertEquals(0, slot.getNowIndex());
        assertEquals(status, Files.readString(directory.resolve("status")));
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
    void failedStatusReplacementLeavesLatestGenerationReadableAndCanBeRetried() throws Exception {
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

        assertTrue(Files.isRegularFile(directory.resolve("1")));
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

    private static int readGeneration(Path directory, int index) throws Exception {
        SaveFileContent content = DataCenter.getObjectMapper()
                .readValue(directory.resolve(Integer.toString(index)).toFile(), SaveFileContent.class);
        return ((Payload) content.getRuntimeVariableStructList().get(0)).value;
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

    private static SaveFileObject open(Path directory) {
        return open(directory.toString());
    }

    private static SaveFileObject open(String location) {
        GameManager manager = new GameManager();
        GameSettings settings = new GameSettings(null);
        settings.setGameVersion("test");
        manager.getDataCenter().setGameSettings(settings);
        return new SaveFileObject(manager.getSaveManager(), location);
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

    public static final class BlockingPayload extends Payload {
        private final CountDownLatch serializing;
        private final CountDownLatch finish;

        BlockingPayload(int value, CountDownLatch serializing, CountDownLatch finish) {
            super(value);
            this.serializing = serializing;
            this.finish = finish;
        }

        public int getBlockingValue() throws InterruptedException {
            serializing.countDown();
            if (!finish.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Serialization was not released");
            }
            return value;
        }
    }
}
