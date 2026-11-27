package com.xenoamess.cyan_potion.demo.physics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ParticleWorld2D.ParticleState;
import com.xenoamess.cyan_potion.mcp.AutomationBridge;
import com.xenoamess.cyan_potion.mcp.McpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.xenoamess.cyan_potion.mcp.AutomationBridge.JSON;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhysicsDemoSessionTest {
    private final PhysicsDemoSession session = new PhysicsDemoSession(() -> {
        throw new IOException("No framebuffer in this rule test");
    });

    @Test
    void reportsOrderedContactsWithinBatchAndReplaysAfterReset() {
        JsonNode original = session.state();
        assertEquals(0, original.path("tick").longValue());
        assertEquals(1.0 / 60, original.path("stepSeconds").doubleValue());
        assertEquals(140, ball(original).path("y").doubleValue());

        JsonNode falling = session.execute("step", ticks(25));
        assertEquals(25, falling.path("tick").longValue());
        assertEquals(194.1666667, ball(falling).path("y").doubleValue(), 1e-6);
        assertTrue(falling.path("contacts").isEmpty());

        JsonNode resting = session.execute("step", ticks(95));
        assertEquals(120, resting.path("tick").longValue());
        assertEquals(460, ball(resting).path("y").doubleValue(), 0.01);
        assertEquals(0, ball(resting).path("velocityY").doubleValue(), 0.01);
        JsonNode contacts = resting.path("contacts");
        assertEquals(3, contacts.size());
        assertContact(contacts.get(0), 42, "BEGIN", 2, true);
        assertContact(contacts.get(1), 53, "END", 2, true);
        assertContact(contacts.get(2), 62, "BEGIN", 3, false);
        assertEquals(resting, session.state());

        assertEquals(original, session.execute("reset", JSON.createObjectNode()));
        assertEquals(resting, session.execute("step", ticks(120)));
    }

    @Test
    void reportsOnlyTheContactChangesFromTheLatestBatch() {
        JsonNode entered = session.execute("step", ticks(42));
        assertEquals(1, entered.path("contacts").size());
        assertContact(entered.at("/contacts/0"), 42, "BEGIN", 2, true);

        JsonNode continuing = session.execute("step", ticks(1));
        assertEquals(43, continuing.path("tick").asLong());
        assertTrue(continuing.path("contacts").isEmpty());
        assertEquals(continuing, session.state());

        JsonNode left = session.execute("step", ticks(10));
        assertEquals(1, left.path("contacts").size());
        assertContact(left.at("/contacts/0"), 53, "END", 2, true);
        assertContact(entered.at("/contacts/0"), 42, "BEGIN", 2, true);
    }

    @Test
    void ropeSharesTheClockKeepsItsAnchorAndRespectsThePeg() {
        JsonNode original = session.state();
        JsonNode startingNodes = original.at("/rope/nodes");
        assertEquals(9, startingNodes.size());
        assertTrue(startingNodes.get(0).path("pinned").asBoolean());
        assertFalse(startingNodes.get(8).path("pinned").asBoolean());

        JsonNode fallen = session.execute("step", ticks(25));
        JsonNode nodes = fallen.at("/rope/nodes");
        assertEquals(startingNodes.get(0), nodes.get(0));
        assertTrue(nodes.get(8).path("y").asDouble() > startingNodes.get(8).path("y").asDouble() + 20);

        for (int i = 0; i < 120; i++) {
            JsonNode state = session.execute("step", ticks(1));
            JsonNode peg = state.at("/rope/peg");
            for (JsonNode node : state.at("/rope/nodes")) {
                double distance = Math.hypot(node.path("x").asDouble() - peg.path("x").asDouble(),
                        node.path("y").asDouble() - peg.path("y").asDouble());
                assertTrue(distance >= peg.path("radius").asDouble() + node.path("radius").asDouble() - 1e-8);
            }
        }
        assertEquals(original, session.execute("reset", JSON.createObjectNode()));
    }

    @Test
    void ropeLayoutUsesCurrentSnapshotAndReusesSegmentStorage() {
        PhysicsDemoScene.RopeLayout layout = new PhysicsDemoScene.RopeLayout();
        float[] segments = layout.transforms(session.ropeNodes());
        float[] initial = segments.clone();
        assertRopeSegments(session.ropeNodes(), segments);
        assertSame(segments, layout.transforms(session.ropeNodes()));

        session.execute("step", ticks(25));
        assertSame(segments, layout.transforms(session.ropeNodes()));
        assertRopeSegments(session.ropeNodes(), segments);
        session.execute("step", ticks(95));
        assertSame(segments, layout.transforms(session.ropeNodes()));
        assertRopeSegments(session.ropeNodes(), segments);

        session.execute("reset", JSON.createObjectNode());
        assertSame(segments, layout.transforms(session.ropeNodes()));
        assertArrayEquals(initial, segments);
    }

    private static void assertRopeSegments(List<ParticleState> nodes, float[] segments) {
        assertEquals((nodes.size() - 1) * 4, segments.length);
        for (int i = 0; i < nodes.size() - 1; i++) {
            ParticleState start = nodes.get(i);
            ParticleState end = nodes.get(i + 1);
            double dx = end.x() - start.x();
            double dy = end.y() - start.y();
            int offset = i * 4;
            assertEquals((float) (start.x() + dx / 2), segments[offset]);
            assertEquals((float) (start.y() + dy / 2), segments[offset + 1]);
            assertEquals((float) Math.hypot(dx, dy), segments[offset + 2]);
            assertEquals((float) Math.atan2(-dy, dx), segments[offset + 3]);
        }
    }

    @Test
    void rejectsInvalidArgumentsWithoutChangingSnapshots() {
        var commands = session.commands();
        assertEquals(List.of("step", "reset"), commands.stream().map(command -> command.name()).toList());
        JsonNode schema = commands.get(0).inputSchema();
        assertFalse(schema.path("additionalProperties").booleanValue());
        assertEquals("ticks", schema.path("required").get(0).textValue());
        assertEquals(1, schema.at("/properties/ticks/minimum").intValue());
        assertEquals(240, schema.at("/properties/ticks/maximum").intValue());
        assertFalse(commands.get(1).inputSchema().path("additionalProperties").booleanValue());

        JsonNode state = session.execute("step", ticks(1));
        for (JsonNode invalid : List.of(
                JSON.createArrayNode(), JSON.createObjectNode(), ticks(0), ticks(241), ticks(1).put("extra", true),
                JSON.createObjectNode().put("ticks", "10"), JSON.createObjectNode().put("ticks", 2.5),
                JSON.createObjectNode().put("ticks", 4_294_967_297L))) {
            assertThrows(IllegalArgumentException.class, () -> session.execute("step", invalid));
        }
        assertThrows(IllegalArgumentException.class, () -> session.execute("reset", ticks(1)));
        assertThrows(IllegalArgumentException.class, () -> session.execute("unknown", JSON.createObjectNode()));
        assertEquals(state, session.state());
        assertEquals(241, session.execute("step", ticks(240)).path("tick").longValue());
    }

    @Test
    void retainsImmutableFrameSnapshotsUntilPhysicsChanges() {
        JsonNode initial = session.state();
        var initialBodies = session.bodies();
        var initialRope = session.ropeNodes();

        assertSame(initialBodies, session.bodies());
        assertSame(initialRope, session.ropeNodes());
        assertThrows(UnsupportedOperationException.class, initialBodies::clear);
        assertThrows(UnsupportedOperationException.class, initialRope::clear);

        assertThrows(IllegalArgumentException.class, () -> session.execute("step", ticks(0)));
        assertThrows(IllegalArgumentException.class, () -> session.execute("reset", ticks(1)));
        assertSame(initialBodies, session.bodies());
        assertSame(initialRope, session.ropeNodes());

        JsonNode falling = session.execute("step", ticks(25));
        var movingBodies = session.bodies();
        var movingRope = session.ropeNodes();
        assertNotSame(initialBodies, movingBodies);
        assertNotSame(initialRope, movingRope);
        assertSame(movingBodies, session.bodies());
        assertSame(movingRope, session.ropeNodes());
        assertEquals(ball(initial).path("y").doubleValue(), initialBodies.get(0).y());
        assertEquals(initial.at("/rope/nodes/8/y").doubleValue(), initialRope.get(8).y());
        assertEquals(ball(falling).path("y").doubleValue(), movingBodies.get(0).y());
        assertEquals(falling.at("/rope/nodes/8/y").doubleValue(), movingRope.get(8).y());

        assertEquals(initial, session.execute("reset", JSON.createObjectNode()));
        assertNotSame(movingBodies, session.bodies());
        assertNotSame(movingRope, session.ropeNodes());
        assertEquals(ball(falling).path("y").doubleValue(), movingBodies.get(0).y());
        assertEquals(falling.at("/rope/nodes/8/y").doubleValue(), movingRope.get(8).y());
    }

    @Test
    void returnsIndependentStatusTreesAcrossCommands() {
        JsonNode initial = session.state();
        ObjectNode polled = (ObjectNode) session.state();
        polled.put("tick", -1);
        ((ObjectNode) polled.at("/bodies/0")).put("x", -1);
        ((ArrayNode) polled.at("/rope/nodes")).removeAll();
        assertEquals(initial, session.state());

        JsonNode stepped = session.execute("step", ticks(120));
        JsonNode resting = session.state();
        assertEquals(stepped, resting);
        ((ArrayNode) stepped.path("contacts")).removeAll();
        ((ObjectNode) session.state().at("/contacts/0")).put("tick", -1);
        assertEquals(resting, session.state());
        assertEquals(42, resting.at("/contacts/0/tick").asLong());
        assertEquals(120, resting.path("tick").asLong());

        assertEquals(initial, session.execute("reset", JSON.createObjectNode()));
        assertEquals(initial, session.state());
        assertEquals(3, resting.path("contacts").size());
    }

    @Test
    void returnsDetachedCommandSchemas() {
        var commands = session.commands();
        ((ObjectNode) commands.get(0).inputSchema()).remove("properties");

        assertEquals("integer", session.commands().get(0).inputSchema()
                .at("/properties/ticks/type").asText());
        assertTrue(session.supportsCommand("step"));
        assertTrue(session.supportsCommand("reset"));
        assertFalse(session.supportsCommand("missing"));
    }

    @Test
    void stdioStepAcceptsExactIntegerTicksInDecimalAndExponentForms(@TempDir Path directory) throws Exception {
        var framebuffer = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        framebuffer.setRGB(1, 0, 0xff3366cc);
        var physics = new PhysicsDemoSession(() -> framebuffer);
        Path sessionFile = directory.resolve("physics-session.json");
        var owner = Executors.newSingleThreadScheduledExecutor();
        try (var bridge = new AutomationBridge(physics, sessionFile, 0)) {
            owner.scheduleAtFixedRate(bridge::drain, 0, 5, TimeUnit.MILLISECONDS);
            var output = new StringWriter();
            new McpServer(sessionFile).run(new BufferedReader(new StringReader("""
                    {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25"}}
                    {"jsonrpc":"2.0","method":"notifications/initialized"}
                    {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"engine_commands"}}
                    {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"engine_status"}}
                    {"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"engine_command","arguments":{"name":"step","arguments":{"ticks":20.0}}}}
                    {"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"engine_command","arguments":{"name":"step","arguments":{"ticks":1e2}}}}
                    {"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"engine_command","arguments":{"name":"step","arguments":{"ticks":2.00000000000000000001}}}}
                    {"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"engine_command","arguments":{"name":"step","arguments":{"ticks":241.0}}}}
                    {"jsonrpc":"2.0","id":8,"method":"tools/call","params":{"name":"engine_command","arguments":{"name":"step","arguments":{"ticks":0.0}}}}
                    {"jsonrpc":"2.0","id":9,"method":"tools/call","params":{"name":"engine_command","arguments":{"name":"step","arguments":{"ticks":4.294967297e9}}}}
                    {"jsonrpc":"2.0","id":10,"method":"tools/call","params":{"name":"engine_command","arguments":{"name":"missing","arguments":{}}}}
                    {"jsonrpc":"2.0","id":11,"method":"tools/call","params":{"name":"engine_status"}}
                    {"jsonrpc":"2.0","id":12,"method":"tools/call","params":{"name":"engine_events"}}
                    {"jsonrpc":"2.0","id":13,"method":"tools/call","params":{"name":"engine_screenshot"}}
                    {"jsonrpc":"2.0","id":14,"method":"tools/call","params":{"name":"engine_command","arguments":{"name":"reset","arguments":{}}}}
                    {"jsonrpc":"2.0","id":15,"method":"tools/call","params":{"name":"engine_events"}}
                    """)), new PrintWriter(output));
            List<JsonNode> replies = JSON.readerForListOf(JsonNode.class).readValue(
                    "[" + String.join(",", output.toString().lines().toList()) + "]");
            assertEquals(15, replies.size());

            JsonNode discovered = mcpData(replies.get(1)).get(0);
            assertEquals("step", discovered.path("name").asText());
            assertEquals("integer", discovered.at("/inputSchema/properties/ticks/type").asText());
            assertEquals("reset", mcpData(replies.get(1)).at("/1/name").asText());

            JsonNode initial = mcpData(replies.get(2));
            JsonNode falling = mcpData(replies.get(3));
            assertEquals(0, initial.path("tick").asInt(-1));
            assertEquals(20, falling.path("tick").asInt(-1));
            assertTrue(ball(falling).path("y").asDouble() > ball(initial).path("y").asDouble());
            assertTrue(falling.at("/rope/nodes/8/y").asDouble() > initial.at("/rope/nodes/8/y").asDouble());

            JsonNode resting = mcpData(replies.get(4));
            assertEquals(120, resting.path("tick").asInt(-1));
            assertEquals(3, resting.path("contacts").size());
            assertContact(resting.at("/contacts/0"), 42, "BEGIN", 2, true);
            assertContact(resting.at("/contacts/1"), 53, "END", 2, true);
            assertContact(resting.at("/contacts/2"), 62, "BEGIN", 3, false);
            for (JsonNode invalid : replies.subList(5, 10)) {
                assertTrue(invalid.at("/result/isError").asBoolean(), invalid::toString);
            }
            assertTrue(replies.get(9).at("/result/content/0/text").asText().contains("Unknown game command: missing"));
            assertEquals(resting, mcpData(replies.get(10)));

            JsonNode events = mcpData(replies.get(11));
            assertEquals(2, events.size());
            assertEquals("step", events.at("/0/command").asText());
            assertEquals("step", events.at("/1/command").asText());
            assertEquals(20, events.at("/0/result/tick").asInt(-1));
            assertEquals(120, events.at("/1/result/tick").asInt(-1));

            JsonNode image = replies.get(12).at("/result/content/0");
            assertEquals("image/png", image.path("mimeType").asText());
            var screenshot = ImageIO.read(new ByteArrayInputStream(image.path("data").binaryValue()));
            assertEquals(2, screenshot.getWidth());
            assertEquals(1, screenshot.getHeight());
            assertEquals(framebuffer.getRGB(1, 0), screenshot.getRGB(1, 0));

            assertEquals(initial, mcpData(replies.get(13)));
            JsonNode resetEvents = mcpData(replies.get(14));
            assertEquals(3, resetEvents.size());
            assertEquals("reset", resetEvents.at("/2/command").asText());
            assertEquals(0, resetEvents.at("/2/result/tick").asLong());
            assertEquals(initial.at("/rope/nodes/8/x").asDouble(),
                    resetEvents.at("/2/result/rope/nodes/8/x").asDouble());
            assertTrue(resetEvents.at("/2/result/contacts").isEmpty());
        } finally {
            owner.shutdownNow();
        }
    }

    private static JsonNode mcpData(JsonNode response) {
        assertFalse(response.at("/result/isError").asBoolean(true), response::toString);
        return response.at("/result/structuredContent/data");
    }

    private static ObjectNode ticks(int ticks) {
        return JSON.createObjectNode().put("ticks", ticks);
    }

    private static JsonNode ball(JsonNode state) {
        return state.path("bodies").get(0);
    }

    private static void assertContact(JsonNode contact, long tick, String type, long otherId, boolean sensor) {
        assertEquals(tick, contact.path("tick").longValue());
        assertEquals(type, contact.path("type").textValue());
        assertEquals(1, contact.path("firstId").longValue());
        assertEquals(otherId, contact.path("secondId").longValue());
        assertEquals(sensor, contact.path("sensor").booleanValue());
    }
}
