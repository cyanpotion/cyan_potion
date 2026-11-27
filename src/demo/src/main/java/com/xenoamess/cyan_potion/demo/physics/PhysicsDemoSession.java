package com.xenoamess.cyan_potion.demo.physics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.BodyDefinition;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.BodyState;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.BodyType;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderShape;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ContactEvent;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.PhysicsMaterial;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.PhysicsWorld2D;
import com.xenoamess.cyan_potion.mcp.AutomationTarget;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static com.xenoamess.cyan_potion.mcp.AutomationBridge.JSON;

final class PhysicsDemoSession implements AutomationTarget {
    static final String STEP = "step";
    static final String RESET = "reset";
    private static final int MAX_TICKS = 240;
    private static final double STEP_SECONDS = 1.0 / 60;

    @FunctionalInterface
    interface Capture {
        byte[] png() throws IOException;
    }

    private final Capture capture;
    private PhysicsWorld2D world = initialWorld();
    private List<ContactEvent> contacts = List.of();

    PhysicsDemoSession(Capture capture) {
        this.capture = Objects.requireNonNull(capture);
    }

    private static PhysicsWorld2D initialWorld() {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP_SECONDS, 0, 600);
        world.createBody(new BodyDefinition(BodyType.DYNAMIC, new ColliderShape.Circle(24),
                400, 140, 0, 0, 1, PhysicsMaterial.DEFAULT, false));
        world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(48, 20),
                400, 330, 0, 0, 0, PhysicsMaterial.DEFAULT, true));
        world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(320, 16),
                400, 500, 0, 0, 0, PhysicsMaterial.DEFAULT, false));
        return world;
    }

    List<BodyState> bodies() {
        return world.bodies();
    }

    long tick() {
        return world.tick();
    }

    @Override
    public List<Command> commands() {
        ObjectNode step = JSON.createObjectNode().put("type", "object").put("additionalProperties", false);
        step.putArray("required").add("ticks");
        step.putObject("properties").putObject("ticks").put("type", "integer").put("minimum", 1)
                .put("maximum", MAX_TICKS);
        ObjectNode reset = JSON.createObjectNode().put("type", "object").put("additionalProperties", false);
        return List.of(new Command(STEP, "Advance the simulation by a number of 60 Hz ticks", step),
                new Command(RESET, "Restore the starting bodies and tick", reset));
    }

    @Override
    public JsonNode execute(String command, JsonNode arguments) {
        if (command == null) {
            throw new IllegalArgumentException("A physics demo command is required");
        }
        if (arguments == null || !arguments.isObject()) {
            throw new IllegalArgumentException("Arguments must be an object");
        }
        switch (command) {
            case STEP -> step(arguments);
            case RESET -> {
                if (!arguments.isEmpty()) {
                    throw new IllegalArgumentException("reset expects no arguments");
                }
                world = initialWorld();
                contacts = List.of();
            }
            default -> throw new IllegalArgumentException("Unknown physics demo command: " + command);
        }
        return state();
    }

    private void step(JsonNode arguments) {
        JsonNode ticks = arguments.path("ticks");
        int count = ticks.intValue();
        if (arguments.size() != 1 || !ticks.isIntegralNumber() || !ticks.canConvertToInt()
                || count < 1 || count > MAX_TICKS) {
            throw new IllegalArgumentException("step expects an integer ticks from 1 to " + MAX_TICKS);
        }
        List<ContactEvent> events = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            events.addAll(world.step());
        }
        contacts = List.copyOf(events);
    }

    @Override
    public JsonNode state() {
        ObjectNode state = JSON.createObjectNode().put("engine", "cyan_potion").put("runtime", "native")
                .put("scenario", "physics-demo").put("tick", tick()).put("stepSeconds", STEP_SECONDS);
        ArrayNode bodies = state.putArray("bodies");
        for (BodyState body : bodies()) {
            ObjectNode item = bodies.addObject().put("id", body.handle().id()).put("type", body.type().name())
                    .put("sensor", body.sensor()).put("x", body.x()).put("y", body.y())
                    .put("velocityX", body.velocityX()).put("velocityY", body.velocityY());
            ObjectNode shape = item.putObject("shape");
            if (body.shape() instanceof ColliderShape.Circle circle) {
                shape.put("type", "circle").put("radius", circle.radius());
            } else if (body.shape() instanceof ColliderShape.Box box) {
                shape.put("type", "box").put("halfWidth", box.halfWidth()).put("halfHeight", box.halfHeight());
            }
        }
        ArrayNode events = state.putArray("contacts");
        for (ContactEvent contact : contacts) {
            events.addObject().put("tick", contact.tick()).put("type", contact.type().name())
                    .put("firstId", contact.first().id()).put("secondId", contact.second().id())
                    .put("sensor", contact.sensor());
        }
        return state;
    }

    @Override
    public byte[] screenshot() throws IOException {
        return capture.png();
    }
}
