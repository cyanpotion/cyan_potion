package com.xenoamess.cyan_potion.mcp;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import com.sun.nio.file.ExtendedOpenOption;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLockInterruptionException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class McpServerTest {
    private static String rpc(int id, String method, Object parameters) throws Exception {
        return AutomationBridge.JSON.writeValueAsString(Map.of("jsonrpc", "2.0", "id", id, "method", method, "params", parameters));
    }
    private static JsonNode initialize(McpServer server) throws Exception {
        JsonNode initialization = server.process(rpc(1, "initialize", Map.of("protocolVersion", "2025-11-25")))
                .path("result");
        assertEquals("2025-11-25", initialization.path("protocolVersion").asText());
        assertNull(server.process("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
        return initialization;
    }
    @Test void protocolLifecycleAndErrors() throws Exception {
        McpServer server = new McpServer(Path.of("missing-session"));
        assertEquals(-32700, server.process("{").path("error").path("code").asInt());
        assertEquals(-32600, server.process("[]").path("error").path("code").asInt());
        assertEquals(-32002, server.process(rpc(1, "tools/list", Map.of())).path("error").path("code").asInt());
        String instructions = initialize(server).path("instructions").asText();
        assertTrue(instructions.contains("engine_commands to discover the commands advertised by the running game"));
        assertFalse(instructions.contains("ui_click"));
        assertFalse(instructions.contains("ui_key"));
        assertEquals(5, server.process(rpc(2, "tools/list", Map.of())).path("result").path("tools").size());
        assertEquals(-32602, server.process(rpc(3, "tools/call", Map.of("name", "missing"))).path("error").path("code").asInt());
        assertTrue(server.process(rpc(4, "tools/call", Map.of("name", "engine_status"))).path("result").path("isError").asBoolean());
        assertNull(server.process("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/cancelled\"}"));
    }

    @Test void toolCallsRequireObjectParametersAndAStringToolName() throws Exception {
        var server = new McpServer(Path.of("missing-session"));
        initialize(server);
        String paramsError = "tools/call params must be an object.";
        String nameError = "tools/call params.name must be a string.";
        var invalid = Map.of(
                "", paramsError,
                ",\"params\":null", paramsError,
                ",\"params\":[]", paramsError,
                ",\"params\":\"engine_status\"", paramsError,
                ",\"params\":{}", nameError,
                ",\"params\":{\"name\":null}", nameError,
                ",\"params\":{\"name\":12}", nameError);
        String request = "{\"jsonrpc\":\"2.0\",\"id\":%d,\"method\":\"tools/call\"%s}";
        int id = 1;
        for (var entry : invalid.entrySet()) {
            JsonNode reply = server.process(request.formatted(++id, entry.getKey()));
            assertEquals(id, reply.path("id").asInt(-1));
            assertEquals(-32602, reply.at("/error/code").asInt());
            assertEquals(entry.getValue(), reply.at("/error/message").asText());
        }
        JsonNode unknown = server.process(rpc(++id, "tools/call", Map.of("name", "12")));
        assertEquals(-32602, unknown.at("/error/code").asInt());
        assertEquals("Unknown tool: 12", unknown.at("/error/message").asText());
        assertTrue(server.process(rpc(++id, "tools/call", Map.of("name", "engine_status")))
                .at("/result/isError").asBoolean());
    }

    @Test void toolDiscoveryRejectsUnknownCursorsAndAllowsARetry() throws Exception {
        var server = new McpServer(Path.of("missing-session"));
        var cursor = Map.of("cursor", "stale-page-token");
        JsonNode beforeInitialization = server.process(rpc(8, "tools/list", cursor));
        assertEquals(-32002, beforeInitialization.at("/error/code").asInt());

        initialize(server);
        JsonNode rejected = server.process(rpc(2, "tools/list", cursor));
        assertEquals(2, rejected.path("id").asInt());
        assertEquals(-32602, rejected.at("/error/code").asInt(), rejected::toString);
        assertFalse(rejected.has("result"));
        JsonNode nullCursor = server.process(
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/list\",\"params\":{\"cursor\":null}}");
        assertEquals(-32602, nullCursor.at("/error/code").asInt());

        JsonNode retry = server.process(rpc(4, "tools/list", Map.of()));
        assertEquals(5, retry.at("/result/tools").size());
        assertFalse(retry.path("result").has("nextCursor"));
    }

    @Test void toolDiscoveryRequiresObjectParametersWhenPresent() throws Exception {
        var server = new McpServer(Path.of("missing-session"));
        initialize(server);
        String request = """
                {"jsonrpc":"2.0","id":%d,"method":"tools/list","params":%s}
                """;
        int id = 2;
        for (String invalidParameters : List.of("[{\"cursor\":\"old\"}]", "[]", "null", "1", "false", "\"old\"")) {
            JsonNode response = server.process(request.formatted(id, invalidParameters));
            assertEquals(id, response.path("id").asInt());
            assertEquals(-32602, response.at("/error/code").asInt(), response::toString);
            assertTrue(response.at("/error/message").asText().contains("params must be an object"));
            id++;
        }

        String omitted = """
                {"jsonrpc":"2.0","id":%d,"method":"tools/list"}
                """;
        JsonNode fullList = server.process(omitted.formatted(id++)).path("result");
        assertEquals(5, fullList.path("tools").size());
        JsonNode expected = fullList.deepCopy();
        ((ObjectNode) fullList.at("/tools/0/inputSchema")).put("type", "array");
        assertEquals(expected, server.process(rpc(id++, "tools/list", Map.of())).path("result"));
        assertEquals(expected, server.process(rpc(id, "tools/list",
                Map.of("_meta", Map.of("progressToken", "discovery")))).path("result"));
    }

    @Test void toolsCallValidatesMetadataBeforeSendingTheRequest(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        var owner = Executors.newSingleThreadScheduledExecutor();
        try (var bridge = new AutomationBridge(targetWithValue(12), session, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            var server = new McpServer(session);
            initialize(server);
            String call = """
                    {"jsonrpc":"2.0","id":%d,"method":"tools/call","params":{"name":"engine_status","_meta":%s}}
                    """;
            int id = 2;
            for (String invalid : List.of("[]", "null", "1", "false", "\"meta\"", "{\"progressToken\":{}}",
                    "{\"progressToken\":[]}", "{\"progressToken\":false}", "{\"progressToken\":null}")) {
                JsonNode reply = server.process(call.formatted(id, invalid));
                assertEquals(id++, reply.path("id").asInt());
                assertEquals(-32602, reply.at("/error/code").asInt(), reply::toString);
                assertTrue(reply.at("/error/message").asText().contains("params._meta"), reply::toString);
            }

            JsonNode task = server.process(rpc(id++, "tools/call", Map.of("name", "engine_status",
                    "_meta", List.of(), "task", Map.of("ttl", 1000))));
            assertEquals(-32601, task.at("/error/code").asInt(), task::toString);
            for (String metadata : List.of("{}", "{\"progressToken\":\"status\"}",
                    "{\"progressToken\":1.5,\"com.xenoamess.cyan-potion/trace\":{\"phase\":\"start\"}}")) {
                JsonNode reply = server.process(call.formatted(id, metadata));
                assertEquals(id++, reply.path("id").asInt());
                assertEquals(12, reply.at("/result/structuredContent/data/value").asInt(), reply::toString);
            }
            JsonNode omitted = server.process(rpc(id, "tools/call", Map.of("name", "engine_status")));
            assertEquals(12, omitted.at("/result/structuredContent/data/value").asInt(), omitted::toString);
        } finally {
            owner.shutdownNow();
        }
    }

    @Test void invalidVersionParametersLeaveInitializationAvailable() throws Exception {
        var server = new McpServer(Path.of("missing-session"));
        List<String> invalid = List.of(
                rpc(1, "initialize", Map.of()),
                rpc(2, "initialize", Map.of("protocolVersion", 20251125)),
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"initialize\",\"params\":{\"protocolVersion\":null}}");
        for (int index = 0; index < invalid.size(); index++) {
            JsonNode response = server.process(invalid.get(index));
            assertEquals(index + 1, response.path("id").asInt());
            assertEquals(-32602, response.at("/error/code").asInt(), response::toString);
        }

        String initialized = "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}";
        assertNull(server.process(initialized));
        assertEquals(-32002, server.process(rpc(4, "tools/list", Map.of())).at("/error/code").asInt());
        JsonNode retry = server.process(rpc(5, "initialize", Map.of("protocolVersion", "2025-06-18",
                "capabilities", Map.of(), "clientInfo", Map.of("name", "test", "version", "1"))));
        assertEquals("2025-11-25", retry.at("/result/protocolVersion").asText());
        assertEquals(-32002, server.process(rpc(6, "tools/list", Map.of())).at("/error/code").asInt());
        assertNull(server.process(initialized));
        assertEquals(5, server.process(rpc(7, "tools/list", Map.of())).at("/result/tools").size());
    }

    @Test void invalidClientFieldsLeaveInitializationAvailable() throws Exception {
        var server = new McpServer(Path.of("missing-session"));
        String initialize = """
                {"jsonrpc":"2.0","id":%d,"method":"initialize","params":{"protocolVersion":"2025-11-25",%s}}
                """;
        int id = 1;
        for (String field : List.of(
                "\"capabilities\":[]", "\"capabilities\":null", "\"capabilities\":17",
                "\"clientInfo\":[]", "\"clientInfo\":null", "\"clientInfo\":{}",
                "\"clientInfo\":{\"name\":\"client\"}", "\"clientInfo\":{\"name\":false,\"version\":\"1\"}",
                "\"clientInfo\":{\"name\":\"client\",\"version\":1}")) {
            JsonNode reply = server.process(initialize.formatted(id, field));
            assertEquals(id++, reply.path("id").asInt());
            assertEquals(-32602, reply.at("/error/code").asInt(), reply::toString);
        }

        String initialized = "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}";
        assertNull(server.process(initialized));
        assertEquals(-32002, server.process(rpc(id++, "tools/list", Map.of())).at("/error/code").asInt());
        JsonNode corrected = server.process(rpc(id++, "initialize", Map.of("protocolVersion", "2025-11-25",
                "capabilities", Map.of("customCapability", Map.of()),
                "clientInfo", Map.of("name", "client", "version", "1", "title", "Game client"))));
        assertEquals("2025-11-25", corrected.at("/result/protocolVersion").asText(), corrected::toString);
        assertEquals(-32002, server.process(rpc(id++, "tools/list", Map.of())).at("/error/code").asInt());
        assertNull(server.process(initialized));
        assertEquals(5, server.process(rpc(id, "tools/list", Map.of())).at("/result/tools").size());
    }

    @Test void invalidInitializedNotificationParametersDoNotMakeToolsAvailable() throws Exception {
        var server = new McpServer(Path.of("missing-session"));
        JsonNode handshake = server.process(rpc(1, "initialize", Map.of("protocolVersion", "2025-11-25")));
        assertEquals("2025-11-25", handshake.at("/result/protocolVersion").asText());
        String notification = """
                {"jsonrpc":"2.0","method":"notifications/initialized","params":%s}
                """;
        int id = 2;
        for (String invalidParameters : List.of("[]", "null", "17", "false", "\"invalid\"")) {
            assertNull(server.process(notification.formatted(invalidParameters)));
            JsonNode discovery = server.process(rpc(id++, "tools/list", Map.of()));
            assertEquals(-32002, discovery.at("/error/code").asInt(), discovery::toString);
        }

        assertNull(server.process(notification.formatted("{\"_meta\":{}}")));
        assertEquals(5, server.process(rpc(id, "tools/list", Map.of())).at("/result/tools").size());
    }

    @Test void stdioRequiresOneCompleteMessagePerLine() throws Exception {
        var server = new McpServer(Path.of("missing-session"));
        String initialize = rpc(1, "initialize", Map.of("protocolVersion", "2025-11-25"));
        String initialized = "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}";
        String toolsId = "tools\n\u68cb\uD83C\uDFAE".repeat(1_000);
        String toolsWithStringId = AutomationBridge.JSON.writeValueAsString(
                Map.of("jsonrpc", "2.0", "id", toolsId, "method", "tools/list"));
        String input = String.join("\n", initialize + " {}", initialize + " trailing", initialize,
                initialized + " {}", rpc(2, "tools/list", Map.of()), initialized, toolsWithStringId + " \t");
        var output = new ByteArrayOutputStream();

        server.run(new BufferedReader(new StringReader(input)), new PrintWriter(output, true, StandardCharsets.UTF_8));

        List<String> lines = output.toString(StandardCharsets.UTF_8).lines().toList();
        for (int index : List.of(0, 1, 3)) {
            JsonNode parseError = AutomationBridge.JSON.readTree(lines.get(index));
            assertEquals(-32700, parseError.path("error").path("code").asInt());
            assertTrue(parseError.path("id").isNull());
        }
        assertEquals(6, lines.size(), "The valid notification must receive no response");
        JsonNode handshake = AutomationBridge.JSON.readTree(lines.get(2));
        assertEquals(1, handshake.path("id").asInt());
        assertEquals("2025-11-25", handshake.path("result").path("protocolVersion").asText());
        JsonNode beforeNotification = AutomationBridge.JSON.readTree(lines.get(4));
        assertEquals(-32002, beforeNotification.path("error").path("code").asInt());
        JsonNode afterNotification = AutomationBridge.JSON.readTree(lines.get(5));
        assertEquals(toolsId, afterNotification.path("id").asText());
        assertEquals(5, afterNotification.path("result").path("tools").size());

        var bytes = new ByteArrayOutputStream();
        var direct = new McpServer(Path.of("missing-session"));
        try (var stream = new PrintStream(bytes, true, StandardCharsets.US_ASCII)) {
            direct.runUtf8(new BufferedReader(new StringReader(input + "\r\n")), stream);
        }
        List<String> directLines = bytes.toString(StandardCharsets.UTF_8).lines().toList();
        assertEquals(lines.size(), directLines.size());
        for (int index = 0; index < lines.size(); index++) {
            assertEquals(AutomationBridge.JSON.readTree(lines.get(index)),
                    AutomationBridge.JSON.readTree(directLines.get(index)));
        }
    }

    @Test void stdioDoesNotForwardAnUnterminatedCommand(@TempDir Path directory) throws Exception {
        var forwarded = new AtomicInteger();
        HttpServer bridge = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            bridge.createContext("/automation", exchange -> {
                try (exchange) {
                    exchange.getRequestBody().readAllBytes();
                    byte[] reply = AutomationBridge.JSON.writeValueAsBytes(Map.of("count", forwarded.incrementAndGet()));
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, reply.length);
                    exchange.getResponseBody().write(reply);
                }
            });
            bridge.start();
            Path session = directory.resolve("session.json");
            AutomationBridge.JSON.writeValue(session.toFile(), Map.of("url",
                    "http://127.0.0.1:" + bridge.getAddress().getPort() + "/automation", "token", "test"));
            Map<String, Object> parameters = Map.of("name", "engine_command", "arguments",
                    Map.of("name", "increment", "arguments", Map.of()));
            String complete = rpc(2, "tools/call", parameters) + "\n" + rpc(3, "tools/call", parameters) + "\r\n";
            for (String suffix : List.of("", "\r")) {
                var server = new McpServer(session);
                initialize(server);
                forwarded.set(0);
                var bytes = new ByteArrayOutputStream();
                try (var output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
                    server.runUtf8(new BufferedReader(new StringReader(complete + rpc(4, "tools/call", parameters) + suffix)), output);
                }

                assertEquals(2, forwarded.get());
                List<String> replies = bytes.toString(StandardCharsets.UTF_8).lines().toList();
                assertEquals(2, replies.size());
                for (int index = 0; index < replies.size(); index++) {
                    JsonNode reply = AutomationBridge.JSON.readTree(replies.get(index));
                    assertEquals(index + 2, reply.path("id").asInt());
                    assertEquals(index + 1, reply.at("/result/structuredContent/data/count").asInt());
                }
            }
        } finally {
            bridge.stop(0);
        }
    }

    @Test void invalidRequestEnvelopeRetainsAnIdentifiableId() throws Exception {
        var server = new McpServer(Path.of("missing-session"));
        for (String message : List.of(
                "{\"jsonrpc\":\"2.0\",\"id\":\"bad-method\",\"method\":null}",
                "{\"jsonrpc\":\"2.0\",\"id\":17}",
                "{\"jsonrpc\":\"1.0\",\"id\":\"wrong-version\",\"method\":\"ping\"}",
                "{\"jsonrpc\":2.0,\"id\":18.0,\"method\":\"ping\"}")) {
            JsonNode reply = server.process(message);
            assertEquals(-32600, reply.at("/error/code").asInt(), reply::toString);
            assertEquals(AutomationBridge.REQUEST_DOCUMENTS.readTree(message).path("id"), reply.path("id"));
        }
        JsonNode invalidId = server.process("{\"jsonrpc\":\"1.0\",\"id\":3.5,\"method\":\"ping\"}");
        assertEquals(-32600, invalidId.at("/error/code").asInt());
        assertTrue(invalidId.path("id").isNull());
        JsonNode unparsed = server.process("{\"jsonrpc\":\"2.0\",\"id\":\"incomplete\",\"method\":");
        assertEquals(-32700, unparsed.at("/error/code").asInt());
        assertTrue(unparsed.path("id").isNull());
    }

    @Test void pingRejectsNonObjectParametersWithoutChangingReadiness() throws Exception {
        var server = new McpServer(Path.of("missing-session"));
        int id = 10;
        for (String invalid : List.of("[]", "null", "1", "false", "\"text\"")) {
            JsonNode response = server.process(rpc(id, "ping", AutomationBridge.JSON.readTree(invalid)));
            assertEquals(id++, response.path("id").asInt());
            assertEquals(-32602, response.at("/error/code").asInt(), response::toString);
            assertFalse(response.has("result"));
        }

        JsonNode empty = AutomationBridge.JSON.createObjectNode();
        assertEquals(empty, server.process(rpc(id++, "ping", Map.of())).path("result"));
        assertEquals(empty, server.process(rpc(id++, "ping",
                Map.of("_meta", Map.of("progressToken", "probe")))).path("result"));
        assertEquals(-32002, server.process(rpc(id++, "tools/list", Map.of())).at("/error/code").asInt());

        initialize(server);
        JsonNode afterReady = server.process(rpc(id++, "ping", List.of()));
        assertEquals(-32602, afterReady.at("/error/code").asInt());
        assertEquals(empty, server.process(rpc(id++, "ping", Map.of())).path("result"));
        assertEquals(5, server.process(rpc(id, "tools/list", Map.of())).at("/result/tools").size());
    }

    @Test void requestIdsUseExactIntegerValues() {
        var server = new McpServer(Path.of("missing-session"));
        String ping = """
                {"jsonrpc":"2.0","id":%s,"method":"ping"}
                """;
        for (String id : List.of("1.0", "2e0", "-3.000", "9007199254740993.0")) {
            JsonNode reply = server.process(ping.formatted(id));
            assertTrue(reply.path("result").isObject(), reply::toString);
            assertTrue(reply.path("id").isNumber(), reply::toString);
            assertEquals(0, new BigDecimal(id).compareTo(reply.path("id").decimalValue()), id);
        }
        JsonNode stringId = server.process(ping.formatted("\"1.50\""));
        assertEquals("1.50", stringId.path("id").textValue());
        assertTrue(stringId.path("result").isObject());

        for (String id : List.of("4.5", "9007199254740993.0000000000000000001", "null", "true", "[]", "{}")) {
            JsonNode reply = server.process(ping.formatted(id));
            assertEquals(-32600, reply.at("/error/code").asInt(), reply::toString);
            assertTrue(reply.path("id").isNull(), reply::toString);
        }
    }

    @Test void theBridgeRemovesItsSessionWhenTheJvmExits(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("exit-session.json");
        Process child = javaFixture(BridgeExitProbe.class, session).redirectErrorStream(true).start();
        try {
            assertTrue(child.waitFor(15, TimeUnit.SECONDS), "The child JVM did not exit");
            assertEquals(0, child.exitValue(), () -> "The child JVM failed to create a session");
            assertFalse(Files.exists(session), "The exiting bridge left a stale session file");
        } finally {
            if (child.isAlive()) {
                child.destroyForcibly();
            }
            child.getInputStream().close();
        }
    }

    @Test void stdioReadsTheLocalBridgeWithoutUsingTheDefaultProxy(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        var owner = Executors.newSingleThreadScheduledExecutor();
        try (AutomationBridge bridge = new AutomationBridge(targetWithValue(12), session, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            Process child = javaFixture(RejectingProxyProbe.class, session)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try (var stdout = child.getInputStream()) {
                String messages = String.join("\n", rpc(1, "initialize", Map.of("protocolVersion", "2025-11-25")),
                        "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}",
                        rpc(2, "tools/call", Map.of("name", "engine_status")), "");
                try (var stdin = child.getOutputStream()) {
                    stdin.write(messages.getBytes(StandardCharsets.UTF_8));
                }
                assertTrue(child.waitFor(15, TimeUnit.SECONDS), "The MCP process did not exit");
                assertEquals(0, child.exitValue());
                var replies = new String(stdout.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
                assertEquals(2, replies.size());
                JsonNode result = AutomationBridge.JSON.readTree(replies.get(1)).path("result");
                assertFalse(result.path("isError").asBoolean(true), result::toString);
                assertEquals(12, result.at("/structuredContent/data/value").asInt(-1));
            } finally {
                if (child.isAlive()) {
                    child.destroyForcibly();
                }
            }
        } finally {
            owner.shutdownNow();
        }
    }

    private static ProcessBuilder javaFixture(Class<?> main, Path session) {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        if (!Files.isRegularFile(java)) {
            java = java.resolveSibling("java.exe");
        }
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        return new ProcessBuilder(java.toString(), "-cp", classpath, main.getName(), session.toString());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void failedDescriptorReplacementPreservesTheLiveSession(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        try (AutomationBridge live = new AutomationBridge(targetWithValue(12), session, 0)) {
            String original = Files.readString(session);
            try (FileChannel ignored = FileChannel.open(session, StandardOpenOption.READ,
                    ExtendedOpenOption.NOSHARE_DELETE)) {
                assertThrows(IOException.class, () -> {
                    try (AutomationBridge unexpected = new AutomationBridge(targetWithValue(34), session, 0)) {
                        // Close a bridge even when an incorrect implementation allows the replacement.
                    }
                });
                assertEquals(original, Files.readString(session));
            }
            assertLiveValue(live, session, 12);
        }
        assertFalse(Files.exists(session));
        try (var remaining = Files.list(directory)) {
            assertTrue(remaining.noneMatch(file -> file.getFileName().toString().endsWith(".tmp")));
        }
    }

    @Test void olderBridgeCloseKeepsReplacementDiscoverable(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        try (AutomationBridge original = new AutomationBridge(targetWithValue(12), session, 0);
             AutomationBridge replacement = new AutomationBridge(targetWithValue(34),
                     directory.resolve(".").resolve(session.getFileName()), 0)) {
            original.close();
            assertLiveValue(replacement, session, 34);
        }
        assertFalse(Files.exists(session));
    }

    @Test void interruptedCloserRemovesItsDescriptorAndKeepsInterrupt(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        var closer = Executors.newSingleThreadExecutor();
        try (AutomationBridge bridge = new AutomationBridge(targetWithValue(12), session, 0)) {
            assertLiveValue(bridge, session, 12);
            var interrupted = closer.submit(() -> {
                Thread.currentThread().interrupt();
                bridge.close();
                return Thread.currentThread().isInterrupted();
            });
            boolean interruptPreserved = interrupted.get(5, TimeUnit.SECONDS);
            assertFalse(Files.exists(session), "Interrupt must not leave a closed session published");
            assertTrue(interruptPreserved, "Closing the bridge must preserve the interrupt flag");
        } finally {
            closer.shutdownNow();
        }
    }

    @Test void interruptedStartupReturnsBeforeTheSessionDirectoryIsUnlocked(@TempDir Path directory)
            throws Exception {
        Path session = directory.resolve("session.json");
        Path other = directory.resolve("other-session.json");
        try (var live = new AutomationBridge(targetWithValue(12), session, 0)) {
            String original = Files.readString(session);
            Process holder = javaFixture(SessionDirectoryLockHolder.class, directory)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            var interrupter = Executors.newSingleThreadExecutor();
            try (var ready = holder.inputReader(); var release = holder.getOutputStream()) {
                var readyLine = interrupter.submit(ready::readLine);
                assertEquals("locked", readyLine.get(10, TimeUnit.SECONDS));
                var first = startupOnThread(session);
                awaitSessionLock(first.thread(), true);
                var second = startupOnThread(other);
                awaitSessionLock(second.thread(), false);

                interrupter.submit(second.thread()::interrupt).get(2, TimeUnit.SECONDS);
                assertTrue(second.interrupted().get(2, TimeUnit.SECONDS));
                interrupter.submit(first.thread()::interrupt).get(2, TimeUnit.SECONDS);
                assertTrue(first.interrupted().get(2, TimeUnit.SECONDS));
                assertTrue(holder.isAlive());
                assertEquals(original, Files.readString(session));
                assertFalse(Files.exists(other));

                release.write(1);
                release.flush();
                assertTrue(holder.waitFor(5, TimeUnit.SECONDS));
                assertEquals(0, holder.exitValue());
                try (var retry = new AutomationBridge(targetWithValue(34), session, 0)) {
                    assertLiveValue(retry, session, 34);
                }
                assertFalse(Files.exists(session));
            } finally {
                if (holder.isAlive()) holder.destroyForcibly();
                interrupter.shutdownNow();
            }
        }
    }

    private record Startup(Thread thread, FutureTask<Boolean> interrupted) { }

    private static Startup startupOnThread(Path session) {
        var attempt = new FutureTask<>(() -> {
            try (var bridge = new AutomationBridge(targetWithValue(0), session, 0)) {
                return false;
            } catch (FileLockInterruptionException expected) {
                return Thread.currentThread().isInterrupted();
            }
        });
        var thread = new Thread(attempt, "test-automation-startup");
        thread.setDaemon(true);
        thread.start();
        return new Startup(thread, attempt);
    }

    private static void awaitSessionLock(Thread thread, boolean fileWait) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            for (var frame : thread.getStackTrace()) {
                String type = frame.getClassName();
                String method = frame.getMethodName();
                if (fileWait && ("lockDirectoryFile".equals(method)
                        || ("sun.nio.ch.FileChannelImpl".equals(type) && "lock".equals(method)))) return;
                if (!fileWait && SessionDescriptor.class.getName().equals(type)
                        && "withDirectoryLock".equals(method)) return;
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
        }
        fail("Startup did not wait for the session directory lock");
    }

    public static final class SessionDirectoryLockHolder {
        public static void main(String[] args) throws IOException {
            Path lock = Path.of(args[0]).resolve(".cyan-potion-sessions.lock");
            try (var channel = FileChannel.open(lock, StandardOpenOption.WRITE); var ignored = channel.lock()) {
                System.out.println("locked");
                System.out.flush();
                System.in.read();
            }
        }
    }

    private static AutomationTarget targetWithValue(int value) {
        return new AutomationTarget() {
            @Override public JsonNode state() { return AutomationBridge.JSON.createObjectNode().put("value", value); }
            @Override public List<Command> commands() { return List.of(); }
            @Override public JsonNode execute(String name, JsonNode arguments) { throw new IllegalArgumentException(name); }
            @Override public byte[] screenshot() { return new byte[0]; }
        };
    }

    @Test void missingDescriptorReportsRecoveryBeforeAndAfterTheGameRuns(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("game").resolve("session.json");
        var caller = new McpServer(session);
        initialize(caller);
        var statusTool = Map.of("name", "engine_status");
        var commandTool = Map.of("name", "engine_command", "arguments", Map.of("name", "apply", "arguments", Map.of()));
        String missing = "Local engine session file does not exist: " + session
                + ". Start the game or select its current session file.";
        assertEquals(5, caller.process(rpc(2, "tools/list", Map.of())).at("/result/tools").size());
        assertToolError(caller.process(rpc(3, "tools/call", statusTool)).path("result"), missing);
        assertToolError(caller.process(rpc(4, "tools/call", commandTool)).path("result"), missing);
        assertFalse(Files.exists(session.getParent()));

        var owner = Executors.newSingleThreadScheduledExecutor();
        try (var bridge = new AutomationBridge(targetWithValue(34), session, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            JsonNode recovered = caller.process(rpc(5, "tools/call", statusTool)).path("result");
            assertFalse(recovered.path("isError").asBoolean(true), recovered::toString);
            assertEquals(34, recovered.at("/structuredContent/data/value").asInt(-1));
        } finally {
            owner.shutdownNow();
        }
        assertFalse(Files.exists(session));
        assertToolError(caller.process(rpc(6, "tools/call", statusTool)).path("result"), missing);
    }

    @Test void sessionFileMustContainOneCompleteObject(@TempDir Path directory) throws Exception {
        Path published = directory.resolve("published.json");
        Path selected = directory.resolve("selected.json");
        var caller = new McpServer(selected);
        initialize(caller);
        var statusTool = Map.of("name", "engine_status");
        int id = 2;
        String invalid = "Local engine session file must contain exactly one JSON object: " + selected
                + ". Start the game or select its current session file.";

        var owner = Executors.newSingleThreadScheduledExecutor();
        try (var bridge = new AutomationBridge(targetWithValue(34), published, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            String descriptor = Files.readString(published);
            for (String contents : List.of(" \n\t", "{", "null", "[]", descriptor + "\n{}")) {
                Files.writeString(selected, contents);
                JsonNode result = caller.process(rpc(id++, "tools/call", statusTool)).path("result");
                assertToolError(result, invalid);
                assertEquals(invalid, result.at("/content/0/text").asText());
            }

            Files.writeString(selected, descriptor + "\r\n\t ");
            JsonNode result = caller.process(rpc(id, "tools/call", statusTool)).path("result");
            assertFalse(result.path("isError").asBoolean(true), result::toString);
            assertEquals(34, result.at("/structuredContent/data/value").asInt(-1));
        } finally {
            owner.shutdownNow();
        }
    }

    @Test void staleDescriptorReportsConnectionFailureAndCanBeReplaced(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        String staleDescriptor;
        try (var original = new AutomationBridge(targetWithValue(12), session, 0)) {
            staleDescriptor = Files.readString(session);
        }
        Files.writeString(session, staleDescriptor);
        String token = AutomationBridge.JSON.readTree(staleDescriptor).path("token").textValue();

        var caller = new McpServer(session);
        initialize(caller);
        var statusTool = Map.of("name", "engine_status");
        JsonNode status = caller.process(rpc(2, "tools/call", statusTool)).path("result");
        JsonNode command = caller.process(rpc(3, "tools/call", Map.of("name", "engine_command",
                "arguments", Map.of("name", "apply", "arguments", Map.of())))).path("result");
        for (JsonNode failure : List.of(status, command)) {
            assertToolError(failure, "Cannot connect to the local engine using session file " + session);
            String message = failure.at("/content/0/text").textValue();
            assertTrue(message.contains("Start the game or select its current session file."), message);
            assertTrue(message.contains("java.net.ConnectException"), message);
            assertFalse(message.contains("Command outcome is unknown"), message);
            assertFalse(message.contains(token));
        }

        var owner = Executors.newSingleThreadScheduledExecutor();
        try (var replacement = new AutomationBridge(targetWithValue(34), session, 0)) {
            owner.scheduleAtFixedRate(replacement::drain, 0, 5, TimeUnit.MILLISECONDS);
            JsonNode recovered = caller.process(rpc(4, "tools/call", statusTool)).path("result");
            assertFalse(recovered.path("isError").asBoolean(true), recovered::toString);
            assertEquals(34, recovered.at("/structuredContent/data/value").asInt(-1));
        } finally {
            owner.shutdownNow();
        }
    }

    @Test void lostCommandResponseReportsUnknownOutcome(@TempDir Path directory) throws Exception {
        Path commandSession = directory.resolve("command.json");
        Path observerSession = directory.resolve("observer.json");
        var bridgeToClose = new AtomicReference<AutomationBridge>();
        AutomationTarget target = new AutomationTarget() {
            private int value;

            @Override public JsonNode state() {
                return AutomationBridge.JSON.createObjectNode().put("value", value);
            }

            @Override public List<Command> commands() {
                return List.of(new Command("apply", "Apply before closing the bridge",
                        AutomationBridge.JSON.createObjectNode().put("type", "object")));
            }

            @Override public JsonNode execute(String command, JsonNode arguments) {
                value++;
                bridgeToClose.get().close();
                return state();
            }

            @Override public byte[] screenshot() {
                return new byte[0];
            }
        };
        var owner = Executors.newSingleThreadScheduledExecutor();
        try (var closing = new AutomationBridge(target, commandSession, 0);
             var observer = new AutomationBridge(target, observerSession, 0)) {
            bridgeToClose.set(closing);
            owner.scheduleAtFixedRate(() -> {
                closing.drain();
                observer.drain();
            }, 0, 5, TimeUnit.MILLISECONDS);
            var caller = new McpServer(commandSession);
            initialize(caller);
            JsonNode result = caller.process(rpc(2, "tools/call", Map.of("name", "engine_command",
                    "arguments", Map.of("name", "apply", "arguments", Map.of())))).path("result");
            assertTrue(result.path("isError").asBoolean(), result::toString);
            String message = result.at("/content/0/text").asText();
            assertTrue(message.contains("Command outcome is unknown"), message);
            assertTrue(message.contains("engine_status or engine_events"), message);

            var readOnly = new McpServer(observerSession);
            initialize(readOnly);
            JsonNode status = readOnly.process(rpc(3, "tools/call", Map.of("name", "engine_status")));
            assertEquals(1, status.at("/result/structuredContent/data/value").asInt(-1));
        } finally {
            owner.shutdownNow();
        }
    }

    @Test void interruptedToolCallKeepsInterrupt(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        var statusEntered = new CountDownLatch(1);
        var allowStatus = new CountDownLatch(1);
        AutomationTarget target = new AutomationTarget() {
            @Override public JsonNode state() {
                statusEntered.countDown();
                try {
                    if (!allowStatus.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Test did not release the status query");
                    }
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(failure);
                }
                return AutomationBridge.JSON.createObjectNode().put("value", 12);
            }

            @Override public List<Command> commands() { return List.of(); }
            @Override public JsonNode execute(String name, JsonNode arguments) { throw new IllegalArgumentException(name); }
            @Override public byte[] screenshot() { return new byte[0]; }
        };
        var owner = Executors.newSingleThreadScheduledExecutor();
        try (AutomationBridge bridge = new AutomationBridge(target, session, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            var server = new McpServer(session);
            initialize(server);
            String status = rpc(2, "tools/call", Map.of("name", "engine_status"));
            var request = new FutureTask<>(() -> {
                JsonNode result = server.process(status).path("result");
                assertTrue(result.path("isError").asBoolean(), result::toString);
                return Thread.currentThread().isInterrupted();
            });
            Thread caller = new Thread(request, "test-mcp-status-caller");
            caller.setDaemon(true);
            caller.start();
            try {
                assertTrue(statusEntered.await(5, TimeUnit.SECONDS), "Status request must reach the bridge");
                caller.interrupt();
                assertTrue(request.get(5, TimeUnit.SECONDS), "The tool error must preserve the calling thread's interrupt");
            } finally {
                allowStatus.countDown();
            }
            JsonNode result = server.process(status).path("result");
            assertFalse(result.path("isError").asBoolean(), result::toString);
            assertEquals(12, result.at("/structuredContent/data/value").asInt(-1));
        } finally {
            owner.shutdownNow();
        }
    }

    private static void assertLiveValue(AutomationBridge bridge, Path session, int value) throws Exception {
        var owner = Executors.newSingleThreadScheduledExecutor();
        try {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            McpServer server = new McpServer(session);
            initialize(server);
            JsonNode result = server.process(rpc(2, "tools/call", Map.of("name", "engine_status"))).path("result");
            assertFalse(result.path("isError").asBoolean(), result::toString);
            assertEquals(value, result.path("structuredContent").path("data").path("value").asInt());
        } finally {
            owner.shutdownNow();
        }
    }

    public static final class BridgeExitProbe {
        public static void main(String[] args) throws Exception {
            Path session = Path.of(args[0]);
            new AutomationBridge(targetWithValue(0), session, 0);
            if (!Files.isRegularFile(session)) {
                throw new IllegalStateException("The bridge did not publish a session");
            }
            System.exit(0);
        }
    }

    public static final class RejectingProxyProbe {
        public static void main(String[] args) throws Exception {
            var defaultProxy = new ProxySelector() {
                @Override public List<Proxy> select(URI uri) {
                    throw new IllegalStateException("Unexpected use of default proxy");
                }

                @Override public void connectFailed(URI uri, SocketAddress address, IOException failure) {
                }
            };
            ProxySelector.setDefault(defaultProxy);
            McpServer.main(args);
            if (ProxySelector.getDefault() != defaultProxy) {
                throw new IllegalStateException("MCP changed the JVM default proxy selector");
            }
        }
    }

    @Test void rejectsInvalidEventCursorsBeforeConnecting() throws Exception {
        McpServer server = new McpServer(Path.of("missing-session"));
        initialize(server);
        for (Object cursor : List.of(-1, -0.5, 1.5, "1", new BigDecimal("9007199254740993.01"),
                new BigDecimal("9223372036854775808.0"))) {
            JsonNode result = readEvents(server, cursor);
            assertTrue(result.path("isError").asBoolean());
            assertTrue(result.path("content").get(0).path("text").asText()
                    .contains("after must be a nonnegative integer"), cursor::toString);
        }
    }

    private static JsonNode readEvents(McpServer server, Object cursor) throws Exception {
        return server.process(rpc(5, "tools/call", Map.of("name", "engine_events", "arguments",
                Map.of("after", cursor)))).path("result");
    }

    @Test void eventStreamIdentityChangesWithTheBridge(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        String metadata = "com.xenoamess.cyan-potion/eventStreamId";
        var mcp = new McpServer(session);
        initialize(mcp);
        var owner = Executors.newSingleThreadScheduledExecutor();
        try {
            String firstId;
            try (var first = new AutomationBridge(targetWithValue(1), session, 0)) {
                owner.scheduleAtFixedRate(first::drain, 0, 5, TimeUnit.MILLISECONDS);
                JsonNode before = readEvents(mcp, 0);
                assertEquals("[]", before.at("/content/0/text").asText());
                firstId = before.path("_meta").path(metadata).asText();
                assertFalse(firstId.isBlank(), before::toString);
                owner.submit(() -> first.record("first", AutomationBridge.JSON.createObjectNode(), null))
                        .get(5, TimeUnit.SECONDS);
                JsonNode recorded = readEvents(mcp, 0);
                assertEquals("first", recorded.at("/structuredContent/data/0/command").asText());
                assertEquals(firstId, recorded.path("_meta").path(metadata).asText());
            }

            try (var replacement = new AutomationBridge(targetWithValue(2), session, 0)) {
                owner.scheduleAtFixedRate(replacement::drain, 0, 5, TimeUnit.MILLISECONDS);
                owner.submit(() -> replacement.record("replacement", AutomationBridge.JSON.createObjectNode(), null))
                        .get(5, TimeUnit.SECONDS);
                JsonNode oldCursor = readEvents(mcp, 1);
                assertEquals("[]", oldCursor.at("/content/0/text").asText());
                String replacementId = oldCursor.path("_meta").path(metadata).asText();
                assertFalse(replacementId.isBlank(), oldCursor::toString);
                assertNotEquals(firstId, replacementId);
                JsonNode recovered = readEvents(mcp, 0);
                assertEquals(replacementId, recovered.path("_meta").path(metadata).asText());
                assertEquals("replacement", recovered.at("/structuredContent/data/0/command").asText());
                assertEquals(recovered.at("/structuredContent/data"),
                        AutomationBridge.JSON.readTree(recovered.at("/content/0/text").asText()));
            }
        } finally {
            owner.shutdownNow();
        }
    }

    @Test void eventReadsRemainAvailableWithoutAnIdentityHeader(@TempDir Path directory) throws Exception {
        HttpServer legacy = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            legacy.createContext("/automation", exchange -> {
                try (exchange) {
                    exchange.getRequestBody().readAllBytes();
                    byte[] body = "[]".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                }
            });
            legacy.start();
            Path session = directory.resolve("legacy-session.json");
            AutomationBridge.JSON.writeValue(session.toFile(), Map.of("url",
                    "http://127.0.0.1:" + legacy.getAddress().getPort() + "/automation", "token", "test"));
            var mcp = new McpServer(session);
            initialize(mcp);

            JsonNode result = readEvents(mcp, 0);
            assertEquals(AutomationBridge.JSON.createArrayNode(), result.at("/structuredContent/data"));
            assertEquals("[]", result.at("/content/0/text").asText());
            assertFalse(result.has("_meta"));
        } finally {
            legacy.stop(0);
        }
    }

    @Test void validatesLegacyJsonScreenshotsAndRecoversOnTheSameConnection(@TempDir Path directory) throws Exception {
        var png = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", png));
        byte[] damaged = png.toByteArray();
        damaged[damaged.length - 1] ^= 1;
        var frame = Map.of("presentationFrame", 32L, "gameStep", 12L);
        byte[] legacyReply = AutomationBridge.JSON.writeValueAsBytes(Map.of(
                "mimeType", "image/png", "data", png.toByteArray(), "frame", frame));
        var replyBody = new AtomicReference<>(legacyReply);
        var accept = new AtomicReference<String>();
        HttpServer legacy = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            legacy.createContext("/automation", exchange -> {
                try (exchange) {
                    exchange.getRequestBody().readAllBytes();
                    accept.set(exchange.getRequestHeaders().getFirst("Accept"));
                    exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
                    byte[] reply = replyBody.get();
                    exchange.sendResponseHeaders(200, reply.length);
                    exchange.getResponseBody().write(reply);
                }
            });
            legacy.start();
            Path session = directory.resolve("legacy-session.json");
            AutomationBridge.JSON.writeValue(session.toFile(), Map.of("url",
                    "http://127.0.0.1:" + legacy.getAddress().getPort() + "/automation", "token", "test"));
            var mcp = new McpServer(session);
            initialize(mcp);
            var request = Map.of("name", "engine_screenshot");
            int id = 2;
            for (Map<String, ?> invalid : List.<Map<String, ?>>of(Map.of(), Map.of("data", 7),
                    Map.of("data", ""), Map.of("data", "invalid-base64"), Map.of("data", "aGVsbG8="),
                    Map.of("data", damaged))) {
                replyBody.set(AutomationBridge.JSON.writeValueAsBytes(invalid));
                assertToolError(mcp.process(rpc(id++, "tools/call", request)).path("result"),
                        "Engine response did not contain a complete PNG image");
            }
            byte[] trailing = Arrays.copyOf(legacyReply, legacyReply.length + 2);
            trailing[legacyReply.length] = '{';
            trailing[legacyReply.length + 1] = '}';
            replyBody.set(trailing);
            assertToolError(mcp.process(rpc(id++, "tools/call", request)).path("result"),
                    "Engine response did not contain a complete PNG image");
            replyBody.set(legacyReply);
            JsonNode result = mcp.process(rpc(id, "tools/call", request)).path("result");
            assertEquals("image/png", accept.get());
            assertArrayEquals(png.toByteArray(), result.at("/content/0/data").binaryValue());
            assertEquals(32, result.path("_meta").path("com.xenoamess.cyan-potion/frame").path("presentationFrame").asLong());
            assertEquals(12, result.path("_meta").path("com.xenoamess.cyan-potion/frame").path("gameStep").asLong());
        } finally {
            legacy.stop(0);
        }
    }

    @Test void stalledCommandAndPngBodiesReleaseStdioAfterTheirDeadlines(@TempDir Path directory) throws Exception {
        var startedBodies = new CountDownLatch(2);
        var releaseBodies = new CountDownLatch(1);
        var handlers = Executors.newFixedThreadPool(3);
        var stdio = Executors.newSingleThreadExecutor();
        var encoded = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", encoded));
        byte[] png = encoded.toByteArray();
        byte[] result = "{\"saved\":true}".getBytes(StandardCharsets.UTF_8);
        HttpServer bridge = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            bridge.setExecutor(handlers);
            bridge.createContext("/automation", exchange -> {
                try (exchange) {
                    String operation = AutomationBridge.JSON.readTree(exchange.getRequestBody()).path("operation").asText();
                    if (operation.equals("status")) {
                        exchange.sendResponseHeaders(200, result.length);
                        exchange.getResponseBody().write(result);
                        return;
                    }
                    boolean screenshot = operation.equals("screenshot");
                    byte[] body = screenshot ? png : result;
                    if (screenshot) {
                        exchange.getResponseHeaders().set("Content-Type", "image/png");
                    }
                    exchange.sendResponseHeaders(200, body.length);
                    var output = exchange.getResponseBody();
                    output.write(body[0]);
                    output.flush();
                    startedBodies.countDown();
                    if (releaseBodies.await(15, TimeUnit.SECONDS)) {
                        output.write(body, 1, body.length - 1);
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
            bridge.start();
            Path session = directory.resolve("session.json");
            AutomationBridge.JSON.writeValue(session.toFile(), Map.of("url",
                    "http://127.0.0.1:" + bridge.getAddress().getPort() + "/automation", "token", "test"));
            Duration deadline = Duration.ofSeconds(2);
            var server = new McpServer(session, deadline, deadline);
            initialize(server);
            String status = rpc(4, "tools/call", Map.of("name", "engine_status"));
            assertTrue(server.process(status).at("/result/structuredContent/data/saved").asBoolean());
            String command = rpc(2, "tools/call", Map.of("name", "engine_command",
                    "arguments", Map.of("name", "save", "arguments", Map.of())));
            String capture = rpc(3, "tools/call", Map.of("name", "engine_screenshot"));

            var response = stdio.submit(() -> {
                var bytes = new ByteArrayOutputStream();
                try (var output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
                    server.runUtf8(new StringReader(command + "\n" + capture + "\n" + status + "\n"), output);
                }
                return bytes.toString(StandardCharsets.UTF_8).lines().toList();
            });
            assertTrue(startedBodies.await(8, TimeUnit.SECONDS), "Both HTTP responses must start sending their bodies");
            var replies = response.get(8, TimeUnit.SECONDS);
            assertEquals(3, replies.size());
            assertToolError(AutomationBridge.JSON.readTree(replies.get(0)).path("result"), "Command outcome is unknown");
            assertToolError(AutomationBridge.JSON.readTree(replies.get(1)).path("result"), "Timed out waiting for the engine screenshot");
            assertTrue(AutomationBridge.JSON.readTree(replies.get(2)).at("/result/structuredContent/data/saved").asBoolean());
        } finally {
            releaseBodies.countDown();
            bridge.stop(0);
            handlers.shutdownNow();
            stdio.shutdownNow();
        }
    }

    @Test void stdioStopsProcessingBufferedCommandsAfterAnOutputFailure(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        AutomationTarget target = new AutomationTarget() {
            private int value;

            @Override public JsonNode state() {
                return AutomationBridge.JSON.createObjectNode().put("value", value);
            }

            @Override public List<Command> commands() {
                var schema = AutomationBridge.JSON.createObjectNode().put("type", "object");
                return List.of(new Command("increment", "Increment counter", schema));
            }

            @Override public JsonNode execute(String name, JsonNode arguments) {
                value++;
                return state();
            }

            @Override public byte[] screenshot() {
                return new byte[0];
            }
        };
        var owner = Executors.newSingleThreadScheduledExecutor();
        try (AutomationBridge bridge = new AutomationBridge(target, session, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            var disconnected = new McpServer(session);
            initialize(disconnected);
            String status = rpc(2, "tools/call", Map.of("name", "engine_status"));
            String command = rpc(3, "tools/call", Map.of("name", "engine_command", "arguments",
                    Map.of("name", "increment", "arguments", Map.of())));
            var brokenPipe = new OutputStream() {
                @Override public void write(int value) throws IOException {
                    throw new IOException("stdio output disconnected");
                }
            };
            try (var stream = new PrintStream(brokenPipe, true, StandardCharsets.UTF_8);
                 var output = new PrintWriter(stream, true, StandardCharsets.UTF_8)) {
                disconnected.run(new BufferedReader(new StringReader(status + "\n" + command)), output);
                assertTrue(output.checkError());
            }

            var direct = new McpServer(session);
            initialize(direct);
            try (var output = new PrintStream(brokenPipe, true, StandardCharsets.UTF_8)) {
                direct.runUtf8(new BufferedReader(new StringReader(status + "\n" + command + "\n")), output);
                assertTrue(output.checkError());
            }

            var inspector = new McpServer(session);
            initialize(inspector);
            assertEquals(0, inspector.process(status).at("/result/structuredContent/data/value").asInt(-1));
            JsonNode history = readEvents(inspector, 0).at("/structuredContent/data");
            assertTrue(history.isArray());
            assertTrue(history.isEmpty());
        } finally {
            owner.shutdownNow();
        }
    }

    @Test void nullCommandResultsAreSuccessfulAndRecorded(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        AutomationTarget target = new AutomationTarget() {
            private int value;

            @Override public JsonNode state() {
                return AutomationBridge.JSON.createObjectNode().put("value", value);
            }

            @Override public List<Command> commands() {
                return List.of(new Command("increment", "Increment without a result",
                        AutomationBridge.JSON.createObjectNode().put("type", "object")));
            }

            @Override public JsonNode execute(String name, JsonNode arguments) {
                value++;
                return null;
            }

            @Override public byte[] screenshot() {
                return new byte[0];
            }
        };
        var owner = Executors.newSingleThreadScheduledExecutor();
        try (AutomationBridge bridge = new AutomationBridge(target, session, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            var server = new McpServer(session);
            initialize(server);
            JsonNode response = server.process(rpc(2, "tools/call", Map.of("name", "engine_command",
                    "arguments", Map.of("name", "increment", "arguments", Map.of())))).path("result");
            assertFalse(response.path("isError").asBoolean(true), response::toString);
            assertTrue(response.at("/structuredContent/data").isNull());
            assertEquals("null", response.at("/content/0/text").asText());
            assertEquals(1, server.process(rpc(3, "tools/call", Map.of("name", "engine_status")))
                    .at("/result/structuredContent/data/value").asInt(-1));

            owner.submit(() -> bridge.record("local-input", AutomationBridge.JSON.createObjectNode(), null))
                    .get(5, TimeUnit.SECONDS);
            JsonNode history = readEvents(server, 0).at("/structuredContent/data");
            assertEquals(2, history.size());
            assertEquals("increment", history.at("/0/command").asText());
            assertTrue(history.at("/0/result").isNull());
            assertEquals("local-input", history.at("/1/command").asText());
            assertTrue(history.at("/1/result").isNull());
        } finally {
            owner.shutdownNow();
        }
    }

    @Test void commandHistoryCapturesParametersBeforeTheGameNormalizesThem(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        String statusLabel = "已选中𠮷";
        AutomationTarget target = new AutomationTarget() {
            private int position;
            private BigDecimal appliedDistance = BigDecimal.ZERO;
            private String appliedLabel = "";

            @Override public JsonNode state() {
                return AutomationBridge.JSON.createObjectNode()
                        .put("position", position).put("distance", appliedDistance).put("label", appliedLabel);
            }

            @Override public List<Command> commands() {
                var schema = AutomationBridge.JSON.createObjectNode().put("type", "object");
                schema.putObject("properties").putObject("motion").put("type", "object");
                return List.of(new Command("advance", "Advance position", schema));
            }

            @Override public JsonNode execute(String name, JsonNode arguments) {
                var motion = (ObjectNode) arguments.path("motion");
                int applied = Math.min(motion.path("steps").asInt(), 5);
                motion.put("steps", applied);
                position += applied;
                appliedDistance = motion.path("distance").decimalValue();
                appliedLabel = motion.path("label").textValue();
                return state();
            }

            @Override public byte[] screenshot() {
                return new byte[0];
            }
        };
        var owner = Executors.newSingleThreadScheduledExecutor();
        try (AutomationBridge bridge = new AutomationBridge(target, session, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            var server = new McpServer(session);
            initialize(server);
            var distance = new BigDecimal("640.00000000000000000001");
            var motion = Map.of("steps", 7, "distance", distance, "label", statusLabel);
            var commandArguments = Map.of("name", "advance", "arguments", Map.of("motion", motion));
            JsonNode result = server.process(rpc(2, "tools/call",
                    Map.of("name", "engine_command", "arguments", commandArguments))).path("result");
            assertFalse(result.path("isError").asBoolean(), result::toString);
            JsonNode commandData = result.at("/structuredContent/data");
            assertEquals(5, commandData.path("position").asInt());
            assertEquals(distance, commandData.path("distance").decimalValue());
            assertTrue(result.at("/content/0/text").asText().contains(distance.toPlainString()));
            JsonNode status = server.process(rpc(3, "tools/call", Map.of("name", "engine_status"))).path("result");
            assertEquals(commandData, status.at("/structuredContent/data"));
            assertEquals(statusLabel, status.at("/structuredContent/data/label").asText());
            assertEquals(result.at("/content/0/text"), status.at("/content/0/text"));

            JsonNode history = readEvents(server, 0);
            JsonNode events = history.at("/structuredContent/data");
            assertEquals(1, events.size());
            assertEquals(7, events.get(0).at("/arguments/motion/steps").asInt());
            assertEquals(distance, events.get(0).at("/arguments/motion/distance").decimalValue());
            assertEquals(statusLabel, events.get(0).at("/arguments/motion/label").asText());
            String text = history.at("/content/0/text").asText();
            assertTrue(text.contains(distance.toPlainString()), text);
            assertEquals(AutomationBridge.JSON.writeValueAsString(events), text);
            assertEquals(commandData, events.get(0).path("result"));
            ((ObjectNode) events.get(0)).put("sequence", -1);
            assertEquals(1, readEvents(server, 0).at("/structuredContent/data/0/sequence").asInt());
        } finally {
            owner.shutdownNow();
        }
    }

    @Test void loopbackRequiresOneCompleteJsonRequestBeforeEnqueue(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        AutomationTarget target = new AutomationTarget() {
            private int value;

            @Override public JsonNode state() {
                return AutomationBridge.JSON.createObjectNode().put("value", value);
            }

            @Override public List<Command> commands() {
                return List.of(new Command("increment", "Increment counter",
                        AutomationBridge.JSON.createObjectNode().put("type", "object")));
            }

            @Override public JsonNode execute(String name, JsonNode arguments) {
                value++;
                return state();
            }

            @Override public byte[] screenshot() {
                return new byte[0];
            }
        };
        var owner = Executors.newSingleThreadScheduledExecutor();
        try (AutomationBridge bridge = new AutomationBridge(target, session, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            var request = loopbackRequest(session);
            var client = HttpClient.newHttpClient();
            String command = "{\"operation\":\"command\",\"name\":\"increment\",\"arguments\":{}}";
            for (String suffix : List.of(" {}", " incomplete")) {
                var response = postLoopback(client, request, command + suffix);
                assertEquals(400, response.statusCode());
            }
            var mcp = new McpServer(session);
            initialize(mcp);
            JsonNode before = mcp.process(rpc(2, "tools/call", Map.of("name", "engine_status")));
            assertEquals(0, before.at("/result/structuredContent/data/value").asInt(-1));
            JsonNode noEvents = readEvents(mcp, 0).at("/structuredContent/data");
            assertTrue(noEvents.isArray());
            assertTrue(noEvents.isEmpty());

            var response = postLoopback(client, request, command + " \r\n\t");
            assertEquals(200, response.statusCode());
            JsonNode after = mcp.process(rpc(3, "tools/call", Map.of("name", "engine_status")));
            assertEquals(1, after.at("/result/structuredContent/data/value").asInt(-1));
            JsonNode events = mcp.process(rpc(4, "tools/call", Map.of("name", "engine_events")))
                    .at("/result/structuredContent/data");
            assertEquals(1, events.size());
            assertEquals("increment", events.get(0).path("command").asText());
        } finally {
            owner.shutdownNow();
        }
    }

    @Test void loopbackEventCursorUsesExactNonnegativeIntegers(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        var owner = Executors.newSingleThreadScheduledExecutor();
        try (AutomationBridge bridge = new AutomationBridge(targetWithValue(12), session, 0)) {
            owner.submit(() -> {
                JsonNode value = AutomationBridge.JSON.createObjectNode();
                bridge.record("first", value, value);
                bridge.record("second", value, value);
            }).get(5, TimeUnit.SECONDS);
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            var request = loopbackRequest(session);
            var client = HttpClient.newHttpClient();
            String eventsWithCursor = """
                    {"operation":"events","after":%s}
                    """;

            for (String cursor : List.of("1.5", "-1", "\"1\"", "null", "9223372036854775808",
                    "1.00000000000000000001")) {
                var invalid = postLoopback(client, request, eventsWithCursor.formatted(cursor));
                assertEquals(400, invalid.statusCode(), cursor);
                assertTrue(AutomationBridge.JSON.readTree(invalid.body()).path("error").asText()
                        .contains("after must be a nonnegative integer"), invalid::body);
            }

            var all = postLoopback(client, request, "{\"operation\":\"events\"}");
            assertEquals(200, all.statusCode(), all::body);
            JsonNode events = AutomationBridge.JSON.readTree(all.body());
            assertEquals(2, events.size());
            assertEquals(1, events.at("/0/sequence").asInt(-1));
            assertEquals(2, events.at("/1/sequence").asInt(-1));

            var afterOne = postLoopback(client, request, eventsWithCursor.formatted("1.0"));
            assertEquals(200, afterOne.statusCode(), afterOne::body);
            JsonNode afterOneEvents = AutomationBridge.JSON.readTree(afterOne.body());
            assertEquals(1, afterOneEvents.size());
            assertEquals(2, afterOneEvents.at("/0/sequence").asInt(-1));

            var afterMax = postLoopback(client, request, eventsWithCursor.formatted(Long.MAX_VALUE));
            assertEquals(200, afterMax.statusCode(), afterMax::body);
            assertEquals(AutomationBridge.JSON.createArrayNode(), AutomationBridge.JSON.readTree(afterMax.body()));
        } finally {
            owner.shutdownNow();
        }
    }

    @Test void concurrentLocalRecordsKeepTheRecentEventSequenceIntact(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        var owner = Executors.newSingleThreadScheduledExecutor();
        int producerCount = 6;
        int recordsPerProducer = 120;
        var producers = Executors.newFixedThreadPool(producerCount);
        try (var bridge = new AutomationBridge(targetWithValue(12), session, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            var mcp = new McpServer(session);
            initialize(mcp);
            var eventTool = Map.of("name", "engine_events");
            assertEquals(AutomationBridge.JSON.createArrayNode(), mcp.process(rpc(2, "tools/call", eventTool))
                    .at("/result/structuredContent/data"));

            var start = new CyclicBarrier(producerCount + 1);
            List<Future<?>> jobs = new ArrayList<>();
            for (int producer = 0; producer < producerCount; producer++) {
                int producerId = producer;
                jobs.add(producers.submit(() -> {
                    var arguments = AutomationBridge.JSON.createObjectNode().put("producer", producerId);
                    start.await(10, TimeUnit.SECONDS);
                    for (int index = 0; index < recordsPerProducer; index++) {
                        bridge.record("local-input", arguments, null);
                    }
                    return null;
                }));
            }
            start.await(10, TimeUnit.SECONDS);
            JsonNode overlapping = mcp.process(rpc(3, "tools/call", eventTool)).path("result");
            assertFalse(overlapping.path("isError").asBoolean(true), overlapping::toString);
            JsonNode partial = overlapping.at("/structuredContent/data");
            assertTrue(partial.isArray() && partial.size() <= 256);
            for (int index = 1; index < partial.size(); index++) {
                assertEquals(partial.get(index - 1).path("sequence").longValue() + 1,
                        partial.get(index).path("sequence").longValue());
            }
            for (Future<?> job : jobs) {
                job.get(10, TimeUnit.SECONDS);
            }

            JsonNode recent = mcp.process(rpc(4, "tools/call", eventTool)).at("/result/structuredContent/data");
            assertEquals(256, recent.size());
            long first = (long) producerCount * recordsPerProducer - recent.size() + 1;
            for (int index = 0; index < recent.size(); index++) {
                assertEquals(first + index, recent.get(index).path("sequence").longValue());
                assertEquals("local-input", recent.get(index).path("command").textValue());
            }
        } finally {
            producers.shutdownNow();
            owner.shutdownNow();
        }
    }

    private static HttpRequest.Builder loopbackRequest(Path session) throws IOException {
        JsonNode descriptor = AutomationBridge.JSON.readTree(session.toFile());
        return HttpRequest.newBuilder(URI.create(descriptor.path("url").asText()))
                .header("Authorization", "Bearer " + descriptor.path("token").asText())
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(5));
    }

    private static HttpResponse<String> postLoopback(HttpClient client, HttpRequest.Builder request, String body)
            throws IOException, InterruptedException {
        return client.send(request.POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test void commandsTravelThroughLoopbackAndOwnerQueue(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        var encoded = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", encoded));
        byte[] png = encoded.toByteArray();
        var capture = new AtomicReference<>(png);
        AutomationTarget target = new AutomationTarget() {
            private int value;
            public JsonNode state() { return AutomationBridge.JSON.valueToTree(Map.of("value", value)); }
            public List<Command> commands() { return List.of(new Command("increment", "Increment counter", AutomationBridge.JSON.createObjectNode().put("type", "object"))); }
            public JsonNode execute(String name, JsonNode arguments) { value++; return state(); }
            public byte[] screenshot() { return capture.get(); }
        };
        var owner = Executors.newSingleThreadScheduledExecutor();
        try (AutomationBridge bridge = new AutomationBridge(target, session, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            McpServer server = new McpServer(session);
            initialize(server);
            var extraCommandArgument = Map.of("name", "increment", "arguments", Map.of(), "repetitions", 2);
            JsonNode rejectedCommand = server.process(rpc(10, "tools/call",
                    Map.of("name", "engine_command", "arguments", extraCommandArgument))).path("result");
            assertToolError(rejectedCommand, "repetitions");

            JsonNode result = server.process(rpc(2, "tools/call", Map.of("name", "engine_command", "arguments", Map.of("name", "increment", "arguments", Map.of()))));
            assertFalse(result.path("result").path("isError").asBoolean());
            assertEquals(1, result.path("result").path("structuredContent").path("data").path("value").asInt());
            assertEquals(1, server.process(rpc(3, "tools/call", Map.of("name", "engine_events"))).path("result").path("structuredContent").path("data").size());
            JsonNode rejectedCursor = server.process(rpc(11, "tools/call",
                    Map.of("name", "engine_events", "arguments", Map.of("cursor", 1)))).path("result");
            assertToolError(rejectedCursor, "cursor");
            owner.submit(() -> {
                var snapshot = AutomationBridge.JSON.createObjectNode().put("value", 3);
                for (int i = 0; i < 256; i++) {
                    bridge.record("sample", snapshot, snapshot);
                }
                snapshot.put("value", 99);
            }).get(5, TimeUnit.SECONDS);
            JsonNode fullHistory = readEvents(server, 0).path("structuredContent").path("data");
            assertEquals(256, fullHistory.size());
            assertEquals(2, fullHistory.get(0).path("sequence").asInt());
            JsonNode lastEvent = readEvents(server, new BigDecimal("256.0")).path("structuredContent").path("data");
            assertEquals(1, lastEvent.size());
            assertEquals(257, lastEvent.get(0).path("sequence").asInt());
            assertEquals(3, lastEvent.get(0).path("result").path("value").asInt());
            assertEquals(fullHistory.get(255), lastEvent.get(0));
            JsonNode lastTwo = readEvents(server, 255).at("/structuredContent/data");
            assertEquals(2, lastTwo.size());
            assertEquals(fullHistory.get(254), lastTwo.get(0));
            assertEquals(lastEvent.get(0), lastTwo.get(1));
            JsonNode caughtUp = readEvents(server, 257);
            assertEquals(AutomationBridge.JSON.createArrayNode(), caughtUp.at("/structuredContent/data"));
            assertEquals("[]", caughtUp.at("/content/0/text").textValue());
            JsonNode exhausted = readEvents(server, Long.MAX_VALUE).path("structuredContent").path("data");
            assertTrue(exhausted.isArray());
            assertEquals(0, exhausted.size());
            owner.submit(() -> bridge.record("next", AutomationBridge.JSON.createObjectNode(), null))
                    .get(5, TimeUnit.SECONDS);
            JsonNode next = readEvents(server, 257);
            assertEquals(caughtUp.path("_meta"), next.path("_meta"));
            assertEquals(1, next.at("/structuredContent/data").size());
            assertEquals(258, next.at("/structuredContent/data/0/sequence").asInt(-1));
            assertEquals(fullHistory.get(255), lastEvent.get(0));
            assertEquals(257, lastEvent.get(0).path("sequence").asInt());
            JsonNode image = server.process(rpc(4, "tools/call", Map.of("name", "engine_screenshot")))
                    .path("result").path("content").get(0);
            assertEquals("image", image.path("type").asText());
            assertEquals("image/png", image.path("mimeType").asText());
            assertEquals(Base64.getEncoder().encodeToString(png), image.path("data").textValue());

            var http = HttpClient.newHttpClient();
            var timing = postLoopback(http, loopbackRequest(session), "{\"operation\":\"screenshot\"}");
            assertEquals(200, timing.statusCode());
            assertEquals(timing.body().getBytes(StandardCharsets.UTF_8).length,
                    timing.headers().firstValueAsLong("Content-Length").orElseThrow());
            var json = AutomationBridge.JSON.readTree(timing.body());
            assertEquals("image/png", json.path("mimeType").asText());
            assertArrayEquals(png, json.path("data").binaryValue());
            assertFalse(json.has("frame"));
            assertTrue(timing.headers().firstValueAsLong(AutomationBridge.PNG_ENCODING_HEADER).orElseThrow() >= 0);
            var status = postLoopback(http, loopbackRequest(session), "{\"operation\":\"status\"}");
            assertTrue(status.headers().firstValue(AutomationBridge.PNG_ENCODING_HEADER).isEmpty());
            var raw = http.send(loopbackRequest(session).header("Accept", "image/png")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"operation\":\"screenshot\"}")).build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, raw.statusCode());
            assertEquals("image/png", raw.headers().firstValue("Content-Type").orElseThrow());
            assertEquals(png.length, raw.headers().firstValueAsLong("Content-Length").orElseThrow());
            assertArrayEquals(png, raw.body());
            assertTrue(raw.headers().firstValue(AutomationBridge.PRESENTATION_FRAME_HEADER).isEmpty());

            var detailed = new BufferedImage(640, 640, BufferedImage.TYPE_INT_RGB);
            int[] pixels = ((DataBufferInt) detailed.getRaster().getDataBuffer()).getData();
            var random = new Random(42);
            for (int i = 0; i < pixels.length; i++) {
                pixels[i] = random.nextInt();
            }
            encoded.reset();
            assertTrue(ImageIO.write(detailed, "png", encoded));
            byte[] largePng = encoded.toByteArray();
            assertTrue(largePng.length > 1_000_000);
            capture.set(largePng);
            JsonNode largeImage = server.process(rpc(5, "tools/call", Map.of("name", "engine_screenshot")))
                    .path("result").at("/content/0");
            assertEquals("image/png", largeImage.path("mimeType").asText());
            assertArrayEquals(largePng, largeImage.path("data").binaryValue());
            var largeJson = postLoopback(http, loopbackRequest(session), "{\"operation\":\"screenshot\"}");
            assertEquals(200, largeJson.statusCode());
            assertEquals(largeJson.body().getBytes(StandardCharsets.UTF_8).length,
                    largeJson.headers().firstValueAsLong("Content-Length").orElseThrow());
            assertArrayEquals(largePng, AutomationBridge.JSON.readTree(largeJson.body()).path("data").binaryValue());

            byte[] wrongFirstChunk = png.clone();
            wrongFirstChunk[13] = 'X';
            byte[] missingEndChunk = Arrays.copyOf(png, png.length - 12);
            byte[] wrongEndCrc = png.clone();
            wrongEndCrc[wrongEndCrc.length - 1] ^= 1;
            int requestId = 20;
            for (byte[] invalid : List.of(new byte[0], new byte[64], Arrays.copyOf(png, 32),
                    wrongFirstChunk, missingEndChunk, wrongEndCrc)) {
                capture.set(invalid);
                JsonNode failedCapture = server.process(rpc(requestId++, "tools/call", Map.of("name", "engine_screenshot")))
                        .path("result");
                assertToolError(failedCapture, "Screenshot encoder did not produce a PNG image");
            }
            JsonNode credentials = AutomationBridge.JSON.readTree(session.toFile());
            var response = java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(credentials.path("url").asText()))
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{}" )).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(401, response.statusCode());
            bridge.close();
            assertFalse(Files.exists(session));
            assertDoesNotThrow(bridge::close);
        } finally { owner.shutdownNow(); }
    }

    @Test void commandRunsWhileSameFrameScreenshotsShareEncoding(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        var drawAllowed = new CountDownLatch(1);
        var encodingStarted = new CountDownLatch(1);
        var allowEncoding = new CountDownLatch(1);
        var preparations = new AtomicInteger();
        var encodings = new AtomicInteger();
        var captureThread = new AtomicReference<Thread>();
        var encodeThread = new AtomicReference<Thread>();
        var commandThread = new AtomicReference<Thread>();
        int originalColor = 0xff123456;
        int updatedColor = 0xff285eac;
        AutomationTarget target = new AutomationTarget() {
            private int color = originalColor;

            @Override public JsonNode state() {
                return AutomationBridge.JSON.createObjectNode().put("color", color);
            }

            @Override public List<Command> commands() {
                return List.of(new Command("recolor", "Recolor frame", AutomationBridge.JSON.createObjectNode().put("type", "object")));
            }

            @Override public JsonNode execute(String command, JsonNode arguments) {
                commandThread.set(Thread.currentThread());
                color = updatedColor;
                return state();
            }

            @Override public byte[] screenshot() {
                throw new UnsupportedOperationException("Bridge must use the prepared screenshot");
            }

            @Override public PreparedScreenshot prepareScreenshot() {
                captureThread.set(Thread.currentThread());
                preparations.incrementAndGet();
                var frame = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
                frame.setRGB(0, 0, color);
                return () -> {
                    encodeThread.set(Thread.currentThread());
                    encodings.incrementAndGet();
                    encodingStarted.countDown();
                    allowEncoding.await();
                    var png = new ByteArrayOutputStream();
                    ImageIO.write(frame, "png", png);
                    return png.toByteArray();
                };
            }
        };

        var owner = Executors.newSingleThreadScheduledExecutor();
        var callers = Executors.newFixedThreadPool(3);
        try (AutomationBridge bridge = new AutomationBridge(target, session, 0)) {
            owner.scheduleAtFixedRate(() -> {
                if (drawAllowed.getCount() == 0 && bridge.drainBeforeDraw()) bridge.drainAfterDraw(42, 7);
            }, 0, 5, TimeUnit.MILLISECONDS);
            var screenshotClient = new McpServer(session);
            var secondScreenshotClient = new McpServer(session);
            var commandClient = new McpServer(session);
            initialize(screenshotClient);
            initialize(secondScreenshotClient);
            initialize(commandClient);
            String capture = rpc(2, "tools/call", Map.of("name", "engine_screenshot"));
            var screenshot = callers.submit(() -> screenshotClient.process(capture));
            var secondScreenshot = callers.submit(() -> secondScreenshotClient.process(capture));
            try {
                awaitQueuedJobs(bridge, 2);
                drawAllowed.countDown();
                assertTrue(encodingStarted.await(5, TimeUnit.SECONDS));
                assertToolError(commandClient.process(capture).path("result"), "Screenshot capacity reached");
                var command = callers.submit(() -> commandClient.process(rpc(2, "tools/call", Map.of("name", "engine_command",
                        "arguments", Map.of("name", "recolor", "arguments", Map.of())))));
                JsonNode commandResult = command.get(5, TimeUnit.SECONDS).path("result");
                assertFalse(commandResult.path("isError").asBoolean());
                assertEquals(updatedColor, commandResult.path("structuredContent").path("data").path("color").asInt());
                assertSame(captureThread.get(), commandThread.get());
                assertNotSame(captureThread.get(), encodeThread.get());
                assertFalse(screenshot.isDone());
            } finally {
                allowEncoding.countDown();
            }
            JsonNode result = screenshot.get(5, TimeUnit.SECONDS).path("result");
            assertEquals(result, secondScreenshot.get(5, TimeUnit.SECONDS).path("result"));
            assertEquals(1, preparations.get());
            assertEquals(1, encodings.get());
            JsonNode frame = result.path("_meta").path("com.xenoamess.cyan-potion/frame");
            assertEquals(42, frame.path("presentationFrame").asLong());
            assertEquals(7, frame.path("gameStep").asLong());
            JsonNode image = result.path("content").get(0);
            assertEquals("image", image.path("type").asText());
            assertEquals("image/png", image.path("mimeType").asText());
            byte[] bytes = Base64.getDecoder().decode(image.path("data").asText());
            assertEquals(originalColor, ImageIO.read(new ByteArrayInputStream(bytes)).getRGB(0, 0));

            var legacy = postLoopback(HttpClient.newHttpClient(), loopbackRequest(session),
                    "{\"operation\":\"screenshot\"}");
            assertEquals(200, legacy.statusCode());
            assertEquals(legacy.body().getBytes(StandardCharsets.UTF_8).length,
                    legacy.headers().firstValueAsLong("Content-Length").orElseThrow());
            var legacyImage = AutomationBridge.JSON.readTree(legacy.body());
            var legacyFrame = legacyImage.path("frame");
            assertEquals(AutomationBridge.JSON.readTree(frame.toString()), legacyFrame);
            assertEquals(updatedColor, ImageIO.read(new ByteArrayInputStream(
                    legacyImage.path("data").binaryValue())).getRGB(0, 0));
            var output = new StringWriter();
            screenshotClient.run(new BufferedReader(new StringReader(capture)), new PrintWriter(output));
            var stdioResult = AutomationBridge.JSON.readTree(output.toString()).path("result");
            assertEquals(legacyFrame, stdioResult.path("_meta").path("com.xenoamess.cyan-potion/frame"));
            assertEquals(updatedColor, ImageIO.read(new ByteArrayInputStream(
                    stdioResult.at("/content/0/data").binaryValue())).getRGB(0, 0));
        } finally {
            owner.shutdownNow();
            callers.shutdownNow();
        }
    }

    @Test void sharedScreenshotFailureIsLimitedToItsFrame(@TempDir Path directory) throws Exception {
        assertSharedScreenshotFailureIsLimitedToItsFrame(directory, null);
    }

    @Test void sharedScreenshotPreparationFailureIsLimitedToItsFrame(@TempDir Path directory) throws Exception {
        assertSharedScreenshotFailureIsLimitedToItsFrame(directory, new IOException("Frame preparation failed"));
    }

    @Test void interruptedScreenshotPreparationIsSharedWithinItsFrame(@TempDir Path directory) throws Exception {
        assertSharedScreenshotFailureIsLimitedToItsFrame(directory,
                new InterruptedException("Frame preparation interrupted"));
    }

    private static void assertSharedScreenshotFailureIsLimitedToItsFrame(Path directory, Exception preparationFailure)
            throws Exception {
        var bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", bytes));
        byte[] png = bytes.toByteArray();
        var preparations = new AtomicInteger();
        var encodings = new AtomicInteger();
        String failureMessage = preparationFailure == null ? "Frame encoding failed" : preparationFailure.getMessage();
        var target = new AutomationTarget() {
            @Override public JsonNode state() { return null; }
            @Override public List<Command> commands() { return List.of(); }
            @Override public JsonNode execute(String command, JsonNode arguments) { return null; }
            @Override public byte[] screenshot() { throw new UnsupportedOperationException(); }
            @Override public PreparedScreenshot prepareScreenshot() throws Exception {
                if (preparations.incrementAndGet() == 1 && preparationFailure != null) throw preparationFailure;
                return () -> {
                    if (encodings.incrementAndGet() == 1 && preparationFailure == null) {
                        throw new IOException(failureMessage);
                    }
                    return png;
                };
            }
        };
        Path session = directory.resolve("session.json");
        var callers = Executors.newFixedThreadPool(2);
        try (var bridge = new AutomationBridge(target, session, 0)) {
            var first = new McpServer(session);
            var second = new McpServer(session);
            initialize(first);
            initialize(second);
            String capture = rpc(2, "tools/call", Map.of("name", "engine_screenshot"));
            var left = callers.submit(() -> first.process(capture).path("result"));
            awaitQueuedJobs(bridge, 1);
            var right = callers.submit(() -> second.process(capture).path("result"));
            awaitQueuedJobs(bridge, 2);
            assertTrue(bridge.drainBeforeDraw());
            boolean interrupted;
            try {
                bridge.drainAfterDraw(5, 4);
            } finally {
                interrupted = Thread.interrupted();
            }
            assertEquals(preparationFailure instanceof InterruptedException, interrupted);
            JsonNode failed = left.get(5, TimeUnit.SECONDS);
            assertToolError(failed, failureMessage);
            assertEquals(failed, right.get(5, TimeUnit.SECONDS));
            assertEquals(1, preparations.get());
            int failedEncodings = preparationFailure == null ? 1 : 0;
            assertEquals(failedEncodings, encodings.get());

            var next = callers.submit(() -> first.process(capture).path("result"));
            awaitQueuedJobs(bridge, 1);
            bridge.drainAfterDraw(6, 4);
            JsonNode recovered = next.get(5, TimeUnit.SECONDS);
            assertArrayEquals(png, recovered.at("/content/0/data").binaryValue());
            assertEquals(6, recovered.path("_meta").path("com.xenoamess.cyan-potion/frame").path("presentationFrame").asLong());
            assertEquals(2, preparations.get());
            assertEquals(failedEncodings + 1, encodings.get());

            var unnumberedFirst = callers.submit(() -> first.process(capture).path("result"));
            var unnumberedSecond = callers.submit(() -> second.process(capture).path("result"));
            awaitQueuedJobs(bridge, 2);
            bridge.drain();
            for (var unnumbered : List.of(unnumberedFirst, unnumberedSecond)) {
                JsonNode image = unnumbered.get(5, TimeUnit.SECONDS);
                assertArrayEquals(png, image.at("/content/0/data").binaryValue());
                assertFalse(image.has("_meta"));
            }
            assertEquals(4, preparations.get());
            assertEquals(failedEncodings + 3, encodings.get());
        } finally {
            callers.shutdownNow();
        }
    }

    private static void awaitQueuedJobs(AutomationBridge bridge, int count) throws ReflectiveOperationException {
        // The test owns the frame clock and waits for HTTP admission before it draws a frame.
        var field = AutomationBridge.class.getDeclaredField("jobs");
        field.setAccessible(true);
        Queue<?> queue = (Queue<?>) field.get(bridge);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (true) {
            synchronized (bridge) {
                int size = queue.size();
                if (size >= count || System.nanoTime() >= deadline) {
                    assertEquals(count, size, "HTTP requests did not enter the frame queue");
                    return;
                }
            }
            LockSupport.parkNanos(100_000);
        }
    }

    @Test void expiredScreenshotsCannotStartWhileHttpCancellationWaits(@TempDir Path directory) throws Exception {
        assertAll(
                () -> assertExpiredScreenshotSkipped(directory.resolve("headless.json"), false, AutomationBridge::drain),
                () -> assertExpiredScreenshotSkipped(directory.resolve("before-draw.json"), false,
                        bridge -> assertFalse(bridge.drainBeforeDraw(), "Expired request prompted a draw")),
                () -> assertExpiredScreenshotSkipped(directory.resolve("after-draw.json"), true,
                        bridge -> bridge.drainAfterDraw(42, 7)));
    }

    private static void assertExpiredScreenshotSkipped(Path session, boolean assignedDraw,
                                                        Consumer<AutomationBridge> drain) throws Exception {
        var encoded = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", encoded));
        byte[] png = encoded.toByteArray();
        var captures = new AtomicInteger();
        var target = new AutomationTarget() {
            public JsonNode state() { return null; }
            public List<Command> commands() { return List.of(); }
            public JsonNode execute(String name, JsonNode arguments) { return null; }
            public byte[] screenshot() {
                captures.incrementAndGet();
                return png;
            }
        };
        var caller = Executors.newSingleThreadExecutor();
        try (var bridge = new AutomationBridge(target, session, 0, Duration.ofSeconds(2))) {
            var client = HttpClient.newHttpClient();
            var request = caller.submit(() -> requestScreenshot(client, session));
            awaitQueuedJobs(bridge, 1);
            if (assignedDraw) assertTrue(bridge.drainBeforeDraw());
            synchronized (bridge) {
                // Let the game thread reach the queue after the HTTP deadline but before timeout cleanup can enter.
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (!screenshotTimeoutIsWaitingForMonitor()) {
                    assertTrue(System.nanoTime() < deadline, "HTTP worker did not reach timeout cancellation");
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
                }
                drain.accept(bridge);
                assertEquals(0, captures.get(), "Capture started after its deadline");
            }
            var expired = request.get(5, TimeUnit.SECONDS);
            assertEquals(504, expired.statusCode());
            assertTrue(expired.body().contains(assignedDraw
                    ? "waiting for frame-end capture" : "before the game thread started capture"));

            var retry = caller.submit(() -> requestScreenshot(client, session));
            awaitQueuedJobs(bridge, 1);
            bridge.drain();
            var recovered = retry.get(5, TimeUnit.SECONDS);
            assertEquals(200, recovered.statusCode());
            assertArrayEquals(png, AutomationBridge.JSON.readTree(recovered.body()).path("data").binaryValue());
            assertEquals(1, captures.get());
        } finally {
            caller.shutdownNow();
        }
    }

    private static boolean screenshotTimeoutIsWaitingForMonitor() {
        return Thread.getAllStackTraces().entrySet().stream().anyMatch(entry ->
                entry.getKey().getState() == Thread.State.BLOCKED
                        && Arrays.stream(entry.getValue()).anyMatch(frame ->
                                frame.getClassName().equals(AutomationBridge.class.getName())
                                        && frame.getMethodName().equals("screenshotTimeout")));
    }

    @Test void screenshotTimeoutDistinguishesQueueingFromAnAssignedDraw(@TempDir Path directory) throws Exception {
        var encoded = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", encoded));
        byte[] png = encoded.toByteArray();
        var captures = new AtomicInteger();
        var target = new AutomationTarget() {
            public JsonNode state() { return null; }
            public List<Command> commands() { return List.of(); }
            public JsonNode execute(String name, JsonNode arguments) { return null; }
            public byte[] screenshot() {
                captures.incrementAndGet();
                return png;
            }
        };
        Path session = directory.resolve("session.json");
        var callers = Executors.newFixedThreadPool(3);
        try (var bridge = new AutomationBridge(target, session, 0, Duration.ofSeconds(2))) {
            var first = new McpServer(session);
            var second = new McpServer(session);
            var stateReader = new McpServer(session);
            initialize(first);
            initialize(second);
            initialize(stateReader);
            String screenshot = rpc(2, "tools/call", Map.of("name", "engine_screenshot"));

            var queued = callers.submit(() -> first.process(screenshot).path("result"));
            awaitQueuedJobs(bridge, 1);
            assertToolError(queued.get(5, TimeUnit.SECONDS), "before the game thread started capture");
            assertFalse(bridge.drainBeforeDraw());

            var left = callers.submit(() -> first.process(screenshot).path("result"));
            awaitQueuedJobs(bridge, 1);
            assertTrue(bridge.drainBeforeDraw());
            var right = callers.submit(() -> second.process(screenshot).path("result"));
            awaitQueuedJobs(bridge, 2);
            String drawTimeout = "waiting for frame-end capture after the game thread began drawing";
            assertToolError(left.get(5, TimeUnit.SECONDS), drawTimeout);
            assertToolError(right.get(5, TimeUnit.SECONDS), drawTimeout);
            bridge.drainAfterDraw(42, 7);
            assertEquals(0, captures.get());

            var retry = callers.submit(() -> first.process(screenshot).path("result"));
            awaitQueuedJobs(bridge, 1);
            assertTrue(bridge.drainBeforeDraw());
            bridge.drainAfterDraw(43, 8);
            JsonNode recovered = retry.get(5, TimeUnit.SECONDS);
            assertArrayEquals(png, recovered.at("/content/0/data").binaryValue());
            JsonNode frame = recovered.at("/_meta/com.xenoamess.cyan-potion~1frame");
            assertEquals(43, frame.path("presentationFrame").asLong());
            assertEquals(8, frame.path("gameStep").asLong());
            assertEquals(1, captures.get());

            var current = callers.submit(() -> first.process(screenshot).path("result"));
            awaitQueuedJobs(bridge, 1);
            assertTrue(bridge.drainBeforeDraw());
            var status = callers.submit(() -> stateReader.process(rpc(3, "tools/call",
                    Map.of("name", "engine_status"))).path("result"));
            awaitQueuedJobs(bridge, 2);
            var behindStatus = callers.submit(() -> second.process(screenshot).path("result"));
            awaitQueuedJobs(bridge, 3);
            bridge.drainAfterDraw(44, 9);
            assertArrayEquals(png, current.get(5, TimeUnit.SECONDS).at("/content/0/data").binaryValue());
            assertFalse(status.isDone());
            assertToolError(behindStatus.get(5, TimeUnit.SECONDS), "before the game thread started capture");
            bridge.drain();
            assertFalse(status.get(5, TimeUnit.SECONDS).path("isError").asBoolean());
            assertEquals(2, captures.get());
        } finally {
            callers.shutdownNow();
        }
    }

    @Test void sharedScreenshotTimeoutReportsInProgressPreparation(@TempDir Path directory) throws Exception {
        var target = new BlockingScreenshotTarget();
        Path session = directory.resolve("session.json");
        var callers = Executors.newFixedThreadPool(2);
        var renderer = Executors.newSingleThreadExecutor();
        try (var bridge = new AutomationBridge(target, session, 0, Duration.ofSeconds(2))) {
            var client = HttpClient.newHttpClient();
            var first = callers.submit(() -> requestScreenshot(client, session));
            awaitQueuedJobs(bridge, 1);
            var draw = renderer.submit(() -> {
                assertTrue(bridge.drainBeforeDraw());
                bridge.drainAfterDraw(42, 7);
            });
            try {
                assertTrue(target.preparationStarted.await(5, TimeUnit.SECONDS));
                var second = callers.submit(() -> requestScreenshot(client, session));
                awaitQueuedJobs(bridge, 1);
                var left = first.get(5, TimeUnit.SECONDS);
                var right = second.get(5, TimeUnit.SECONDS);
                assertEquals(504, left.statusCode());
                assertEquals(504, right.statusCode());
                assertTrue(left.body().contains("game thread prepared the frame"), left.body());
                assertTrue(right.body().contains("game thread prepared the shared frame"), right.body());
            } finally {
                target.allowPreparation.countDown();
            }
            draw.get(5, TimeUnit.SECONDS);
            assertEquals(1, target.preparations.get());

            var retry = callers.submit(() -> requestScreenshot(client, session));
            awaitQueuedJobs(bridge, 1);
            bridge.drainAfterDraw(43, 8);
            var recovered = retry.get(5, TimeUnit.SECONDS);
            assertEquals(200, recovered.statusCode());
            assertEquals(43, AutomationBridge.JSON.readTree(recovered.body()).at("/frame/presentationFrame").asLong());
            assertEquals(2, target.preparations.get());
        } finally {
            renderer.shutdownNow();
            callers.shutdownNow();
        }
    }

    @Test void sharedScreenshotTimingIncludesPreparationAfterAdmission(@TempDir Path directory) throws Exception {
        var target = new BlockingScreenshotTarget();
        Path session = directory.resolve("session.json");
        var callers = Executors.newFixedThreadPool(2);
        var renderer = Executors.newSingleThreadExecutor();
        try (var bridge = new AutomationBridge(target, session, 0)) {
            var client = HttpClient.newHttpClient();
            var first = callers.submit(() -> requestScreenshot(client, session));
            awaitQueuedJobs(bridge, 1);
            var draw = renderer.submit(() -> bridge.drainAfterDraw(42, 7));
            Future<HttpResponse<String>> second;
            long observedSharedWait;
            try {
                assertTrue(target.preparationStarted.await(5, TimeUnit.SECONDS));
                second = callers.submit(() -> requestScreenshot(client, session));
                awaitQueuedJobs(bridge, 1);
                long waiting = System.nanoTime();
                TimeUnit.MILLISECONDS.sleep(100);
                observedSharedWait = System.nanoTime() - waiting;
            } finally {
                target.allowPreparation.countDown();
            }
            draw.get(5, TimeUnit.SECONDS);
            var left = first.get(5, TimeUnit.SECONDS);
            var right = second.get(5, TimeUnit.SECONDS);
            assertEquals(200, left.statusCode());
            assertEquals(200, right.statusCode());
            assertEquals(left.body(), right.body());
            long queued = right.headers().firstValueAsLong("Cyan-Potion-Queue-Nanos").orElseThrow();
            long preparation = right.headers().firstValueAsLong("Cyan-Potion-Execution-Nanos").orElseThrow();
            assertAll(() -> assertEquals(0, queued),
                    () -> assertTrue(preparation >= observedSharedWait,
                            () -> "Preparation " + preparation + " ns missed an observed wait of " + observedSharedWait + " ns"));
            assertEquals(1, target.preparations.get());
        } finally {
            renderer.shutdownNow();
            callers.shutdownNow();
        }
    }

    private static HttpResponse<String> requestScreenshot(HttpClient client, Path session)
            throws IOException, InterruptedException {
        return postLoopback(client, loopbackRequest(session), "{\"operation\":\"screenshot\"}");
    }

    private static final class BlockingScreenshotTarget implements AutomationTarget {
        private final CountDownLatch preparationStarted = new CountDownLatch(1);
        private final CountDownLatch allowPreparation = new CountDownLatch(1);
        private final AtomicInteger preparations = new AtomicInteger();
        private final byte[] png;

        private BlockingScreenshotTarget() throws IOException {
            var encoded = new ByteArrayOutputStream();
            assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", encoded));
            png = encoded.toByteArray();
        }

        @Override public JsonNode state() { return null; }
        @Override public List<Command> commands() { return List.of(); }
        @Override public JsonNode execute(String name, JsonNode arguments) { return null; }
        @Override public byte[] screenshot() { throw new UnsupportedOperationException(); }

        @Override public PreparedScreenshot prepareScreenshot() throws InterruptedException {
            if (preparations.incrementAndGet() == 1) {
                preparationStarted.countDown();
                allowPreparation.await();
            }
            return () -> png;
        }
    }

    @Test void captureInterruptionRemainsVisibleToTheFrameOwner(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        var entered = new CountDownLatch(1);
        var pending = new CountDownLatch(1);
        AutomationTarget target = new AutomationTarget() {
            public JsonNode state() { return null; }
            public List<Command> commands() { return List.of(); }
            public JsonNode execute(String name, JsonNode arguments) { return null; }
            public byte[] screenshot() { throw new UnsupportedOperationException(); }

            @Override public PreparedScreenshot prepareScreenshot() throws InterruptedException {
                entered.countDown();
                pending.await();
                throw new AssertionError("The capture must be interrupted");
            }
        };
        var caller = Executors.newSingleThreadExecutor();
        try (var bridge = new AutomationBridge(target, session, 0)) {
            var stopped = new FutureTask<>(() -> {
                while (entered.getCount() != 0 && !Thread.currentThread().isInterrupted()) {
                    bridge.drain();
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
                }
                return Thread.currentThread().isInterrupted();
            });
            var owner = new Thread(stopped, "interrupted-frame-owner");
            owner.setDaemon(true);
            var client = new McpServer(session);
            initialize(client);
            owner.start();
            try {
                var capture = caller.submit(() -> client.process(rpc(2, "tools/call",
                        Map.of("name", "engine_screenshot"))).path("result"));
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                owner.interrupt();
                assertToolError(capture.get(5, TimeUnit.SECONDS), "InterruptedException");
                assertTrue(stopped.get(5, TimeUnit.SECONDS), "The bridge must preserve the owner's interrupt");
            } finally {
                owner.interrupt();
                owner.join(5_000);
            }
        } finally {
            caller.shutdownNow();
        }
    }

    @Test void timeoutDistinguishesStartedAndQueuedCommands(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        var enteredCommand = new CountDownLatch(1);
        var allowCompletion = new CountDownLatch(1);
        AutomationTarget target = new AutomationTarget() {
            private int value;

            @Override public JsonNode state() {
                return AutomationBridge.JSON.createObjectNode().put("value", value);
            }

            @Override public List<Command> commands() {
                return List.of(new Command("increment", "Increment counter",
                        AutomationBridge.JSON.createObjectNode().put("type", "object")));
            }

            @Override public JsonNode execute(String name, JsonNode arguments) {
                enteredCommand.countDown();
                try {
                    if (!allowCompletion.await(20, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Test did not release the running command");
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Running command was interrupted", interrupted);
                }
                value++;
                return state();
            }

            @Override public byte[] screenshot() {
                return new byte[0];
            }
        };
        var owner = Executors.newSingleThreadScheduledExecutor();
        var callers = Executors.newFixedThreadPool(2);
        try (AutomationBridge bridge = new AutomationBridge(target, session, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            var startedClient = new McpServer(session);
            var queuedClient = new McpServer(session);
            initialize(startedClient);
            initialize(queuedClient);
            String prefix = "com.xenoamess.cyan-potion/";
            JsonNode metadata = readEvents(startedClient, 0).path("_meta");
            String stream = metadata.path(prefix + "eventStreamId").asText();
            assertEquals(1, metadata.path(prefix + "nextRequestSequence").asLong());
            var requestId = Map.of("streamId", stream, "sequence", 1);
            String increment = rpc(2, "tools/call", Map.of("name", "engine_command", "arguments",
                    Map.of("name", "increment", "arguments", Map.of(), "requestId", requestId)));
            var started = callers.submit(() -> startedClient.process(increment).path("result"));
            try {
                assertTrue(enteredCommand.await(5, TimeUnit.SECONDS));
                var queued = callers.submit(() -> queuedClient.process(increment).path("result"));
                assertToolError(started.get(14, TimeUnit.SECONDS), "already started");
                assertToolError(queued.get(14, TimeUnit.SECONDS), "removed from the queue");
            } finally {
                allowCompletion.countDown();
            }
            JsonNode status = queuedClient.process(rpc(3, "tools/call", Map.of("name", "engine_status")))
                    .path("result").path("structuredContent").path("data");
            assertEquals(1, status.path("value").asInt());
            JsonNode retry = queuedClient.process(increment).path("result");
            assertFalse(retry.path("isError").asBoolean());
            assertEquals(1, retry.at("/structuredContent/data/value").asInt());
            String conflicting = rpc(2, "tools/call", Map.of("name", "engine_command", "arguments",
                    Map.of("name", "increment", "arguments", Map.of("other", true), "requestId", requestId)));
            assertToolError(queuedClient.process(conflicting).path("result"), "different operation");
            String stale = rpc(2, "tools/call", Map.of("name", "engine_command", "arguments",
                    Map.of("name", "increment", "arguments", Map.of(),
                            "requestId", Map.of("streamId", "old-session", "sequence", 2))));
            assertToolError(queuedClient.process(stale).path("result"), "different engine session");
            JsonNode history = readEvents(queuedClient, 0).path("structuredContent").path("data");
            assertEquals(1, history.size());
            assertEquals("increment", history.get(0).path("command").asText());
            assertEquals(1, history.get(0).path("result").path("value").asInt());
            assertEquals(1, history.get(0).path("requestId").path("sequence").asLong());
            for (int index = 0; index < 256; index++) {
                bridge.record("local", AutomationBridge.JSON.createObjectNode(), null);
            }
            JsonNode truncated = readEvents(queuedClient, 0).path("_meta");
            assertEquals(2, truncated.path(prefix + "firstRetainedEvent").asLong());
            assertEquals(2, truncated.path(prefix + "nextRequestSequence").asLong());
            assertEquals(1, queuedClient.process(increment).at("/result/structuredContent/data/value").asInt());
        } finally {
            owner.shutdownNow();
            callers.shutdownNow();
        }
    }

    private static void assertToolError(JsonNode result, String message) {
        assertTrue(result.path("isError").asBoolean(), result::toString);
        assertTrue(result.path("content").get(0).path("text").asText().contains(message), result::toString);
    }

    @Test void keepsStatusSnapshotWhileLaterCommandMutatesTheGame(@TempDir Path directory) throws Exception {
        assertResponseSnapshot(directory, false);
    }

    @Test void keepsCommandResponseConsistentWithItsEvent(@TempDir Path directory) throws Exception {
        assertResponseSnapshot(directory, true);
    }

    private static void assertResponseSnapshot(Path directory, boolean commandResponse) throws Exception {
        Path session = directory.resolve("session.json");
        var gate = new ResponseEncodingGate();
        var current = AutomationBridge.JSON.createObjectNode().putPOJO("gate", gate);
        var position = current.putObject("position").put("x", 1);
        AutomationTarget target = new AutomationTarget() {
            @Override public JsonNode state() {
                return current;
            }

            @Override public List<Command> commands() {
                var schema = AutomationBridge.JSON.createObjectNode().put("type", "object");
                return List.of(new Command("sample", "Sample position", schema),
                        new Command("advance", "Advance position", schema));
            }

            @Override public JsonNode execute(String name, JsonNode arguments) {
                if ("sample".equals(name)) {
                    return current;
                }
                position.put("x", 2);
                return AutomationBridge.JSON.createObjectNode().put("x", 2);
            }

            @Override public byte[] screenshot() {
                return new byte[0];
            }
        };
        var owner = Executors.newSingleThreadScheduledExecutor();
        var caller = Executors.newSingleThreadExecutor();
        try (AutomationBridge bridge = new AutomationBridge(target, session, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            var first = new McpServer(session);
            var next = new McpServer(session);
            initialize(first);
            initialize(next);
            String status = rpc(2, "tools/call", Map.of("name", "engine_status"));
            String sample = rpc(2, "tools/call", Map.of("name", "engine_command", "arguments",
                    Map.of("name", "sample", "arguments", Map.of())));
            var pending = caller.submit(() -> first.process(commandResponse ? sample : status).path("result"));
            try {
                assertTrue(gate.started.await(5, TimeUnit.SECONDS), "First response did not reach its encoder");
                JsonNode moved = next.process(rpc(2, "tools/call", Map.of("name", "engine_command", "arguments",
                        Map.of("name", "advance", "arguments", Map.of())))).path("result");
                assertFalse(moved.path("isError").asBoolean(), moved::toString);
                assertEquals(2, moved.at("/structuredContent/data/x").asInt());
                assertFalse(pending.isDone());
            } finally {
                gate.release.countDown();
            }

            JsonNode original = pending.get(5, TimeUnit.SECONDS);
            assertFalse(original.path("isError").asBoolean(), original::toString);
            assertEquals(1, original.at("/structuredContent/data/position/x").asInt());
            JsonNode latest = next.process(rpc(3, "tools/call", Map.of("name", "engine_status"))).path("result");
            assertEquals(2, latest.at("/structuredContent/data/position/x").asInt());
            JsonNode history = readEvents(next, 0).path("structuredContent").path("data");
            assertEquals(commandResponse ? 2 : 1, history.size());
            if (commandResponse) {
                assertEquals("sample", history.get(0).path("command").asText());
                assertEquals(original.at("/structuredContent/data"), history.get(0).path("result"));
            }
        } finally {
            owner.shutdownNow();
            caller.shutdownNow();
        }
    }

    public static final class ResponseEncodingGate {
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);

        @JsonValue
        public boolean encode() throws InterruptedException {
            started.countDown();
            if (!release.await(8, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Test did not release the response encoder");
            }
            return true;
        }
    }
}
