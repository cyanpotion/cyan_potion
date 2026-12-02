package com.xenoamess.cyan_potion.base;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xenoamess.cyan_potion.base.runtime.RuntimeVariableStruct;
import com.xenoamess.cyan_potion.base.runtime.SaveFileObject;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GamePerformanceProbeTest {
    @Test
    void recordsMilestonesAndAttributesLongFrames(@TempDir Path directory) throws IOException, InterruptedException {
        try (var probe = new GamePerformanceProbe(directory, Thread.currentThread())) {
            var previous = GamePerformanceProbe.useOnCurrentThread(probe);
            try {
                GamePerformanceProbe.mark(GamePerformanceProbe.Milestone.WINDOW_READY);
                long first = System.nanoTime();
                probe.frame(first);
                probe.recordWork(GamePerformanceProbe.Work.TEXTURE_UPLOAD, first - TimeUnit.MILLISECONDS.toNanos(12));
                probe.frame(first + TimeUnit.MILLISECONDS.toNanos(65));
            } finally {
                GamePerformanceProbe.useOnCurrentThread(previous);
            }
        }
        var mapper = new ObjectMapper();
        Path log = directory.resolve("probe-0.jsonl");
        assertNotNull(awaitEvent(log, "stop"), "The watcher did not finish writing the log");
        var lines = Files.readAllLines(log);
        var milestone = mapper.readTree(lines.stream().filter(line -> line.contains("\"type\":\"milestone\"")).findFirst().orElseThrow());
        assertEquals("WINDOW_READY", milestone.path("name").asText());
        var frame = mapper.readTree(lines.stream().filter(line -> line.contains("\"type\":\"longFrame\"")).findFirst().orElseThrow());
        assertEquals(2, frame.path("frame").asInt());
        assertEquals(65, frame.path("durationMs").asDouble());
        assertTrue(frame.path("workMs").path("TEXTURE_UPLOAD").asDouble() >= 12);
        var sample = mapper.readTree(lines.stream().filter(line -> line.contains("\"type\":\"sample\"")).findFirst().orElseThrow());
        assertEquals(1, sample.path("work").path("TEXTURE_UPLOAD").path("count").asInt());
    }

    @Test
    void watcherCapturesTheStalledGameThreadAndClosesItsLog(@TempDir Path directory)
        throws IOException, InterruptedException {
        Path log = directory.resolve("probe-0.jsonl");
        String stall;
        try (var probe = new GamePerformanceProbe(directory, Thread.currentThread())) {
            probe.begin(GamePerformanceProbe.Phase.DRAW);
            stall = awaitEvent(log, "stall");
            probe.end();
        }
        assertNotNull(stall, "The watcher did not report the stalled game thread");
        var event = new ObjectMapper().readTree(stall);
        assertEquals("DRAW", event.path("phase").asText());
        assertTrue(event.path("elapsedMs").asDouble() >= 250);
        assertTrue(event.path("stack").toString().contains("GamePerformanceProbeTest"));
        assertNotNull(awaitEvent(log, "stop"), "The watcher did not finish writing the log");
    }

    @Test
    void frameSampleKeepsItsDurationsWhenTheGameThreadWrapsTheBuffer(@TempDir Path directory) throws Exception {
        int window = 2048;
        try (var probe = new GamePerformanceProbe(directory, Thread.currentThread())) {
            Object workTimings = probeField(probe, "timing");
            Thread watcher = (Thread) probeField(probe, "worker");
            long frame = 1;
            probe.frame(frame);
            synchronized (workTimings) {
                for (int i = 0; i < 7; i++) {
                    frame += TimeUnit.MILLISECONDS.toNanos(12);
                    probe.frame(frame);
                }
                for (int i = 0; i < window; i++) {
                    frame += TimeUnit.MILLISECONDS.toNanos(5);
                    probe.frame(frame);
                }
                // Pause the real watcher after it has identified the sample and before it finishes writing.
                var threads = ManagementFactory.getThreadMXBean();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
                while (true) {
                    var info = threads.getThreadInfo(watcher.getId());
                    if (info != null && info.getLockOwnerId() == Thread.currentThread().getId()) break;
                    assertTrue(System.nanoTime() < deadline, "Watcher did not reach the work timings");
                    Thread.sleep(20);
                }
                for (int i = 0; i < window; i++) {
                    frame += TimeUnit.MILLISECONDS.toNanos(26);
                    probe.frame(frame);
                }
            }
        }

        var log = directory.resolve("probe-0.jsonl");
        assertNotNull(awaitEvent(log, "stop"));
        var samples = Files.readAllLines(log).stream().filter(line -> line.contains("\"type\":\"sample\"")).toList();
        assertEquals(2, samples.size());
        var mapper = new ObjectMapper();
        for (int index = 0; index < samples.size(); index++) {
            var sample = mapper.readTree(samples.get(index));
            assertEquals(index == 0 ? window + 7 : window, sample.path("frames").asInt());
            int expected = index == 0 ? 5 : 26;
            for (String field : List.of("frameP50Ms", "frameP95Ms", "frameP99Ms", "frameMaxMs")) {
                assertEquals(expected, sample.path(field).asDouble(), field);
            }
        }
    }

    private static Object probeField(GamePerformanceProbe probe, String name) throws ReflectiveOperationException {
        var field = GamePerformanceProbe.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(probe);
    }

    @Test
    void attributesRealSavePublicationAndGenerationDeletionToTheLongFrame(@TempDir Path directory)
        throws IOException, InterruptedException {
        Path capture = directory.resolve("probe");
        try (var game = new GameManager()) {
            var settings = new GameSettings(null);
            settings.setGameName("save-probe-test");
            settings.setGameVersion("1");
            game.getDataCenter().setGameSettings(settings);
            var slot = new SaveFileObject(game.getSaveManager(), directory.resolve("slot").toString());
            for (int i = 0; i < SaveFileObject.SAVE_FILE_OBJECT_NUM; i++) {
                slot.save(List.of());
            }
            try (var probe = new GamePerformanceProbe(capture, Thread.currentThread())) {
                var previous = GamePerformanceProbe.useOnCurrentThread(probe);
                try {
                    long first = System.nanoTime();
                    probe.frame(first);
                    slot.save(List.of());
                    probe.frame(first + TimeUnit.MILLISECONDS.toNanos(65));
                } finally {
                    GamePerformanceProbe.useOnCurrentThread(previous);
                }
            }
        }
        Path log = capture.resolve("probe-0.jsonl");
        assertNotNull(awaitEvent(log, "stop"));
        var mapper = new ObjectMapper();
        var frame = mapper.readTree(awaitEvent(log, "longFrame"));
        var sample = mapper.readTree(Files.readAllLines(log).stream()
            .filter(line -> line.contains("\"type\":\"sample\"")).reduce((first, last) -> last).orElseThrow());
        for (String work : List.of("SAVE_STAGE_CREATE", "SAVE_STAGE_WRITE", "SAVE_STAGE_FILE_WRITE", "SAVE_SLOT_LOCK",
            "SAVE_STATUS_READ", "SAVE_GENERATION_MOVE", "SAVE_GENERATION_DELETE", "ATOMIC_FILE_PREPARE",
            "ATOMIC_FILE_WRITE", "ATOMIC_FILE_MOVE")) {
            assertTrue(frame.path("workMs").path(work).asDouble() > 0, work);
            assertEquals(1, sample.path("work").path(work).path("count").asInt(), work);
        }
        var work = frame.path("workMs");
        assertTrue(work.path("SAVE_STAGE_FILE_WRITE").asDouble() < work.path("SAVE_STAGE_WRITE").asDouble());
    }

    @Test
    void recordsFailedSaveLockAcquisitionWithoutCountingAPublication(@TempDir Path directory) throws Exception {
        Path capture = directory.resolve("probe");
        Path slotDirectory = directory.resolve("slot");
        Path status = slotDirectory.resolve("status");
        try (var game = new GameManager()) {
            var settings = new GameSettings(null);
            settings.setGameName("save-probe-test");
            settings.setGameVersion("1");
            game.getDataCenter().setGameSettings(settings);
            var slot = new SaveFileObject(game.getSaveManager(), slotDirectory.toString());
            slot.save(List.of());
            byte[] published = Files.readAllBytes(status);

            try (var channel = FileChannel.open(slotDirectory.resolve(".save-slot.lock"), StandardOpenOption.WRITE);
                 var lock = channel.lock();
                 var probe = new GamePerformanceProbe(capture, Thread.currentThread())) {
                var previous = GamePerformanceProbe.useOnCurrentThread(probe);
                try {
                    assertThrows(OverlappingFileLockException.class, () -> slot.save(List.of()));
                } finally {
                    GamePerformanceProbe.useOnCurrentThread(previous);
                }
            }
            assertArrayEquals(published, Files.readAllBytes(status));
            try (var files = Files.list(slotDirectory)) {
                assertFalse(files.anyMatch(file -> file.getFileName().toString().endsWith(".tmp")));
            }
            slot.save(List.of());
            assertTrue(Files.isRegularFile(slotDirectory.resolve("1")));
        }

        Path log = capture.resolve("probe-0.jsonl");
        assertNotNull(awaitEvent(log, "stop"));
        var sample = new ObjectMapper().readTree(Files.readAllLines(log).stream()
                .filter(line -> line.contains("\"type\":\"sample\"")).reduce((first, last) -> last).orElseThrow());
        var work = sample.path("work");
        var failedLock = work.path("SAVE_SLOT_LOCK_FAILURE");
        assertEquals(1, failedLock.path("count").asInt());
        assertTrue(failedLock.path("totalMs").asDouble() > 0);
        assertFalse(work.has("SAVE_SLOT_LOCK"));
        assertFalse(work.has("SAVE_GENERATION_MOVE"));
    }

    @Test
    void rejectedSerializationDropsBufferedGenerationBytes(@TempDir Path directory) throws Exception {
        Path capture = directory.resolve("probe");
        try (var game = new GameManager()) {
            var settings = new GameSettings(null);
            settings.setGameName("save-probe-test");
            settings.setGameVersion("1");
            game.getDataCenter().setGameSettings(settings);
            var slot = new SaveFileObject(game.getSaveManager(), directory.resolve("slot").toString());
            try (var probe = new GamePerformanceProbe(capture, Thread.currentThread())) {
                var previous = GamePerformanceProbe.useOnCurrentThread(probe);
                try {
                    var failure = assertThrows(IllegalStateException.class,
                            () -> slot.save(List.of(new ProbeSaveDocument(), new RejectingSaveDocument())));
                    assertTrue(failure.getCause().getMessage().contains("Rejected save document"));
                } finally {
                    GamePerformanceProbe.useOnCurrentThread(previous);
                }
            }
        }
        Path log = capture.resolve("probe-0.jsonl");
        assertNotNull(awaitEvent(log, "stop"));
        var sample = new ObjectMapper().readTree(Files.readAllLines(log).stream()
                .filter(line -> line.contains("\"type\":\"sample\"")).reduce((first, last) -> last).orElseThrow());
        var work = sample.path("work");
        assertEquals(1, work.path("SAVE_STAGE_WRITE").path("count").asInt());
        assertEquals(0, work.path("SAVE_STAGE_FILE_WRITE").path("count").asInt());
    }

    static final class ProbeSaveDocument extends RuntimeVariableStruct {
        public final String text = "serialized before rejection".repeat(128);

        @Override
        public void loadFrom(Object source) {
        }
    }

    static final class RejectingSaveDocument extends RuntimeVariableStruct {
        @JsonProperty
        public int getValue() {
            throw new IllegalArgumentException("Rejected save document");
        }

        @Override
        public void loadFrom(Object source) {
        }
    }

    private static String awaitEvent(Path log, String type) throws IOException, InterruptedException {
        String marker = "\"type\":\"" + type + "\"";
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            if (Files.exists(log)) {
                try (var lines = Files.lines(log)) {
                    var event = lines.filter(line -> line.contains(marker) && line.endsWith("}")).findFirst();
                    if (event.isPresent()) return event.get();
                }
            }
            Thread.sleep(50);
        } while (System.nanoTime() < deadline);
        return null;
    }
}
