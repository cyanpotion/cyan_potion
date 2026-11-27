package com.xenoamess.cyan_potion.demo.physics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static com.xenoamess.cyan_potion.mcp.AutomationBridge.JSON;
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
