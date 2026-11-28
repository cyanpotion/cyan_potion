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
