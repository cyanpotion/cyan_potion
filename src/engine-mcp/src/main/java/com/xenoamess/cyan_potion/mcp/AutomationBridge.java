package com.xenoamess.cyan_potion.mcp;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Loopback-only bridge. The host drains requests on its game/render thread. */
public final class AutomationBridge implements AutoCloseable {
    public static final ObjectMapper JSON = new ObjectMapper();
    static final String EVENT_STREAM_HEADER = "Cyan-Potion-Event-Stream";
    // PNG signature followed by the length and type of the first IHDR chunk.
    private static final byte[] PNG_HEADER_PREFIX = HexFormat.of().parseHex("89504e470d0a1a0a0000000d49484452");
    private static final int PNG_HEADER_BYTES = PNG_HEADER_PREFIX.length + 13 + Integer.BYTES;
    // Empty IEND chunk, including its CRC.
    private static final byte[] PNG_IEND_CHUNK = HexFormat.of().parseHex("0000000049454e44ae426082");
    static final ObjectReader REQUEST_DOCUMENTS = JSON.reader().with(
            DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private final AutomationTarget target;
    private final HttpServer server;
    private final java.util.concurrent.ExecutorService workers;
    private final Thread shutdownHook;
    private final ArrayBlockingQueue<Job> jobs = new ArrayBlockingQueue<>(128);
    private final ArrayDeque<ObjectNode> events = new ArrayDeque<>();
    private final String eventStreamId = UUID.randomUUID().toString();
    private final String token;
    private final SessionDescriptor session;
    // Guarded by the events monitor together with the history it numbers.
    private long sequence;
    private boolean closed;

    private enum DrainMode { ALL, BEFORE_DRAW, AFTER_DRAW }

    private static final class Job {
        private final JsonNode request;
        private final CompletableFuture<PreparedResponse> result = new CompletableFuture<>();
        // Guarded by the bridge monitor shared by dequeue and cancellation.
        private boolean started;

        private Job(JsonNode request) {
            this.request = request;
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
        this.target = target;
        session = new SessionDescriptor(sessionFile);
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        token = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        workers = Executors.newFixedThreadPool(4, runnable -> {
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
            Job job = new Job(request);
            if (!enqueue(job)) { reply(exchange, 503, Map.of("error", "Automation queue unavailable")); return; }
            PreparedResponse prepared;
            try {
                prepared = job.result.get(10, TimeUnit.SECONDS);
            } catch (TimeoutException timeout) {
                String message = cancelBeforeStart(job)
                        ? "Request timed out before execution and was removed from the queue"
                        : "The game thread already started the request; check engine state or events before retrying";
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
            if ("events".equals(request.path("operation").asText())) {
                exchange.getResponseHeaders().set(EVENT_STREAM_HEADER, eventStreamId);
            }
            reply(exchange, 200, response);
        } catch (com.fasterxml.jackson.core.JsonProcessingException invalid) {
            reply(exchange, 400, Map.of("error", "Invalid JSON"));
        } finally { exchange.close(); }
    }

    private static void reply(HttpExchange exchange, int status, Object value) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(value);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private synchronized boolean enqueue(Job job) {
        return !closed && jobs.offer(job);
    }

    private static boolean isScreenshot(Job job) {
        return job != null && "screenshot".equals(job.request.path("operation").asText());
    }

    private synchronized Job takeJob(DrainMode mode) {
        Job job = closed ? null : jobs.peek();
        if (job == null || (mode == DrainMode.BEFORE_DRAW && isScreenshot(job))
                || (mode == DrainMode.AFTER_DRAW && !isScreenshot(job))) return null;
        jobs.remove();
        job.started = true;
        return job;
    }

    private synchronized boolean cancelBeforeStart(Job job) {
        if (job.started) {
            return false;
        }
        jobs.remove(job);
        job.result.cancel(false);
        return true;
    }

    /** Call once per frame, on the thread which owns game state and the GL context. */
    public void drain() {
        drain(DrainMode.ALL, null);
    }

    /** Runs queued requests up to the first screenshot, which must observe the upcoming draw. */
    public boolean drainBeforeDraw() {
        drain(DrainMode.BEFORE_DRAW, null);
        return isScreenshot(jobs.peek());
    }

    /** Captures consecutive screenshot requests after all layers have drawn, before any later game command. */
    public void drainAfterDraw(long presentationFrame, long gameStep) {
        drain(DrainMode.AFTER_DRAW, Map.of("presentationFrame", presentationFrame, "gameStep", gameStep));
    }

    private void drain(DrainMode mode, Map<String, Long> frame) {
        for (int count = 0; count < 128; count++) {
            Job job = takeJob(mode);
            if (job == null) return;
            try { job.result.complete(dispatch(job.request, frame)); }
            catch (Exception failure) { job.result.completeExceptionally(failure); }
        }
    }

    private PreparedResponse dispatch(JsonNode request, Map<String, Long> frame) throws Exception {
        String operation = request.path("operation").asText();
        if ("screenshot".equals(operation)) {
            AutomationTarget.PreparedScreenshot screenshot = target.prepareScreenshot();
            return () -> {
                byte[] png = screenshot.encodePng();
                if (png == null || png.length < PNG_HEADER_BYTES + PNG_IEND_CHUNK.length
                        || Arrays.mismatch(png, 0, PNG_HEADER_PREFIX.length,
                                PNG_HEADER_PREFIX, 0, PNG_HEADER_PREFIX.length) != -1
                        || Arrays.mismatch(png, png.length - PNG_IEND_CHUNK.length, png.length,
                                PNG_IEND_CHUNK, 0, PNG_IEND_CHUNK.length) != -1) {
                    throw new IOException("Screenshot encoder did not produce a PNG image");
                }
                return frame == null ? Map.of("mimeType", "image/png", "data", png)
                        : Map.of("mimeType", "image/png", "data", png, "frame", frame);
            };
        }

        JsonNode response = switch (operation) {
            case "status" -> {
                JsonNode state = target.state();
                yield state == null ? null : state.deepCopy();
            }
            case "commands" -> JSON.valueToTree(target.commands());
            case "command" -> {
                String name = request.path("name").asText();
                if (!target.supportsCommand(name)) {
                    throw new IllegalArgumentException("Unknown game command: " + name);
                }
                JsonNode arguments = request.path("arguments");
                if (!arguments.isObject()) throw new IllegalArgumentException("arguments must be an object");
                JsonNode argumentsSnapshot = arguments.deepCopy();
                JsonNode resultSnapshot = copyResult(target.execute(name, arguments));
                appendEvent(name, argumentsSnapshot, resultSnapshot);
                yield resultSnapshot;
            }
            case "events" -> eventsAfter(eventCursor(request.get("after")));
            default -> throw new IllegalArgumentException("Unknown automation operation");
        };
        return () -> response;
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
        appendEvent(name, arguments.deepCopy(), copyResult(result));
    }

    private static JsonNode copyResult(JsonNode result) {
        return result == null ? NullNode.getInstance() : result.deepCopy();
    }

    private void appendEvent(String name, JsonNode argumentsSnapshot, JsonNode resultSnapshot) {
        synchronized (events) {
            ObjectNode event = JSON.createObjectNode().put("sequence", ++sequence)
                    .put("time", Instant.now().toString()).put("command", name);
            event.set("arguments", argumentsSnapshot);
            event.set("result", resultSnapshot);
            events.addLast(event);
            while (events.size() > 256) events.removeFirst();
        }
    }

    @Override public void close() {
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
        }
        // HTTP shutdown can consume an interrupt while waiting for its dispatcher.
        boolean interruptedOnEntry = Thread.interrupted();
        try {
            try {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
            } catch (IllegalStateException | SecurityException ignored) {
                // JVM shutdown or restricted hook access must not stop session cleanup.
            }
            Job job;
            while ((job = jobs.poll()) != null) job.result.completeExceptionally(new IllegalStateException("Engine closed"));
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
