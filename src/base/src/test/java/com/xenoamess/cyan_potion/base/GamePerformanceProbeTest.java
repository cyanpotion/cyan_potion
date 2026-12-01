package com.xenoamess.cyan_potion.base;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
