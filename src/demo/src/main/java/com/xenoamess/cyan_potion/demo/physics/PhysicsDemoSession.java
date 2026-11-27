package com.xenoamess.cyan_potion.demo.physics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.BodyDefinition;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.BodyState;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.BodyType;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderShape;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderSlide2D.Obstacle;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ContactEvent;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ParticleWorld2D;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ParticleWorld2D.ParticleHandle;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ParticleWorld2D.ParticleState;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.PhysicsMaterial;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.PhysicsWorld2D;
import com.xenoamess.cyan_potion.demo.DemoScreenshot;
import com.xenoamess.cyan_potion.mcp.AutomationTarget;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static com.xenoamess.cyan_potion.mcp.AutomationBridge.JSON;

final class PhysicsDemoSession implements AutomationTarget {
    static final String STEP = "step";
    static final String RESET = "reset";
    static final double PEG_X = 555;
    static final double PEG_Y = 290;
    static final double PEG_RADIUS = 26;
    private static final int MAX_TICKS = 240;
    private static final double STEP_SECONDS = 1.0 / 60;
    private static final double GRAVITY = 600;
    private static final List<Command> COMMANDS = createCommands();

    @FunctionalInterface
    interface Capture {
        BufferedImage frame() throws IOException;
    }

    private final Capture capture;
    private PhysicsWorld2D world = initialWorld();
    private ParticleWorld2D rope = initialRope();
    private List<ContactEvent> contacts = List.of();
    private FrameSnapshot frameSnapshot;
    private ObjectNode statusSnapshot;

    private record FrameSnapshot(List<BodyState> bodies, List<ParticleState> ropeNodes) {
    }

    PhysicsDemoSession(Capture capture) {
        this.capture = Objects.requireNonNull(capture);
    }

    private static PhysicsWorld2D initialWorld() {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP_SECONDS, 0, GRAVITY);
        world.createBody(new BodyDefinition(BodyType.DYNAMIC, new ColliderShape.Circle(24),
                400, 140, 0, 0, 1, PhysicsMaterial.DEFAULT, false));
        world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(48, 20),
                400, 330, 0, 0, 0, PhysicsMaterial.DEFAULT, true));
        world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(320, 16),
                400, 500, 0, 0, 0, PhysicsMaterial.DEFAULT, false));
        return world;
    }

    private static ParticleWorld2D initialRope() {
        ParticleWorld2D world = new ParticleWorld2D(STEP_SECONDS, 0, GRAVITY,
                ParticleWorld2D.CollisionDetection.CONTINUOUS);
        world.setObstacles(List.of(new Obstacle(1, new ColliderShape.Circle(PEG_RADIUS), PEG_X, PEG_Y)));
        double spacing = 22;
        ParticleHandle previous = null;
        for (int i = 0; i < 9; i++) {
            ParticleHandle current = world.createParticle(new ParticleWorld2D.ParticleDefinition(
                    515 + spacing * i, 162, 0, 0, i == 0 ? 0 : 1, 4));
            if (previous != null) {
                world.createDistanceConstraint(previous, current, spacing, 0.00008);
            }
            previous = current;
        }
        return world;
    }

    List<BodyState> bodies() {
        return frameSnapshot().bodies();
    }

    List<ParticleState> ropeNodes() {
        return frameSnapshot().ropeNodes();
    }

    private FrameSnapshot frameSnapshot() {
        if (frameSnapshot == null) {
            frameSnapshot = new FrameSnapshot(world.bodies(), rope.particles());
        }
        return frameSnapshot;
    }

    long tick() {
        return world.tick();
    }

    @Override
    public List<Command> commands() {
        return COMMANDS.stream()
                .map(command -> new Command(command.name(), command.description(), command.inputSchema().deepCopy()))
                .toList();
    }

    @Override
    public boolean supportsCommand(String name) {
        for (Command command : COMMANDS) {
            if (command.name().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static List<Command> createCommands() {
        ObjectNode step = JSON.createObjectNode().put("type", "object").put("additionalProperties", false);
        step.putArray("required").add("ticks");
        step.putObject("properties").putObject("ticks").put("type", "integer").put("minimum", 1)
                .put("maximum", MAX_TICKS);
        ObjectNode reset = JSON.createObjectNode().put("type", "object").put("additionalProperties", false);
        return List.of(new Command(STEP, "Advance the rigid bodies and rope by a number of 60 Hz ticks", step),
                new Command(RESET, "Restore the starting bodies, rope and tick", reset));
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
                invalidateSnapshots();
                world = initialWorld();
                rope = initialRope();
                contacts = List.of();
            }
            default -> throw new IllegalArgumentException("Unknown physics demo command: " + command);
        }
        return buildState();
    }

    private void step(JsonNode arguments) {
        JsonNode ticks = arguments.path("ticks");
        int count = ticks.intValue();
        if (arguments.size() != 1 || !ticks.canConvertToExactIntegral() || !ticks.canConvertToInt()
                || count < 1 || count > MAX_TICKS) {
            throw new IllegalArgumentException("step expects an integer ticks from 1 to " + MAX_TICKS);
        }
        invalidateSnapshots();
        List<ContactEvent> events = null;
        for (int i = 0; i < count; i++) {
            List<ContactEvent> changes = world.step();
            if (!changes.isEmpty()) {
                if (events == null) {
                    events = new ArrayList<>();
                }
                events.addAll(changes);
            }
            rope.step();
        }
        contacts = events == null ? List.of() : List.copyOf(events);
    }

    private void invalidateSnapshots() {
        frameSnapshot = null;
        statusSnapshot = null;
    }

    @Override
    public JsonNode state() {
        if (statusSnapshot == null) {
            statusSnapshot = buildState();
        }
        return statusSnapshot.deepCopy();
    }

    private ObjectNode buildState() {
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
        ObjectNode ropeView = state.putObject("rope");
        ropeView.putObject("peg").put("x", PEG_X).put("y", PEG_Y).put("radius", PEG_RADIUS);
        ArrayNode nodes = ropeView.putArray("nodes");
        for (ParticleState node : ropeNodes()) {
            nodes.addObject().put("id", node.handle().id()).put("x", node.x()).put("y", node.y())
                    .put("velocityX", node.velocityX()).put("velocityY", node.velocityY())
                    .put("radius", node.radius()).put("pinned", node.mass() == 0);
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
        return DemoScreenshot.encodePng(capture.frame());
    }

    @Override
    public PreparedScreenshot prepareScreenshot() throws IOException {
        BufferedImage image = capture.frame();
        return () -> DemoScreenshot.encodePng(image);
    }
}
