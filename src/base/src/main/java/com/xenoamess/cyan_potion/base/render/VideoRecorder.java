package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.GamePerformanceProbe;
import org.lwjgl.opengl.GL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;

/** Records a window's presented OpenGL frames to an H.264 MP4 through an FFmpeg child process. */
public final class VideoRecorder implements AutoCloseable {
    public enum State { IDLE, RECORDING, SAVING, SAVED, EMPTY, FAILED }

    public record Status(State state, String path) { }

    public static final String OUTPUT_PROPERTY = "cyanPotion.video.output";
    public static final String FPS_PROPERTY = "cyanPotion.video.fps";
    public static final String ENCODER_PROPERTY = "cyanPotion.video.encoder";
    private static final Logger LOGGER = LoggerFactory.getLogger(VideoRecorder.class);
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    private static final int STOP_TIMEOUT_SECONDS = 35;
    private static final ScheduledThreadPoolExecutor STOP_TIMEOUTS = stopTimeouts();
    private static final int BUFFER_COUNT = 3;
    private static final int UHD_PIXELS = 3840 * 2160;
    private static final int MAX_PIXELS = UHD_PIXELS;
    private static final int MIN_ASYNC_PIXELS = 1920 * 1080;

    private static final class Frame {
        private ByteBuffer pixels;
        private int width;
        private int height;
        private long number;

        void prepare(int width, int height, long number) {
            int bytes = width * height * Integer.BYTES;
            if (pixels == null || pixels.capacity() < bytes) {
                pixels = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
            }
            pixels.clear().limit(bytes);
            this.width = width;
            this.height = height;
            this.number = number;
        }
    }

    private final Path output;
    private final int fps;
    private final String encoder;
    private final ArrayBlockingQueue<Frame> free = new ArrayBlockingQueue<>(BUFFER_COUNT);
    private final ArrayBlockingQueue<Frame> ready = new ArrayBlockingQueue<>(BUFFER_COUNT);
    private volatile boolean stopping;
    private volatile Process process;
    private Thread worker;
    private ScheduledFuture<?> stopTimeout;
    private long origin;
    private long captured = -1;
    private long capturedFrames;
    private long droppedFrames;
    private int peakQueuedFrames;
    private volatile long stopRequestedAt;
    private volatile long publishedAt;
    private volatile boolean failed;
    private VideoFrameReadback readback;
    private long readbackContext;
    private Frame pendingReadback;

    private VideoRecorder(Path output, int fps, String encoder) {
        this.output = output;
        this.fps = fps;
        this.encoder = encoder;
        for (int i = 0; i < BUFFER_COUNT; i++) free.add(new Frame());
    }

    /**
     * Reads the optional window recording settings. Invalid settings are logged and disable capture.
     *
     * @return the configured recorder, or null if recording is disabled
     */
    public static VideoRecorder fromSystemProperties() {
        String output = System.getProperty(OUTPUT_PROPERTY);
        if (output == null) return null;
        try {
            return to(Path.of(output));
        } catch (IllegalArgumentException invalid) {
            LOGGER.warn("Video recording disabled: {}", invalid.getMessage());
            return null;
        }
    }

    /** Configures a fresh recording with the window encoder and FPS settings. */
    public static VideoRecorder to(Path output) {
        return new VideoRecorder(destination(output.toString()), fps(System.getProperty(FPS_PROPERTY, "30")),
            System.getProperty(ENCODER_PROPERTY, "ffmpeg"));
    }

    /** Describes capture or asynchronous publication of the current file. */
    public Status status() {
        State state;
        if (!stopping) state = State.RECORDING;
        else if (worker != null && worker.isAlive()) state = State.SAVING;
        else if (publishedAt != 0) state = State.SAVED;
        else if (failed) state = State.FAILED;
        else state = State.EMPTY;
        return new Status(state, output.toString());
    }

    static Path destination(String value) {
        if (value.isBlank()) throw new IllegalArgumentException("The video output path is empty");
        Path path = Path.of(value).toAbsolutePath().normalize();
        if (path.getFileName() == null || !path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mp4")) {
            throw new IllegalArgumentException("The video output must use the .mp4 extension");
        }
        return path;
    }

    static int fps(String value) {
        int parsed = Integer.parseInt(value);
        if (parsed < 1 || parsed > 60) throw new IllegalArgumentException("Video FPS must be between 1 and 60");
        return parsed;
    }

    /**
     * Samples the rendered back buffer before the swap. Call from the window's game thread.
     * Capture skips a frame if the encoder has no free buffer.
     *
     * @param window the window whose OpenGL context is current
     */
    public void capture(GameWindow window) {
        if (stopping) {
            releaseReadback(false);
            return;
        }
        if (pendingReadback != null) {
            if (window.getWindow() != readbackContext || !window.isFramebufferDrawable()) return;
            long started = GamePerformanceProbe.beginWork();
            try {
                if (!publishReadback()) return;
            } catch (RuntimeException failure) {
                failCapture(failure);
                return;
            } finally {
                GamePerformanceProbe.endWork(GamePerformanceProbe.Work.VIDEO_READBACK, started);
            }
        }
        int width = window.getFramebufferWidth();
        int height = window.getFramebufferHeight();
        if ((long) width * height > MAX_PIXELS) {
            LOGGER.warn("Video recording stopped: framebuffer exceeds {} pixels", MAX_PIXELS);
            failed = true;
            stop();
            return;
        }
        long now = System.nanoTime();
        if (worker == null) origin = now;
        long number = Math.max(0, (now - origin) * fps / SECOND);
        if (number <= captured) return;
        Frame frame = free.poll();
        if (frame == null) {
            droppedFrames++;
            return;
        }
        if (captured >= 0 && number - captured > fps) {
            // A minimized window or a stalled encoder should not create an unbounded backlog.
            number = captured + 1;
            origin = now - number * SECOND / fps;
        }
        long started = GamePerformanceProbe.beginWork();
        try {
            frame.prepare(width, height, number);
            // Keep the last free encoder buffer available immediately when the worker is behind.
            if (worker != null && !free.isEmpty() && width * height >= MIN_ASYNC_PIXELS
                    && GL.getCapabilities().OpenGL32 && (readback == null || readbackContext == window.getWindow())) {
                if (readback == null) {
                    readback = new VideoFrameReadback();
                    readbackContext = window.getWindow();
                }
                readback.queue(window, frame.pixels.remaining());
                pendingReadback = frame;
                return;
            }
            FramebufferCapture.readPackedBackBuffer(window, frame.pixels.asIntBuffer());
        } catch (RuntimeException failure) {
            free.add(frame);
            failCapture(failure);
            return;
        } finally {
            GamePerformanceProbe.endWork(GamePerformanceProbe.Work.VIDEO_READBACK, started);
        }
        publish(frame);
    }

    private boolean publishReadback() {
        Frame frame = pendingReadback;
        if (!readback.copyWhenReady(frame.pixels)) return false;
        pendingReadback = null;
        publish(frame);
        return true;
    }

    private void publish(Frame frame) {
        synchronized (ready) {
            if (stopping) return;
            captured = frame.number;
            ready.add(frame);
            capturedFrames++;
            peakQueuedFrames = Math.max(peakQueuedFrames, ready.size());
            if (worker == null) {
                int width = frame.width;
                int height = frame.height;
                worker = new Thread(() -> encode(width, height), "cyan-potion-video");
                worker.setDaemon(true);
                worker.start();
            }
        }
    }

    private void failCapture(RuntimeException failure) {
        LOGGER.warn("Video capture stopped while reading the framebuffer", failure);
        failed = true;
        releaseReadback(false);
        stop();
    }

    private void releaseReadback(boolean publishReady) {
        if (readback == null || glfwGetCurrentContext() != readbackContext) return;
        try {
            if (publishReady && pendingReadback != null) publishReadback();
        } catch (RuntimeException failure) {
            LOGGER.warn("Could not finish copying the last video frame", failure);
        } finally {
            if (pendingReadback != null) {
                free.add(pendingReadback);
                pendingReadback = null;
            }
            readback.close();
            readback = null;
        }
    }

    /**
     * Ends capture. The encoder drains the pending frames and publishes the MP4 independently.
     * Call from the window's game thread.
     */
    public void stop() {
        if (!stopping) stopRequestedAt = System.nanoTime();
        releaseReadback(!stopping);
        synchronized (ready) {
            if (stopping) return;
            stopping = true;
            if (worker != null) {
                // The encoder can block in a pipe write before reaching Process.waitFor.
                stopTimeout = STOP_TIMEOUTS.schedule(this::stopTimedOut, STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        }
    }

    private static ScheduledThreadPoolExecutor stopTimeouts() {
        var executor = new ScheduledThreadPoolExecutor(1, action -> {
            var thread = new Thread(action, "cyan-potion-video-timeout");
            thread.setDaemon(true);
            return thread;
        });
        executor.setRemoveOnCancelPolicy(true);
        return executor;
    }

    private void stopTimedOut() {
        LOGGER.warn("Video encoder did not finish within {} seconds for {}", STOP_TIMEOUT_SECONDS, output);
        abort();
    }

    /** Returns the game thread's counters and the worker's final publication time when available. */
    public Map<String, Number> statistics() {
        long completed = publishedAt;
        long requested = stopRequestedAt;
        return Map.of("capturedFrames", capturedFrames, "droppedFrames", droppedFrames, "queuedFrames", ready.size(),
                "peakQueuedFrames", peakQueuedFrames, "stopToPublishMs",
                completed != 0 && requested != 0 ? (completed - requested) / 1e6 : -1);
    }

    private void encode(int width, int height) {
        Path partial = null;
        try {
            Files.createDirectories(output.getParent());
            if (Files.exists(output)) throw new IOException("Video output already exists: " + output);
            partial = Files.createTempFile(output.getParent(), ".cyan-video-", ".mp4");
            Path log = output.resolveSibling(output.getFileName() + ".ffmpeg.log");
            var format = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN ? "bgra" : "argb";
            boolean sliceThreads = (long) width * height >= UHD_PIXELS && fps >= 30
                    && Runtime.getRuntime().availableProcessors() >= 16;
            var command = new ArrayList<>(List.of(encoder, "-hide_banner", "-loglevel", "warning", "-nostdin", "-y",
                "-f", "rawvideo", "-pixel_format", format, "-video_size", width + "x" + height,
                "-framerate", Integer.toString(fps), "-i", "pipe:0", "-an", "-c:v", "libx264",
                "-preset", "veryfast", "-crf", "21", "-threads", sliceThreads ? "6" : "3"));
            if (sliceThreads) {
                command.addAll(List.of("-x264-params", "sliced-threads=1:sync-lookahead=0"));
            }
            command.addAll(List.of("-vf", "vflip,pad=ceil(iw/2)*2:ceil(ih/2)*2", "-pix_fmt", "yuv420p",
                    "-movflags", "+faststart", partial.toString()));
            process = new ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(log.toFile()).start();
            writeFrames(width, height);
            if (!process.waitFor(30, TimeUnit.SECONDS)) throw new IOException("Video encoder did not finish");
            if (process.exitValue() != 0) throw new IOException("Video encoder failed, see " + log);
            Files.move(partial, output);
            publishedAt = System.nanoTime();
            LOGGER.info("Game video saved to {}", output);
        } catch (IOException | InterruptedException failure) {
            failed = true;
            LOGGER.warn("Video recording failed for {}", output, failure);
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
        } finally {
            synchronized (ready) {
                stopping = true;
                if (stopTimeout != null) stopTimeout.cancel(false);
                free.clear();
                ready.clear();
            }
            if (process != null && process.isAlive()) process.destroyForcibly();
            if (partial != null) {
                try {
                    Files.deleteIfExists(partial);
                } catch (IOException failure) {
                    LOGGER.warn("Cannot remove temporary game video {}", partial, failure);
                }
            }
        }
    }

    private void writeFrames(int width, int height) throws IOException, InterruptedException {
        byte[] raw = new byte[width * height * Integer.BYTES];
        ByteBuffer scaled = ByteBuffer.wrap(raw).order(ByteOrder.nativeOrder());
        int[] columnOffsets = null;
        long next = 0;
        try (var stream = process.getOutputStream()) {
            while (!stopping || !ready.isEmpty()) {
                Frame frame = ready.poll(50, TimeUnit.MILLISECONDS);
                if (frame == null) continue;
                try {
                    while (next < frame.number) {
                        stream.write(raw);
                        next++;
                    }
                    if (frame.width == width && frame.height == height) {
                        frame.pixels.get(raw);
                    } else {
                        if (columnOffsets == null) columnOffsets = new int[width];
                        fit(frame, scaled, width, height, columnOffsets);
                    }
                    stream.write(raw);
                    next++;
                } finally {
                    free.add(frame);
                }
            }
        }
    }

    private static void fit(Frame frame, ByteBuffer target, int width, int height, int[] columnOffsets) {
        Arrays.fill(target.array(), (byte) 0);
        double ratio = Math.min((double) width / frame.width, (double) height / frame.height);
        int fittedWidth = Math.max(1, (int) (frame.width * ratio));
        int fittedHeight = Math.max(1, (int) (frame.height * ratio));
        int left = (width - fittedWidth) / 2;
        int top = (height - fittedHeight) / 2;
        for (int x = 0; x < fittedWidth; x++) {
            columnOffsets[x] = (int) ((long) x * frame.width / fittedWidth) * Integer.BYTES;
        }
        for (int y = 0; y < fittedHeight; y++) {
            int sourceRow = (int) ((long) y * frame.height / fittedHeight) * frame.width * Integer.BYTES;
            int targetRow = ((top + y) * width + left) * Integer.BYTES;
            for (int x = 0; x < fittedWidth; x++) {
                target.putInt(targetRow + x * Integer.BYTES, frame.pixels.getInt(sourceRow + columnOffsets[x]));
            }
        }
    }

    /** Stops capture and waits for normal completion on window shutdown. */
    @Override
    public void close() {
        stop();
        if (worker == null) return;
        try {
            worker.join(TimeUnit.SECONDS.toMillis(STOP_TIMEOUT_SECONDS));
            if (worker.isAlive()) abort();
        } catch (InterruptedException interrupted) {
            abort();
            Thread.currentThread().interrupt();
        }
    }

    private void abort() {
        Process child = process;
        if (child != null) child.toHandle().destroyForcibly();
        worker.interrupt();
    }
}
