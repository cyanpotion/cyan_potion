package com.xenoamess.cyan_potion.base;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xenoamess.cyan_potion.base.memory.ResourceManager.Usage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.locks.LockSupport;

/** Opt-in frame, memory and stall diagnostics. All log I/O runs off the game thread. */
public final class GamePerformanceProbe implements AutoCloseable {
    public static final String DIRECTORY_PROPERTY = "cyanPotion.performanceProbe";
    private static final Logger LOGGER = LoggerFactory.getLogger(GamePerformanceProbe.class);
    private static final int FRAME_WINDOW = 2048;
    private static final int LOG_FILES = 4;
    private static final int LOG_BYTES = 256 * 1024;
    private static final long SAMPLE_INTERVAL = TimeUnit.SECONDS.toNanos(5);
    private static final long POLL_INTERVAL = TimeUnit.MILLISECONDS.toNanos(100);
    private static final long STALL_THRESHOLD = TimeUnit.MILLISECONDS.toNanos(250);
    private static final long STALL_REPEAT = TimeUnit.SECONDS.toNanos(5);

    enum Phase { IDLE, STARTUP, UPDATE, DRAW }

    private final Thread gameThread;
    private final Path directory;
    private final Thread worker;
    private final AtomicLongArray frameTimes = new AtomicLongArray(FRAME_WINDOW);
    private final AtomicLong worstUpdate = new AtomicLong();
    private final AtomicLong worstDraw = new AtomicLong();
    private volatile boolean running = true;
    private volatile long publishedFrames;
    private volatile Phase phase = Phase.IDLE;
    private volatile long phaseStarted;
    private volatile Usage resources = new Usage(0, 0, 0);
    private volatile Map<String, Long> gameCounters = Map.of();
    private long previousFrame;
    private long nextCounters;

    GamePerformanceProbe(Path directory, Thread gameThread) throws IOException {
        this.directory = Files.createDirectories(directory.toAbsolutePath());
        this.gameThread = gameThread;
        worker = new Thread(this::run, "cyan-potion-performance-probe");
        worker.setDaemon(true);
        worker.start();
    }

    static GamePerformanceProbe fromProperty(Thread gameThread) {
        String path = System.getProperty(DIRECTORY_PROPERTY);
        if (path == null || path.isBlank()) return null;
        try {
            return new GamePerformanceProbe(Path.of(path), gameThread);
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Cannot start the performance probe", failure);
            return null;
        }
    }

    void begin(Phase next) {
        phaseStarted = System.nanoTime();
        phase = next;
    }

    void end() {
        Phase completed = phase;
        phase = Phase.IDLE;
        if (completed == Phase.UPDATE || completed == Phase.DRAW) {
            AtomicLong longest = completed == Phase.UPDATE ? worstUpdate : worstDraw;
            longest.accumulateAndGet(System.nanoTime() - phaseStarted, Math::max);
        }
    }

    void frame(long presentedAt) {
        if (previousFrame != 0) {
            long count = publishedFrames;
            frameTimes.set((int) (count % FRAME_WINDOW), presentedAt - previousFrame);
            publishedFrames = count + 1;
        }
        previousFrame = presentedAt;
    }

    /** Called on the game thread, before collecting optional engine and scene counters. */
    boolean countersDue() {
        long now = System.nanoTime();
        if (now < nextCounters) return false;
        nextCounters = now + TimeUnit.SECONDS.toNanos(1);
        return true;
    }

    void resources(Usage usage) { resources = usage; }

    /** Publishes scene counters without making the watcher acquire any game locks. */
    public void gameCounters(Map<String, Long> counters) { gameCounters = Map.copyOf(counters); }

    private void run() {
        var mapper = new ObjectMapper();
        try (var log = new RollingLog()) {
            log.write(mapper, event("start"));
            long sampleAt = System.nanoTime() + SAMPLE_INTERVAL;
            long sampledFrames = 0;
            long stalledStart = 0;
            long lastStall = 0;
            while (running) {
                long now = System.nanoTime();
                Phase observed = phase;
                long started = phaseStarted;
                if (stalledStart != 0 && (started != stalledStart || observed == Phase.IDLE)) {
                    var recovered = event("resume");
                    recovered.put("wallMsSinceStallStart", (now - stalledStart) / 1e6);
                    log.write(mapper, recovered);
                    stalledStart = 0;
                }
                if (observed != Phase.IDLE && now - started >= STALL_THRESHOLD
                    && (stalledStart != started || now - lastStall >= STALL_REPEAT)) {
                    var stack = gameThread.getStackTrace();
                    if (phase == observed && phaseStarted == started) {
                        var stall = event("stall");
                        stall.put("phase", observed.name());
                        stall.put("elapsedMs", (now - started) / 1e6);
                        stall.put("stack", Arrays.stream(stack).limit(24).map(StackTraceElement::toString).toList());
                        log.write(mapper, stall);
                        stalledStart = started;
                        lastStall = now;
                    }
                }
                if (now >= sampleAt) {
                    long count = publishedFrames;
                    log.write(mapper, sample(sampledFrames, count));
                    sampledFrames = count;
                    sampleAt = now + SAMPLE_INTERVAL;
                }
                LockSupport.parkNanos(POLL_INTERVAL);
            }
            log.write(mapper, event("stop"));
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Performance probe stopped writing to {}", directory, failure);
        }
    }

    private Map<String, Object> sample(long previous, long count) {
        var result = event("sample");
        result.put("frames", count - previous);
        result.put("updateMaxMs", worstUpdate.getAndSet(0) / 1e6);
        result.put("drawMaxMs", worstDraw.getAndSet(0) / 1e6);
        long first = Math.max(previous, count - FRAME_WINDOW);
        if (count > first) {
            var times = new long[(int) (count - first)];
            int over50ms = 0;
            for (int i = 0; i < times.length; i++) {
                times[i] = frameTimes.get((int) ((first + i) % FRAME_WINDOW));
                if (times[i] >= TimeUnit.MILLISECONDS.toNanos(50)) over50ms++;
            }
            Arrays.sort(times);
            result.put("frameP50Ms", percentile(times, 50));
            result.put("frameP95Ms", percentile(times, 95));
            result.put("frameP99Ms", percentile(times, 99));
            result.put("frameMaxMs", times[times.length - 1] / 1e6);
            result.put("framesOver50Ms", over50ms);
        }
        var memory = ManagementFactory.getMemoryMXBean();
        var heap = memory.getHeapMemoryUsage();
        result.put("heapUsedBytes", heap.getUsed());
        result.put("heapCommittedBytes", heap.getCommitted());
        result.put("nonHeapUsedBytes", memory.getNonHeapMemoryUsage().getUsed());
        for (BufferPoolMXBean pool : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) {
            if ("direct".equals(pool.getName())) result.put("directBufferBytes", pool.getMemoryUsed());
        }
        var collectors = ManagementFactory.getGarbageCollectorMXBeans();
        result.put("gcCount", collectors.stream().mapToLong(gc -> Math.max(0, gc.getCollectionCount())).sum());
        result.put("gcTimeMs", collectors.stream().mapToLong(gc -> Math.max(0, gc.getCollectionTime())).sum());
        result.put("jvmThreads", ManagementFactory.getThreadMXBean().getThreadCount());
        if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
            result.put("processVirtualCommittedBytes", os.getCommittedVirtualMemorySize());
            result.put("processCpuNanos", os.getProcessCpuTime());
        }
        Usage usage = resources;
        result.put("engineResourceBytes", usage.residentBytes());
        result.put("engineResidentResources", usage.residentResources());
        result.put("engineRegisteredResourceKeys", usage.registeredResourceKeys());
        result.put("game", gameCounters);
        return result;
    }

    private static double percentile(long[] times, int rank) {
        return times[(times.length * rank - 1) / 100] / 1e6;
    }

    private static Map<String, Object> event(String type) {
        var result = new LinkedHashMap<String, Object>();
        result.put("time", Instant.now().toString());
        result.put("pid", ProcessHandle.current().pid());
        result.put("type", type);
        return result;
    }

    @Override
    public void close() {
        running = false;
        LockSupport.unpark(worker);
        try {
            worker.join(1000);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private final class RollingLog implements AutoCloseable {
        private OutputStream output;
        private int index;
        private int bytes;

        private void write(ObjectMapper mapper, Map<String, Object> event) throws IOException {
            byte[] line = mapper.writeValueAsBytes(event);
            if (output == null || bytes + line.length + 1 > LOG_BYTES) {
                if (output != null) {
                    output.close();
                    index = (index + 1) % LOG_FILES;
                }
                output = new BufferedOutputStream(Files.newOutputStream(directory.resolve("probe-" + index + ".jsonl")));
                bytes = 0;
            }
            output.write(line);
            output.write('\n');
            output.flush();
            bytes += line.length + 1;
        }

        @Override
        public void close() throws IOException {
            if (output != null) output.close();
        }
    }
}
