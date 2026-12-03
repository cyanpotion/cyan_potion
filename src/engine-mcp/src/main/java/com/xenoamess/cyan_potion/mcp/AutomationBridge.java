package com.xenoamess.cyan_potion.mcp;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

/** Loopback-only bridge. The host drains requests on its game/render thread. */
public final class AutomationBridge implements AutoCloseable {
    private static final System.Logger LOGGER = System.getLogger(AutomationBridge.class.getName());
    private static final long REQUEST_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(10);
    private static final Duration SCREENSHOT_CAPTURE_TIMEOUT = Duration.ofSeconds(20);
    private static final int JOB_QUEUE_LIMIT = 128;
    public static final ObjectMapper JSON = new ObjectMapper();
    static final String EVENT_STREAM_HEADER = "Cyan-Potion-Event-Stream";
    static final String EVENT_GAP_HEADER = "Cyan-Potion-First-Retained-Event";
    static final String NEXT_REQUEST_HEADER = "Cyan-Potion-Next-Request";
    static final String PNG_ENCODING_HEADER = "Cyan-Potion-PNG-Encoding-Nanos";
    static final String PRESENTATION_FRAME_HEADER = "Cyan-Potion-Presentation-Frame";
    static final String GAME_STEP_HEADER = "Cyan-Potion-Game-Step";
    static final String PNG_TYPE = "image/png";
    private static final int JSON_SCREENSHOT_BUFFER_BYTES = 32 * 1024;
    private static final int HISTORY_LIMIT = 256;
    // PNG signature followed by the length and type of the first IHDR chunk.
    private static final byte[] PNG_HEADER_PREFIX = HexFormat.of().parseHex("89504e470d0a1a0a0000000d49484452");
    private static final int PNG_HEADER_BYTES = PNG_HEADER_PREFIX.length + 13 + Integer.BYTES;
    // Empty IEND chunk, including its CRC.
    private static final byte[] PNG_IEND_CHUNK = HexFormat.of().parseHex("0000000049454e44ae426082");
    static final ObjectReader REQUEST_DOCUMENTS = JSON.reader().with(
            DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private final AutomationTarget target;
    private final long screenshotCaptureTimeoutNanos;
    private final HttpServer server;
    private final java.util.concurrent.ExecutorService workers;
    private final Thread shutdownHook;
    // The bridge monitor guards the queue and updates to its idle fast path.
    private final ArrayDeque<Job> jobs = new ArrayDeque<>(JOB_QUEUE_LIMIT);
    private volatile boolean jobsPending;
    private final Semaphore screenshotSlots = new Semaphore(2);
    private final ArrayDeque<ObjectNode> events = new ArrayDeque<>();
    private final String eventStreamId = UUID.randomUUID().toString();
    private final String token;
    private final SessionDescriptor session;
    // Guarded by the events monitor together with the history it numbers.
    private long sequence;
    // Receipts and the request sequence are game-thread owned.
    private final Map<Long, CommandReceipt> receipts = new LinkedHashMap<>();
    private long lastRequestSequence;
    // Guarded by the bridge monitor together with the draw assigned to queued screenshots.
    private ScreenshotDraw screenshotDraw;
    private boolean closed;

    private enum DrainMode { ALL, BEFORE_DRAW, AFTER_DRAW }

    private record CommandReceipt(String name, JsonNode arguments, JsonNode result, RuntimeException failure) { }

    private record EventSnapshot(ArrayNode history, long nextRequestSequence) { }

    private record Frame(long presentationFrame, long gameStep) { }

    private record Screenshot(byte[] png, Frame frame, long encodingNanos) { }

    private static final class ScreenshotDraw {
        private final Thread owner = Thread.currentThread();
        private final long startedAt;
        private volatile Job preparation;
        private volatile boolean finished;

        private ScreenshotDraw(long startedAt) {
            this.startedAt = startedAt;
        }
    }

    private static final class Job {
        private final JsonNode request;
        private final CompletableFuture<PreparedResponse> result = new CompletableFuture<>();
        private final boolean screenshot;
        private final long queuedAt = System.nanoTime();
        private final long deadline;
        private long startedAt;
        private long executionNanos;
        // Guarded by the bridge monitor shared by dequeue and cancellation.
        private Thread owner;
        private ScreenshotDraw draw;

        private Job(JsonNode request, long screenshotCaptureTimeoutNanos) {
            this.request = request;
            screenshot = "screenshot".equals(request.path("operation").asText());
            deadline = queuedAt + (screenshot ? screenshotCaptureTimeoutNanos : REQUEST_TIMEOUT_NANOS);
        }

        private long remainingNanos(long now) {
            return deadline - now;
        }
    }

    @FunctionalInterface
    private interface PreparedResponse {
        Object body() throws Exception;
    }

    /**
     * Checks the session file path without creating files or directories.
     *
     * @param sessionFile the configured session destination
     * @throws IOException if the existing path or filename conflicts with session publication
     */
    public static void validateSessionFile(Path sessionFile) throws IOException {
        SessionDescriptor.validatePath(sessionFile);
    }

    public AutomationBridge(AutomationTarget target, Path sessionFile, int port) throws IOException {
        this(target, sessionFile, port, SCREENSHOT_CAPTURE_TIMEOUT);
    }

    AutomationBridge(AutomationTarget target, Path sessionFile, int port, Duration screenshotCaptureTimeout)
            throws IOException {
        this.target = target;
        screenshotCaptureTimeoutNanos = screenshotCaptureTimeout.toNanos();
        session = new SessionDescriptor(sessionFile);
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        token = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        workers = new ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(32), runnable -> {
            Thread thread = new Thread(runnable, "engine-automation-http");
            thread.setDaemon(true);
            return thread;
        });
        shutdownHook = new Thread(this::close, "engine-automation-shutdown");
        try {
            server.setExecutor(workers);
            server.createContext("/automation", this::handle);
            server.start();
            session.publish(Map.of("url", "http://127.0.0.1:"
                    + server.getAddress().getPort() + "/automation", "token", token,
                    "pid", ProcessHandle.current().pid(), "startedAt", Instant.now().toString()));
            Runtime.getRuntime().addShutdownHook(shutdownHook);
        } catch (IOException | RuntimeException failure) {
            try {
                close();
            } catch (RuntimeException cleanupFailure) {
                if (cleanupFailure != failure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        boolean screenshot = false;
        try {
            if (!"POST".equals(exchange.getRequestMethod())) { reply(exchange, 405, Map.of("error", "POST required")); return; }
            if (exchange.getRequestHeaders().getFirst("Origin") != null) { reply(exchange, 403, Map.of("error", "Browser origins are not accepted")); return; }
            if (!("Bearer " + token).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                reply(exchange, 401, Map.of("error", "Invalid session token")); return;
            }
            byte[] body = exchange.getRequestBody().readNBytes(1_048_577);
            if (body.length > 1_048_576) { reply(exchange, 413, Map.of("error", "Request too large")); return; }
            JsonNode request = REQUEST_DOCUMENTS.readTree(body);
            if (request == null || !request.isObject() || !request.path("operation").isTextual()) {
                reply(exchange, 400, Map.of("error", "An operation is required")); return;
            }
            Job job = new Job(request, screenshotCaptureTimeoutNanos);
            if (isScreenshot(job)) {
                screenshot = screenshotSlots.tryAcquire();
                if (!screenshot) { reply(exchange, 503, Map.of("error", "Screenshot capacity reached")); return; }
            }
            if (!enqueue(job)) { reply(exchange, 503, Map.of("error", "Automation queue unavailable")); return; }
            PreparedResponse prepared;
            try {
                prepared = job.result.get(job.remainingNanos(System.nanoTime()), TimeUnit.NANOSECONDS);
            } catch (TimeoutException timeout) {
                String message;
                if (screenshot) {
                    message = screenshotTimeout(job);
                } else {
                    message = cancelBeforeStart(job) ? "Request timed out before execution and was removed from the queue"
                            : "The game thread already started the request; check engine state or events before retrying";
                }
                reply(exchange, 504, Map.of("error", message));
                return;
            } catch (InterruptedException interrupted) {
                cancelBeforeStart(job);
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException failure) {
                reply(exchange, 400, Map.of("error", failure.getCause() == null ? failure.toString() : failure.getCause().toString()));
                return;
            }
            Object response;
            try {
                response = prepared.body();
            } catch (Exception failure) {
                reply(exchange, 400, Map.of("error", failure.toString()));
                return;
            }
            if (response instanceof EventSnapshot snapshot) {
                var headers = exchange.getResponseHeaders();
                headers.set(EVENT_STREAM_HEADER, eventStreamId);
                headers.set(NEXT_REQUEST_HEADER, Long.toString(snapshot.nextRequestSequence()));
                var history = snapshot.history();
                if (!history.isEmpty()) {
                    long first = history.get(0).path("sequence").asLong();
                    if (first - eventCursor(request.get("after")) > 1) {
                        headers.set(EVENT_GAP_HEADER, Long.toString(first));
                    }
                }
                response = history;
            }
            setTimingHeaders(exchange, job);
            if (screenshot) {
                var capture = (Screenshot) response;
                exchange.getResponseHeaders().set(PNG_ENCODING_HEADER, Long.toString(capture.encodingNanos()));
                replyScreenshot(exchange, capture);
            } else {
                reply(exchange, 200, response);
            }
        } catch (JsonProcessingException invalid) {
            reply(exchange, 400, Map.of("error", "Invalid JSON"));
        } finally {
            if (screenshot) screenshotSlots.release();
            exchange.close();
        }
    }

    private static void setTimingHeaders(HttpExchange exchange, Job job) {
        long queued = job.startedAt - job.queuedAt;
        long execution = job.executionNanos;
        Job shared = job.draw == null ? null : job.draw.preparation;
        if (shared != null && shared != job) {
            long untilStart = shared.startedAt - job.queuedAt;
            long untilEnd = untilStart + shared.executionNanos;
            if (untilEnd > 0) {
                queued = Math.max(0, untilStart);
                execution = untilEnd - queued;
            }
        }
        var headers = exchange.getResponseHeaders();
        headers.set("Cyan-Potion-Queue-Nanos", Long.toString(queued));
        headers.set("Cyan-Potion-Execution-Nanos", Long.toString(execution));
    }

    private static void reply(HttpExchange exchange, int status, Object value) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(value);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static void replyScreenshot(HttpExchange exchange, Screenshot screenshot) throws IOException {
        var headers = exchange.getResponseHeaders();
        headers.set("Vary", "Accept");
        if (PNG_TYPE.equalsIgnoreCase(exchange.getRequestHeaders().getFirst("Accept"))) {
            headers.set("Content-Type", PNG_TYPE);
            Frame frame = screenshot.frame();
            if (frame != null) {
                headers.set(PRESENTATION_FRAME_HEADER, Long.toString(frame.presentationFrame()));
                headers.set(GAME_STEP_HEADER, Long.toString(frame.gameStep()));
            }
            exchange.sendResponseHeaders(200, screenshot.png().length);
            exchange.getResponseBody().write(screenshot.png());
            return;
        }
        headers.set("Content-Type", "application/json; charset=utf-8");
        Frame frame = screenshot.frame();
        String prefix = "{\"mimeType\":\"" + PNG_TYPE + "\"";
        if (frame != null) {
            prefix += ",\"frame\":{\"presentationFrame\":" + frame.presentationFrame()
                    + ",\"gameStep\":" + frame.gameStep() + "}";
        }
        prefix += ",\"data\":";
        byte[] png = screenshot.png();
        long base64Length = 4L * ((png.length + 2L) / 3L);
        // The prefix is ASCII. The generator adds two Base64 quotes and the final brace.
        long contentLength = prefix.length() + base64Length + 3;
        exchange.sendResponseHeaders(200, contentLength);
        var body = exchange.getResponseBody();
        if (contentLength > JSON_SCREENSHOT_BUFFER_BYTES) {
            body = new BufferedOutputStream(body, JSON_SCREENSHOT_BUFFER_BYTES);
        }
        try (var json = JSON.getFactory().createGenerator(body)) {
            json.writeRaw(prefix);
            json.writeBinary(png);
            json.writeRaw('}');
        } catch (JsonProcessingException failure) {
            // A streamed response has already committed its headers.
            throw new IOException("Could not serialize the screenshot response", failure);
        }
    }

    static boolean hasPngBoundaries(byte[] png) {
        return png != null && png.length >= PNG_HEADER_BYTES + PNG_IEND_CHUNK.length
                && Arrays.mismatch(png, 0, PNG_HEADER_PREFIX.length, PNG_HEADER_PREFIX, 0, PNG_HEADER_PREFIX.length) == -1
                && Arrays.mismatch(png, png.length - PNG_IEND_CHUNK.length, png.length,
                        PNG_IEND_CHUNK, 0, PNG_IEND_CHUNK.length) == -1;
    }

    static boolean hasPngBoundaries(InputStream png, int length) throws IOException {
        if (length < PNG_HEADER_BYTES + PNG_IEND_CHUNK.length
                || !Arrays.equals(png.readNBytes(PNG_HEADER_PREFIX.length), PNG_HEADER_PREFIX)) {
            return false;
        }
        png.skipNBytes(length - PNG_HEADER_PREFIX.length - PNG_IEND_CHUNK.length);
        return Arrays.equals(png.readNBytes(PNG_IEND_CHUNK.length), PNG_IEND_CHUNK);
    }

    private synchronized boolean enqueue(Job job) {
        if (closed || jobs.size() == JOB_QUEUE_LIMIT) return false;
        jobs.addLast(job);
        jobsPending = true;
        if (screenshotDraw != null && isScreenshot(job) && job.remainingNanos(System.nanoTime()) > 0) {
            for (Job queued : jobs) {
                if (!isScreenshot(queued)) return true;
            }
            job.draw = screenshotDraw;
        }
        return true;
    }

    private static boolean isScreenshot(Job job) {
        return job != null && job.screenshot;
    }

    private synchronized Job takeJob(DrainMode mode) {
        long now = System.nanoTime();
        Job job = peekUnexpiredJob(now);
        if (job == null || (mode == DrainMode.BEFORE_DRAW && isScreenshot(job))
                || (mode == DrainMode.AFTER_DRAW && !isScreenshot(job))) {
            if (mode == DrainMode.AFTER_DRAW) finishScreenshotDraw();
            return null;
        }
        if (mode == DrainMode.AFTER_DRAW && screenshotDraw == null) startScreenshotDraw(now);
        removeFirstJob();
        job.draw = mode == DrainMode.AFTER_DRAW ? screenshotDraw : null;
        job.owner = Thread.currentThread();
        job.startedAt = now;
        if (job.draw != null && job.draw.preparation == null) job.draw.preparation = job;
        return job;
    }

    // The bridge monitor protects the queue. The waiting HTTP worker reports the timeout.
    private Job peekUnexpiredJob(long now) {
        if (closed) return null;
        Job job = jobs.peek();
        while (job != null && job.remainingNanos(now) <= 0) {
            removeFirstJob();
            job = jobs.peek();
        }
        return job;
    }

    private void removeFirstJob() {
        jobs.removeFirst();
        if (jobs.isEmpty()) jobsPending = false;
    }

    private synchronized boolean cancelBeforeStart(Job job) {
        if (job.owner != null) {
            return false;
        }
        jobs.remove(job);
        if (jobs.isEmpty()) jobsPending = false;
        job.result.cancel(false);
        return true;
    }

    private String screenshotTimeout(Job job) {
        long timedOutAt = System.nanoTime();
        if (!cancelBeforeStart(job)) {
            logScreenshotTimeout(job, job.owner, job.startedAt, "preparing", () -> !job.result.isDone());
            return "Screenshot timed out while the game thread prepared the frame";
        }
        ScreenshotDraw draw = job.draw;
        if (draw == null) {
            return "Screenshot timed out before the game thread started capture";
        }
        Job shared = draw.preparation;
        if (shared != null && timedOutAt - shared.startedAt >= 0) {
            logScreenshotTimeout(job, shared.owner, shared.startedAt, "preparing shared frame",
                    () -> !shared.result.isDone());
            return "Screenshot timed out while the game thread prepared the shared frame";
        }
        logScreenshotTimeout(job, draw.owner, draw.startedAt, "awaiting frame-end capture", () -> !draw.finished);
        return "Screenshot timed out waiting for frame-end capture after the game thread began drawing";
    }

    private static void logScreenshotTimeout(Job job, Thread owner, long startedAt, String phase,
                                             BooleanSupplier inProgress) {
        long elapsedBeforePhase = Math.max(0, startedAt - job.queuedAt);
        long queuedNanos = job.draw == null ? elapsedBeforePhase : Math.max(0, job.draw.startedAt - job.queuedAt);
        long queuedMillis = TimeUnit.NANOSECONDS.toMillis(queuedNanos);
        String beforePhase = queuedNanos == elapsedBeforePhase ? "" : ", waited "
                + TimeUnit.NANOSECONDS.toMillis(elapsedBeforePhase - queuedNanos) + " ms for frame-end capture";
        long phaseMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - job.queuedAt - elapsedBeforePhase);
        String message = "Screenshot timed out on " + owner.getName()
                + " after queued " + queuedMillis + " ms" + beforePhase + ", " + phase + " " + phaseMillis + " ms";
        StackTraceElement[] stack = inProgress.getAsBoolean() ? owner.getStackTrace() : null;
        if (stack == null || !inProgress.getAsBoolean()) {
            LOGGER.log(System.Logger.Level.WARNING, message + " (phase ended during timeout handling)");
            return;
        }
        var diagnostic = new Throwable("Game thread stack at screenshot timeout");
        diagnostic.setStackTrace(stack);
        LOGGER.log(System.Logger.Level.WARNING, message, diagnostic);
    }

    /** Call once per frame, on the thread which owns game state and the GL context. */
    public void drain() {
        if (jobsPending) drain(DrainMode.ALL, null);
    }

    /** Runs queued requests up to the first screenshot, which must observe the upcoming draw. */
    public boolean drainBeforeDraw() {
        if (!jobsPending) return false;
        drain(DrainMode.BEFORE_DRAW, null);
        return jobsPending && markScreenshotDraw();
    }

    private synchronized boolean markScreenshotDraw() {
        long now = System.nanoTime();
        if (!isScreenshot(peekUnexpiredJob(now))) return false;
        startScreenshotDraw(now);
        return true;
    }

    private void startScreenshotDraw(long now) {
        finishScreenshotDraw();
        screenshotDraw = new ScreenshotDraw(now);
        for (Job job : jobs) {
            if (!isScreenshot(job)) break;
            if (job.remainingNanos(now) > 0) job.draw = screenshotDraw;
        }
    }

    private synchronized void finishScreenshotDraw() {
        if (screenshotDraw != null) {
            screenshotDraw.finished = true;
            screenshotDraw = null;
        }
    }

    /** Shares one capture for consecutive screenshot requests after all layers have drawn, before any later command. */
    public void drainAfterDraw(long presentationFrame, long gameStep) {
        try {
            drain(DrainMode.AFTER_DRAW, new Frame(presentationFrame, gameStep));
        } finally {
            finishScreenshotDraw();
        }
    }

    private void drain(DrainMode mode, Frame frame) {
        PreparedResponse frameScreenshot = null;
        Exception framePreparationFailure = null;
        for (int count = 0; count < 128; count++) {
            Job job = takeJob(mode);
            if (job == null) return;
            if (framePreparationFailure != null) {
                job.result.completeExceptionally(framePreparationFailure);
                continue;
            }
            try {
                PreparedResponse response;
                if (frame == null) {
                    response = dispatch(job.request);
                } else {
                    if (frameScreenshot == null) {
                        frameScreenshot = prepareScreenshot(frame);
                    }
                    response = frameScreenshot;
                }
                job.executionNanos = System.nanoTime() - job.startedAt;
                job.result.complete(response);
            } catch (Exception failure) {
                boolean interrupted = failure instanceof InterruptedException;
                if (interrupted) Thread.currentThread().interrupt();
                if (frame != null) framePreparationFailure = failure;
                job.result.completeExceptionally(failure);
                // Report the failure to the rest of this frame without calling the target again.
                if (interrupted && frame == null) return;
            }
        }
    }

    private PreparedResponse prepareScreenshot(Frame frame) throws Exception {
        AutomationTarget.PreparedScreenshot capture = target.prepareScreenshot();
        if (frame == null) {
            return () -> encodeScreenshot(capture, null);
        }
        // The first HTTP worker to reach this frame encodes it. Other requests await the same bytes.
        var encoded = new FutureTask<>(() -> encodeScreenshot(capture, frame));
        return () -> {
            encoded.run();
            try {
                return encoded.get();
            } catch (ExecutionException failed) {
                Throwable cause = failed.getCause();
                if (cause instanceof Exception exception) throw exception;
                if (cause instanceof Error error) throw error;
                throw failed;
            }
        };
    }

    private static Screenshot encodeScreenshot(AutomationTarget.PreparedScreenshot capture, Frame frame)
            throws Exception {
        long started = System.nanoTime();
        byte[] png = capture.encodePng();
        if (!hasPngBoundaries(png)) {
            throw new IOException("Screenshot encoder did not produce a PNG image");
        }
        return new Screenshot(png, frame, System.nanoTime() - started);
    }

    private PreparedResponse dispatch(JsonNode request) throws Exception {
        String operation = request.path("operation").asText();
        if ("screenshot".equals(operation)) {
            return prepareScreenshot(null);
        }

        Object response = switch (operation) {
            case "status" -> {
                JsonNode state = target.state();
                yield state == null ? null : state.deepCopy();
            }
            case "commands" -> JSON.valueToTree(target.commands());
            case "command" -> executeCommand(request);
            case "events" -> new EventSnapshot(eventsAfter(eventCursor(request.get("after"))), lastRequestSequence + 1);
            default -> throw new IllegalArgumentException("Unknown automation operation");
        };
        return () -> response;
    }

    private JsonNode executeCommand(JsonNode request) {
        String name = request.path("name").asText();
        JsonNode arguments = request.path("arguments");
        if (!arguments.isObject()) throw new IllegalArgumentException("arguments must be an object");
        JsonNode requestId = request.get("requestId");
        if (requestId == null) return executeAndRecord(name, arguments, arguments.deepCopy(), null);

        JsonNode number = requestId.path("sequence");
        if (!requestId.isObject() || requestId.size() != 2 || !number.canConvertToLong()
                || !number.canConvertToExactIntegral() || number.asLong() <= 0 || number.asLong() == Long.MAX_VALUE) {
            throw new IllegalArgumentException("requestId must contain a streamId and a positive sequence");
        }
        if (!eventStreamId.equals(requestId.path("streamId").asText())) {
            throw new IllegalArgumentException("Command request belongs to a different engine session");
        }
        long requestSequence = number.asLong();
        if (requestSequence <= lastRequestSequence) {
            var receipt = receipts.get(requestSequence);
            if (receipt == null) throw new IllegalArgumentException("The command receipt has expired");
            if (!receipt.name().equals(name) || !receipt.arguments().equals(arguments)) {
                throw new IllegalArgumentException("Command request sequence is already used by a different operation");
            }
            if (receipt.failure() != null) throw receipt.failure();
            return receipt.result();
        }
        if (requestSequence != lastRequestSequence + 1) {
            throw new IllegalArgumentException("Expected command request sequence " + (lastRequestSequence + 1));
        }

        JsonNode snapshot = arguments.deepCopy();
        try {
            JsonNode result = executeAndRecord(name, arguments, snapshot, requestId);
            receipts.put(requestSequence, new CommandReceipt(name, snapshot, result, null));
            return result;
        } catch (RuntimeException failure) {
            receipts.put(requestSequence, new CommandReceipt(name, snapshot, null, failure));
            throw failure;
        } finally {
            lastRequestSequence = requestSequence;
            if (receipts.size() > HISTORY_LIMIT) receipts.remove(receipts.keySet().iterator().next());
        }
    }

    private JsonNode executeAndRecord(String name, JsonNode arguments, JsonNode snapshot, JsonNode requestId) {
        if (!target.supportsCommand(name)) throw new IllegalArgumentException("Unknown game command: " + name);
        JsonNode result = copyResult(target.execute(name, arguments));
        appendEvent(name, snapshot, result, requestId);
        return result;
    }

    static long eventCursor(JsonNode after) {
        if (after == null) {
            return 0;
        }
        if (after.canConvertToLong() && after.canConvertToExactIntegral() && after.longValue() >= 0) {
            return after.longValue();
        }
        throw new IllegalArgumentException("after must be a nonnegative integer no larger than " + Long.MAX_VALUE);
    }

    private ArrayNode eventsAfter(long cursor) {
        ArrayNode history = JSON.createArrayNode();
        synchronized (events) {
            if (cursor >= sequence) {
                return history;
            }
            if (cursor == sequence - 1) {
                return history.add(events.getLast());
            }
            for (ObjectNode event : events) {
                if (event.path("sequence").asLong() > cursor) {
                    history.add(event);
                }
            }
        }
        return history;
    }

    /**
     * Records a completed local command and may be called from any thread.
     * Keep the arguments and result stable during the call so they can be copied.
     * A {@code null} result is stored as JSON null.
     */
    public void record(String name, JsonNode arguments, JsonNode result) {
        appendEvent(name, arguments.deepCopy(), copyResult(result), null);
    }

    private static JsonNode copyResult(JsonNode result) {
        return result == null ? NullNode.getInstance() : result.deepCopy();
    }

    private void appendEvent(String name, JsonNode argumentsSnapshot, JsonNode resultSnapshot, JsonNode requestId) {
        synchronized (events) {
            ObjectNode event = JSON.createObjectNode().put("sequence", ++sequence)
                    .put("time", Instant.now().toString()).put("command", name);
            event.set("arguments", argumentsSnapshot);
            event.set("result", resultSnapshot);
            if (requestId != null) event.set("requestId", requestId);
            events.addLast(event);
            while (events.size() > HISTORY_LIMIT) events.removeFirst();
        }
    }

    @Override public void close() {
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            finishScreenshotDraw();
            Job job;
            while ((job = jobs.pollFirst()) != null) {
                job.result.completeExceptionally(new IllegalStateException("Engine closed"));
            }
            jobsPending = false;
        }
        // HTTP shutdown can consume an interrupt while waiting for its dispatcher.
        boolean interruptedOnEntry = Thread.interrupted();
        try {
            try {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
            } catch (IllegalStateException | SecurityException ignored) {
                // JVM shutdown or restricted hook access must not stop session cleanup.
            }
            server.stop(0);
            workers.shutdownNow();
            try {
                session.removeIfOwned(token);
            } catch (IOException ignored) { /* The descriptor may have been moved or damaged externally. */ }
        } finally {
            if (interruptedOnEntry) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
