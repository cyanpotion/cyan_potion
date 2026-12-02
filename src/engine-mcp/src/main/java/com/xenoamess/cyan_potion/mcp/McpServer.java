package com.xenoamess.cyan_potion.mcp;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.Reader;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** MCP stdio transport pinned to the 2025-11-25 handshake protocol. */
public final class McpServer {
    private static final String EVENT_STREAM_METADATA = "com.xenoamess.cyan-potion/eventStreamId";
    private static final String SESSION_RECOVERY = ". Start the game or select its current session file.";
    private static final String INVALID_PNG_RESPONSE = "Engine response did not contain a complete PNG image";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(12);
    private static final Duration SCREENSHOT_TIMEOUT = Duration.ofSeconds(40);
    private static final ObjectReader GAME_RESPONSES = AutomationBridge.JSON.reader()
            .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private static final ObjectWriter STDIO_RESPONSES = AutomationBridge.JSON.writer()
            .without(JsonGenerator.Feature.AUTO_CLOSE_TARGET)
            .without(JsonGenerator.Feature.FLUSH_PASSED_TO_STREAM);
    private static final byte[] STDIO_NEWLINE = System.lineSeparator().getBytes(StandardCharsets.UTF_8);
    private static final int STDIO_BUFFER_BYTES = 64 * 1024;
    private static final List<ToolSpec> TOOL_SPECS = List.of(
            tool("engine_status", "Read the running engine and game state", Map.of(), List.of(), true),
            tool("engine_commands", "Discover game commands and their JSON schemas", Map.of(), List.of(), true),
            tool("engine_command", "Execute a discovered command on the game thread",
                    Map.of("name", Map.of("type", "string"), "arguments", Map.of("type", "object"),
                            "requestId", Map.of("type", "object", "properties",
                                    Map.of("streamId", Map.of("type", "string"),
                                            "sequence", Map.of("type", "integer", "minimum", 1, "maximum", Long.MAX_VALUE - 1)),
                                    "required", List.of("streamId", "sequence"), "additionalProperties", false)),
                    List.of("name", "arguments"), false),
            tool("engine_screenshot", "Capture the current rendered game frame as PNG", Map.of(), List.of(), true),
            tool("engine_events", "Read recent executed commands after a sequence number within the current event stream",
                    Map.of("after", Map.of("type", "integer", "minimum", 0, "maximum", Long.MAX_VALUE)),
                    List.of(), true));
    private static final List<Map<String, Object>> TOOL_DEFINITIONS =
            TOOL_SPECS.stream().map(ToolSpec::definition).toList();
    private static final ObjectNode TOOL_LIST_RESULT =
            AutomationBridge.JSON.valueToTree(Map.of("tools", TOOL_DEFINITIONS));

    private record ToolSpec(String name, Map<String, Object> definition, Set<String> argumentNames) { }

    private final Path sessionFile;
    private final Duration requestTimeout;
    private final Duration screenshotTimeout;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .proxy(HttpClient.Builder.NO_PROXY)
            .build();
    private boolean initialized;
    private boolean ready;

    public McpServer(Path sessionFile) {
        this(sessionFile, REQUEST_TIMEOUT, SCREENSHOT_TIMEOUT);
    }

    McpServer(Path sessionFile, Duration requestTimeout, Duration screenshotTimeout) {
        this.sessionFile = sessionFile;
        this.requestTimeout = requestTimeout;
        this.screenshotTimeout = screenshotTimeout;
    }

    public static void main(String[] args) throws Exception {
        Path session = Path.of(args.length == 0 ? "src/xenoamess_chess/target/automation-session.json" : args[0]);
        new McpServer(session).runUtf8(new InputStreamReader(System.in, StandardCharsets.UTF_8), System.out);
    }

    public void run(BufferedReader input, PrintWriter output) throws Exception {
        serve(input::readLine, response -> {
            STDIO_RESPONSES.writeValue(output, response);
            output.println();
            return !output.checkError();
        });
    }

    void runUtf8(Reader input, PrintStream output) throws IOException {
        var buffered = new BufferedOutputStream(output, STDIO_BUFFER_BYTES);
        serve(new StdioFrames(input)::read, response -> {
            STDIO_RESPONSES.writeValue(buffered, response);
            buffered.write(STDIO_NEWLINE);
            buffered.flush();
            return !output.checkError();
        });
    }

    @FunctionalInterface
    private interface StdioSource {
        String read() throws IOException;
    }

    @FunctionalInterface
    private interface StdioSink {
        boolean write(JsonNode response) throws IOException;
    }

    private void serve(StdioSource input, StdioSink output) throws IOException {
        String line;
        while ((line = input.read()) != null) {
            if (line.isBlank()) continue;
            JsonNode response = process(line, true);
            if (response != null && !output.write(response)) {
                return;
            }
        }
    }

    private static final class StdioFrames {
        private final Reader input;
        private final char[] buffer = new char[8192];
        private int position;
        private int limit;

        private StdioFrames(Reader input) {
            this.input = input;
        }

        private String read() throws IOException {
            StringBuilder partial = null;
            while (true) {
                if (position == limit) {
                    int count = input.read(buffer);
                    // At EOF, only newline-terminated requests have been received completely.
                    if (count == -1) return null;
                    position = 0;
                    limit = count;
                }

                int start = position;
                while (position < limit && buffer[position] != '\n') position++;
                int length = position - start;
                if (position < limit) {
                    position++;
                    return partial == null ? new String(buffer, start, length)
                            : partial.append(buffer, start, length).toString();
                }

                if (partial == null) partial = new StringBuilder(length);
                partial.append(buffer, start, length);
            }
        }
    }

    public JsonNode process(String line) {
        return process(line, false);
    }

    private JsonNode process(String line, boolean streamBinaryImages) {
        JsonNode request;
        try { request = AutomationBridge.REQUEST_DOCUMENTS.readTree(line); }
        catch (Exception invalid) { return error(null, -32700, "Parse error"); }
        if (request == null || !request.isObject()) {
            return error(null, -32600, "Invalid request");
        }
        JsonNode id = request.get("id");
        if (id != null && !id.isTextual() && !id.canConvertToExactIntegral()) {
            return error(null, -32600, "Invalid request");
        }
        JsonNode methodNode = request.path("method");
        if (!"2.0".equals(request.path("jsonrpc").textValue()) || !methodNode.isTextual()) {
            return error(id, -32600, "Invalid request");
        }
        String method = methodNode.textValue();
        if (id == null) {
            JsonNode parameters = request.path("params");
            if ("notifications/initialized".equals(method) && initialized
                    && (parameters.isMissingNode() || parameters.isObject())) {
                ready = true;
            }
            return null;
        }
        try {
            if ("initialize".equals(method)) {
                if (initialized) return error(id, -32600, "Already initialized");
                JsonNode parameters = request.path("params");
                if (!parameters.path("protocolVersion").isTextual()) {
                    return error(id, -32602, "initialize requires a string protocolVersion");
                }
                JsonNode capabilities = parameters.path("capabilities");
                if (!capabilities.isMissingNode() && !capabilities.isObject()) {
                    return error(id, -32602, "initialize capabilities must be an object when provided");
                }
                JsonNode clientInfo = parameters.path("clientInfo");
                if (!clientInfo.isMissingNode() && (!clientInfo.isObject()
                        || !clientInfo.path("name").isTextual() || !clientInfo.path("version").isTextual())) {
                    return error(id, -32602, "initialize clientInfo requires an object with a string name and version");
                }
                initialized = true;
                return result(id, Map.of("protocolVersion", "2025-11-25", "capabilities", Map.of("tools", Map.of()),
                        "serverInfo", Map.of("name", "cyan-potion-engine", "version", "0.1.0"),
                        "instructions", "Use engine_commands to discover the commands advertised by the running game. "
                                + "Check engine_status before changing state. "
                                + "Direct game commands and available UI commands share the game rules. "
                                + "Use engine_screenshot to verify the displayed result. "
                                + "Failed commands must leave game state unchanged. "
                                + "Start the game before calling game tools. Session discovery is local to this checkout."));
            }
            if ("ping".equals(method)) {
                JsonNode parameters = request.path("params");
                if (!parameters.isMissingNode() && !parameters.isObject()) {
                    return error(id, -32602, "ping params must be an object when provided.");
                }
                return result(id, Map.of());
            }
            if (!ready) return error(id, -32002, "Initialize and send notifications/initialized first");
            return switch (method) {
                case "tools/list" -> {
                    JsonNode listParams = request.path("params");
                    if (!listParams.isMissingNode() && !listParams.isObject()) {
                        yield error(id, -32602, "tools/list params must be an object when provided.");
                    }
                    if (listParams.has("cursor")) {
                        yield error(id, -32602, "Invalid tools/list cursor. Retry without a cursor.");
                    }
                    yield result(id, TOOL_LIST_RESULT.deepCopy());
                }
                case "tools/call" -> call(id, request.path("params"), streamBinaryImages);
                default -> error(id, -32601, "Method not found: " + method);
            };
        } catch (Exception failure) { return error(id, -32603, failure.getMessage() == null ? failure.toString() : failure.getMessage()); }
    }

    public static List<Map<String, Object>> tools() {
        return TOOL_DEFINITIONS;
    }

    private static ToolSpec tool(String name, String description, Map<String, ?> properties, List<String> required, boolean readOnly) {
        var schema = Map.of("type", "object", "properties", properties, "required", required, "additionalProperties", false);
        var annotations = Map.of("readOnlyHint", readOnly, "destructiveHint", !readOnly, "openWorldHint", false);
        var definition = Map.<String, Object>of("name", name, "description", description, "inputSchema", schema,
                "annotations", annotations);
        return new ToolSpec(name, definition, properties.keySet());
    }

    private static ToolSpec findTool(String name) {
        for (int index = 0; index < TOOL_SPECS.size(); index++) {
            ToolSpec specification = TOOL_SPECS.get(index);
            if (specification.name().equals(name)) {
                return specification;
            }
        }
        return null;
    }

    private JsonNode call(JsonNode id, JsonNode parameters, boolean streamBinaryImages) {
        if (!parameters.isObject()) {
            return error(id, -32602, "tools/call params must be an object.");
        }
        if (parameters.has("task")) {
            return error(id, -32601, "Task-augmented tools/call is unavailable. Retry without params.task.");
        }
        JsonNode metadata = parameters.get("_meta");
        if (metadata != null) {
            if (!metadata.isObject()) {
                return error(id, -32602, "tools/call params._meta must be an object when provided.");
            }
            JsonNode progressToken = metadata.get("progressToken");
            if (progressToken != null && !progressToken.isTextual() && !progressToken.isNumber()) {
                return error(id, -32602, "tools/call params._meta.progressToken must be a string or number.");
            }
        }
        JsonNode toolName = parameters.path("name");
        if (!toolName.isTextual()) {
            return error(id, -32602, "tools/call params.name must be a string.");
        }
        String tool = toolName.textValue();
        ToolSpec specification = findTool(tool);
        if (specification == null) return error(id, -32602, "Unknown tool: " + tool);
        JsonNode arguments = parameters.path("arguments");
        if (arguments.isMissingNode()) arguments = AutomationBridge.JSON.createObjectNode();
        if (!arguments.isObject()) return error(id, -32602, "arguments must be an object");
        ObjectNode operation = AutomationBridge.JSON.createObjectNode();
        try {
            for (var argument : arguments.properties()) {
                String name = argument.getKey();
                if (!specification.argumentNames().contains(name)) {
                    throw new IllegalArgumentException("Unknown argument " + name + " for " + tool);
                }
            }
            switch (tool) {
                case "engine_status" -> operation.put("operation", "status");
                case "engine_commands" -> operation.put("operation", "commands");
                case "engine_screenshot" -> operation.put("operation", "screenshot");
                case "engine_events" -> operation.put("operation", "events")
                        .put("after", AutomationBridge.eventCursor(arguments.get("after")));
                case "engine_command" -> {
                    if (!arguments.path("name").isTextual() || !arguments.path("arguments").isObject()) throw new IllegalArgumentException("name and object arguments are required");
                    operation.put("operation", "command").put("name", arguments.path("name").asText()).set("arguments", arguments.get("arguments"));
                    if (arguments.has("requestId")) operation.set("requestId", arguments.get("requestId"));
                }
                default -> throw new IllegalArgumentException("Unknown tool");
            }
            boolean events = "engine_events".equals(tool);
            HttpResponse<BridgeBody> response = request(operation, streamBinaryImages);
            if (response.statusCode() != 200) {
                JsonNode failure = AutomationBridge.JSON.readTree(response.body().bytes());
                throw new IllegalStateException(failure.path("error").asText("Engine request failed"));
            }
            if ("engine_screenshot".equals(tool)) {
                return result(id, screenshotResult(response, streamBinaryImages));
            }
            JsonNode body = switch (tool) {
                case "engine_status", "engine_command", "engine_events" -> GAME_RESPONSES.readTree(response.body().bytes());
                default -> AutomationBridge.JSON.readTree(response.body().bytes());
            };
            ObjectNode toolResult = AutomationBridge.JSON.createObjectNode();
            toolResult.putArray("content").addObject().put("type", "text")
                    .put("text", AutomationBridge.JSON.writeValueAsString(body));
            toolResult.putObject("structuredContent").set("data", body);
            toolResult.put("isError", false);
            if (events) {
                var headers = response.headers();
                headers.firstValue(AutomationBridge.EVENT_STREAM_HEADER)
                        .ifPresent(streamId -> toolResult.withObject("/_meta").put(EVENT_STREAM_METADATA, streamId));
                headers.firstValueAsLong(AutomationBridge.NEXT_REQUEST_HEADER).ifPresent(sequence ->
                        toolResult.withObject("/_meta").put("com.xenoamess.cyan-potion/nextRequestSequence", sequence));
                headers.firstValueAsLong(AutomationBridge.EVENT_GAP_HEADER).ifPresent(sequence ->
                        toolResult.withObject("/_meta").put("com.xenoamess.cyan-potion/firstRetainedEvent", sequence));
            }
            return result(id, toolResult);
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return result(id, Map.of("content", List.of(Map.of("type", "text", "text", failure.getMessage() == null ? failure.toString() : failure.getMessage())), "isError", true));
        }
    }

    private static ObjectNode screenshotResult(HttpResponse<BridgeBody> response, boolean streamBinaryImages)
            throws IOException {
        var headers = response.headers();
        var result = AutomationBridge.JSON.createObjectNode();
        var image = result.putArray("content").addObject()
                .put("type", "image").put("mimeType", AutomationBridge.PNG_TYPE);
        JsonNode frame;
        if (AutomationBridge.PNG_TYPE.equalsIgnoreCase(headers.firstValue("Content-Type").orElse(""))) {
            PngBuffers buffers = response.body().png();
            byte[] png = response.body().bytes();
            if (!(buffers == null ? AutomationBridge.hasPngBoundaries(png) : buffers.hasPngBoundaries())) {
                throw new IOException(INVALID_PNG_RESPONSE);
            }
            if (buffers != null) {
                image.putPOJO("data", buffers);
            } else if (streamBinaryImages) {
                image.put("data", png);
            } else {
                image.put("data", Base64.getEncoder().encodeToString(png));
            }
            var presentation = headers.firstValueAsLong(AutomationBridge.PRESENTATION_FRAME_HEADER);
            var step = headers.firstValueAsLong(AutomationBridge.GAME_STEP_HEADER);
            if (presentation.isPresent() != step.isPresent()) {
                throw new IOException("Incomplete screenshot frame metadata");
            }
            frame = presentation.isPresent() ? AutomationBridge.JSON.createObjectNode()
                    .put("presentationFrame", presentation.getAsLong()).put("gameStep", step.getAsLong()) : null;
        } else {
            // Older engines reply with Base64 JSON even when the client requests PNG.
            LegacyScreenshot legacy = readLegacyScreenshot(response.body().bytes());
            if (streamBinaryImages) {
                image.putPOJO("data", PngBuffers.wrap(legacy.png()));
            } else {
                image.put("data", Base64.getEncoder().encodeToString(legacy.png()));
            }
            frame = legacy.frame();
        }
        if (frame != null && frame.isObject()) {
            result.putObject("_meta").set("com.xenoamess.cyan-potion/frame", frame);
        }
        return result;
    }

    private record LegacyScreenshot(byte[] png, JsonNode frame) { }

    private static LegacyScreenshot readLegacyScreenshot(byte[] document) throws IOException {
        try (var parser = AutomationBridge.JSON.createParser(document)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new IOException(INVALID_PNG_RESPONSE);
            }
            byte[] png = null;
            JsonNode frame = null;
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String name = parser.currentName();
                JsonToken value = parser.nextToken();
                switch (name) {
                    case "data" -> {
                        if (value != JsonToken.VALUE_STRING) throw new IOException(INVALID_PNG_RESPONSE);
                        png = parser.getBinaryValue();
                    }
                    case "frame" -> frame = AutomationBridge.JSON.readTree(parser);
                    default -> parser.skipChildren();
                }
            }
            if (parser.currentToken() != JsonToken.END_OBJECT || parser.nextToken() != null
                    || !AutomationBridge.hasPngBoundaries(png)) {
                throw new IOException(INVALID_PNG_RESPONSE);
            }
            return new LegacyScreenshot(png, frame);
        } catch (JsonProcessingException invalid) {
            throw new IOException(INVALID_PNG_RESPONSE, invalid);
        }
    }

    private record BridgeBody(byte[] bytes, PngBuffers png) { }

    private static HttpResponse.BodySubscriber<BridgeBody> readBody(HttpResponse.ResponseInfo info, boolean bufferPng) {
        if (bufferPng && info.statusCode() == 200
                && AutomationBridge.PNG_TYPE.equalsIgnoreCase(info.headers().firstValue("Content-Type").orElse(""))) {
            long length = info.headers().firstValueAsLong("Content-Length").orElse(0);
            if (length > 0 && length <= Integer.MAX_VALUE) {
                return HttpResponse.BodySubscribers.mapping(PngBuffers.subscriber(), png -> new BridgeBody(null, png));
            }
        }
        return HttpResponse.BodySubscribers.mapping(HttpResponse.BodySubscribers.ofByteArray(),
                bytes -> new BridgeBody(bytes, null));
    }

    private HttpResponse<BridgeBody> request(JsonNode operation, boolean streamBinaryImages) throws Exception {
        JsonNode session;
        try (var input = Files.newInputStream(sessionFile)) {
            session = AutomationBridge.REQUEST_DOCUMENTS.readTree(input);
        } catch (NoSuchFileException missing) {
            throw new IOException("Local engine session file does not exist: " + sessionFile + SESSION_RECOVERY,
                    missing);
        } catch (JsonProcessingException invalid) {
            throw invalidSessionFile(invalid);
        }
        if (session == null || !session.isObject()) {
            throw invalidSessionFile(null);
        }
        URI uri = URI.create(session.path("url").asText());
        if (!"http".equals(uri.getScheme()) || !"127.0.0.1".equals(uri.getHost()) || !"/automation".equals(uri.getPath())) throw new IllegalArgumentException("Session endpoint must be the local engine bridge");
        String operationName = operation.path("operation").asText();
        boolean screenshot = "screenshot".equals(operationName);
        Duration timeout = screenshot ? screenshotTimeout : requestTimeout;
        var request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + session.path("token").asText())
                .POST(HttpRequest.BodyPublishers.ofByteArray(AutomationBridge.JSON.writeValueAsBytes(operation)));
        if (screenshot) {
            request.header("Accept", AutomationBridge.PNG_TYPE);
        }
        try {
            return sendWithinDeadline(request.build(), timeout, screenshot && streamBinaryImages);
        } catch (ConnectException | HttpConnectTimeoutException failure) {
            throw new IOException("Cannot connect to the local engine using session file " + sessionFile
                    + SESSION_RECOVERY + " " + failure, failure);
        } catch (IOException failure) {
            if (screenshot && failure instanceof HttpTimeoutException) {
                throw new IOException("Timed out waiting for the engine screenshot response", failure);
            }
            if ("command".equals(operationName)) {
                throw new IOException("Command outcome is unknown. Check engine_status or engine_events before retrying. "
                        + failure, failure);
            }
            throw failure;
        }
    }

    private HttpResponse<BridgeBody> sendWithinDeadline(HttpRequest request, Duration timeout, boolean bufferPng)
            throws IOException, InterruptedException {
        if (Thread.interrupted()) {
            throw new InterruptedException();
        }
        // The HttpRequest timer may stop once the headers arrive. Bound the body subscriber as well.
        long deadline = System.nanoTime() + timeout.toNanos();
        var response = client.sendAsync(request, info -> readBody(info, bufferPng));
        try {
            return response.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException expired) {
            response.cancel(true);
            throw new HttpTimeoutException("Timed out waiting for the complete engine response");
        } catch (InterruptedException interrupted) {
            response.cancel(true);
            throw interrupted;
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof IOException io) throw io;
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IOException("Could not receive the engine response", cause);
        }
    }

    private IOException invalidSessionFile(JsonProcessingException cause) {
        return new IOException("Local engine session file must contain exactly one JSON object: "
                + sessionFile + SESSION_RECOVERY, cause);
    }

    private static JsonNode result(JsonNode id, Object value) {
        JsonNode tree = AutomationBridge.JSON.valueToTree(value);
        return result(id, tree);
    }

    private static JsonNode result(JsonNode id, JsonNode value) {
        ObjectNode response = AutomationBridge.JSON.createObjectNode().put("jsonrpc", "2.0");
        response.set("id", id);
        response.set("result", value);
        return response;
    }
    private static JsonNode error(JsonNode id, int code, String message) {
        ObjectNode response = AutomationBridge.JSON.createObjectNode().put("jsonrpc", "2.0");
        response.set("id", id); response.set("error", AutomationBridge.JSON.valueToTree(Map.of("code", code, "message", message))); return response;
    }
}
