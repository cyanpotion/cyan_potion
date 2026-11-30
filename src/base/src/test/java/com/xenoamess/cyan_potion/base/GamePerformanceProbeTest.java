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
    void recordsMilestonesAndAttributesLongFrames(@TempDir Path directory) throws IOException {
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
        var lines = Files.readAllLines(directory.resolve("probe-0.jsonl"));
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
        String stall = null;
        try (var probe = new GamePerformanceProbe(directory, Thread.currentThread())) {
            probe.begin(GamePerformanceProbe.Phase.DRAW);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (stall == null && System.nanoTime() < deadline) {
                Thread.sleep(50);
                if (Files.exists(log)) {
                    try (var lines = Files.lines(log)) {
                        stall = lines.filter(line -> line.contains("\"type\":\"stall\"") && line.endsWith("}"))
                            .findFirst().orElse(null);
                    }
                }
            }
            probe.end();
        }
        assertNotNull(stall);
        var event = new ObjectMapper().readTree(stall);
        assertEquals("DRAW", event.path("phase").asText());
        assertTrue(event.path("elapsedMs").asDouble() >= 250);
        assertTrue(event.path("stack").toString().contains("GamePerformanceProbeTest"));
        assertTrue(Files.readString(log).contains("\"type\":\"stop\""));
    }
}
