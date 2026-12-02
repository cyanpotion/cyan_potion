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
import java.lang.management.MemoryType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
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
    private static final long LONG_FRAME = TimeUnit.MILLISECONDS.toNanos(50);
    private static final ThreadLocal<GamePerformanceProbe> CURRENT = new ThreadLocal<>();

    enum Phase { IDLE, STARTUP, UPDATE, DRAW }
    public enum Milestone { WINDOW_READY, FIRST_UPDATE, FIRST_PRESENT, FIRST_INPUT, GAMEPAD_READY }
    public enum Work {
        INPUT, SCENE_DRAW, CANVAS_RENDER, TEXTURE_UPLOAD, SCREENSHOT_READBACK, VIDEO_READBACK,
        PRESENT, SAVE_WRITE, CHUNK_DEMAND, CHUNK_PREFETCH, CHUNK_CANCEL, SCREENSHOT_PIXELS, SCREENSHOT_IMAGE_COPY,
        SAVE_STAGE_CREATE, SAVE_STAGE_WRITE, SAVE_SLOT_LOCK, SAVE_STATUS_READ, SAVE_GENERATION_MOVE, SAVE_GENERATION_DELETE,
        ATOMIC_FILE_PREPARE, ATOMIC_FILE_WRITE, ATOMIC_FILE_MOVE, SAVE_STAGE_FILE_WRITE, SAVE_SLOT_LOCK_FAILURE
    }
    private static final Milestone[] MILESTONES = Milestone.values();
    private static final Work[] WORK = Work.values();

    private final Thread gameThread;
    private final Path directory;
    private final Thread worker;
    // The frame count and its circular buffer are copied as one snapshot.
    private final long[] frameTimes = new long[FRAME_WINDOW];
    private final AtomicLong worstUpdate = new AtomicLong();
    private final AtomicLong worstDraw = new AtomicLong();
    private final long startedAt = System.nanoTime();
    private final AtomicLongArray milestones = new AtomicLongArray(MILESTONES.length);
    private final long[] frameWork = new long[WORK.length];
    // Guarded by the timing array monitor. Each row contains count, total and maximum nanoseconds.
    private final long[][] timing = new long[WORK.length][3];
    private final ArrayBlockingQueue<Map<String, Object>> longFrames = new ArrayBlockingQueue<>(64);
    private final AtomicLong omittedLongFrames = new AtomicLong();
    private volatile boolean running = true;
    private long publishedFrames;
    private volatile Phase phase = Phase.IDLE;
    private volatile long phaseStarted;
    private volatile Usage resources = new Usage(0, 0, 0);
    private volatile Map<String, ?> gameCounters = Map.of();
    private volatile Map<String, Number> windowCounters = Map.of();
    private volatile Map<String, Number> recordingCounters = Map.of();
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

    static GamePerformanceProbe useOnCurrentThread(GamePerformanceProbe probe) {
        var previous = CURRENT.get();
        if (probe == null) CURRENT.remove();
        else CURRENT.set(probe);
        return previous;
    }

    /** Returns the opt-in probe for the active engine on the calling thread. */
    public static GamePerformanceProbe current() {
        return CURRENT.get();
    }

    /** Starts a timed operation without consulting the clock when profiling is disabled. */
    public static long beginWork() {
        return current() == null ? 0 : System.nanoTime();
    }

    /** Records an operation started by {@link #beginWork()} on the same thread. */
    public static void endWork(Work work, long started) {
        if (started != 0) {
            var probe = current();
            if (probe != null) probe.recordWork(work, started);
        }
    }

    /** Records work timed on either the game thread or a worker owned by this run. */
    public void recordWork(Work work, long started) {
        int index = work.ordinal();
        long elapsed = System.nanoTime() - started;
        synchronized (timing) {
            long[] sample = timing[index];
            sample[0]++;
            sample[1] += elapsed;
            sample[2] = Math.max(sample[2], elapsed);
        }
        if (Thread.currentThread() == gameThread) frameWork[index] += elapsed;
    }

    public static void mark(Milestone milestone) {
        var probe = current();
        if (probe != null) {
            int index = milestone.ordinal();
            if (probe.milestones.get(index) == 0) {
                probe.milestones.compareAndSet(index, 0, Math.max(1, System.nanoTime() - probe.startedAt));
            }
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
            long elapsed = presentedAt - previousFrame;
            long count;
            synchronized (frameTimes) {
                count = publishedFrames;
                frameTimes[(int) (count % FRAME_WINDOW)] = elapsed;
                publishedFrames = count + 1;
            }
            if (elapsed >= LONG_FRAME) {
                var record = event("longFrame");
                var work = new LinkedHashMap<String, Double>();
                for (var stage : WORK) {
                    long nanos = frameWork[stage.ordinal()];
                    if (nanos > 0) work.put(stage.name(), nanos / 1e6);
                }
                record.put("frame", count + 2);
                record.put("durationMs", elapsed / 1e6);
                record.put("workMs", work);
                record.put("game", gameCounters);
                if (!longFrames.offer(record)) omittedLongFrames.incrementAndGet();
            }
        }
        Arrays.fill(frameWork, 0);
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

    void windowCounters(Map<String, Number> counters) { windowCounters = Map.copyOf(counters); }
    void recordingCounters(Map<String, Number> counters) { recordingCounters = Map.copyOf(counters); }

    /** Publishes scene counters without making the watcher acquire any game locks. */
    public void gameCounters(Map<String, ?> counters) { gameCounters = Map.copyOf(counters); }

    private void run() {
        var mapper = new ObjectMapper();
        try (var log = new RollingLog()) {
            log.write(mapper, event("start"));
            var reportedMilestones = new boolean[MILESTONES.length];
            var durations = new long[FRAME_WINDOW];
            long sampleAt = System.nanoTime() + SAMPLE_INTERVAL;
            long sampledFrames = 0;
            long stalledStart = 0;
            long lastStall = 0;
            while (running) {
                long now = System.nanoTime();
                writePending(log, mapper, reportedMilestones);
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
                    sampledFrames = writeSample(log, mapper, sampledFrames, durations);
                    sampleAt = now + SAMPLE_INTERVAL;
                }
                LockSupport.parkNanos(POLL_INTERVAL);
            }
            writePending(log, mapper, reportedMilestones);
            writeSample(log, mapper, sampledFrames, durations);
            log.write(mapper, event("stop"));
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Performance probe stopped writing to {}", directory, failure);
        }
    }

    private void writePending(RollingLog log, ObjectMapper mapper, boolean[] reported) throws IOException {
        for (var milestone : MILESTONES) {
            int index = milestone.ordinal();
            long elapsed = milestones.get(index);
            if (elapsed == 0 || reported[index]) continue;
            var value = event("milestone");
            value.put("name", milestone.name());
            value.put("elapsedMs", elapsed / 1e6);
            log.write(mapper, value);
            reported[index] = true;
        }
        for (int count = 0; count < 64; count++) {
            var frame = longFrames.poll();
            if (frame == null) break;
            log.write(mapper, frame);
        }
    }

    private long writeSample(RollingLog log, ObjectMapper mapper, long previous, long[] durations) throws IOException {
        long count;
        int size;
        synchronized (frameTimes) {
            count = publishedFrames;
            size = (int) Math.min(count - previous, FRAME_WINDOW);
            int offset = (int) ((count - size) % FRAME_WINDOW);
            int firstPart = Math.min(size, FRAME_WINDOW - offset);
            System.arraycopy(frameTimes, offset, durations, 0, firstPart);
            System.arraycopy(frameTimes, 0, durations, firstPart, size - firstPart);
        }
        var result = event("sample");
        result.put("frames", count - previous);
        result.put("updateMaxMs", worstUpdate.getAndSet(0) / 1e6);
        result.put("drawMaxMs", worstDraw.getAndSet(0) / 1e6);
        result.put("omittedLongFrames", omittedLongFrames.getAndSet(0));
        var work = new LinkedHashMap<String, Object>();
        synchronized (timing) {
            for (var stage : WORK) {
                long[] sample = timing[stage.ordinal()];
                if (sample[0] == 0) continue;
                work.put(stage.name(), Map.of("count", sample[0], "totalMs", sample[1] / 1e6, "maxMs", sample[2] / 1e6));
                Arrays.fill(sample, 0);
            }
        }
        result.put("work", work);
        if (size > 0) {
            int over50ms = 0;
            for (int i = 0; i < size; i++) {
                if (durations[i] >= LONG_FRAME) over50ms++;
            }
            Arrays.sort(durations, 0, size);
            result.put("frameP50Ms", percentile(durations, size, 50));
            result.put("frameP95Ms", percentile(durations, size, 95));
            result.put("frameP99Ms", percentile(durations, size, 99));
            result.put("frameMaxMs", durations[size - 1] / 1e6);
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
        collectors.stream().filter(com.sun.management.GarbageCollectorMXBean.class::isInstance)
                .map(com.sun.management.GarbageCollectorMXBean.class::cast)
                .map(com.sun.management.GarbageCollectorMXBean::getLastGcInfo)
                .filter(java.util.Objects::nonNull)
                .max(Comparator.comparingLong(com.sun.management.GcInfo::getEndTime))
                .ifPresent(gc -> result.put("heapAfterLastGcBytes", ManagementFactory.getMemoryPoolMXBeans().stream()
                        .filter(pool -> pool.getType() == MemoryType.HEAP)
                        .map(pool -> gc.getMemoryUsageAfterGc().get(pool.getName()))
                        .filter(java.util.Objects::nonNull)
                        .mapToLong(java.lang.management.MemoryUsage::getUsed).sum()));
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
        result.put("window", windowCounters);
        result.put("recording", recordingCounters);
        log.write(mapper, result);
        return count;
    }

    private static double percentile(long[] times, int size, int rank) {
        return times[(size * rank - 1) / 100] / 1e6;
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
