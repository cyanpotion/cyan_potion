package com.xenoamess.cyan_potion.demo.physics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.render.FramebufferCapture;
import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.visual.Colors;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.BodyState;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderShape;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ParticleWorld2D.ParticleState;
import com.xenoamess.cyan_potion.demo.DemoCaption;
import com.xenoamess.cyan_potion.mcp.AutomationBridge;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static com.xenoamess.cyan_potion.mcp.AutomationBridge.JSON;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_R;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.glfwSetWindowTitle;

/** Draws fixtures from the fixed-step world and hosts its MCP session. */
public final class PhysicsDemoScene extends AbstractGameWindowComponent {
    private static final Vector4fc BACKGROUND = new Vector4f(0.07f, 0.10f, 0.15f, 1);
    private static final Vector4fc BALL = new Vector4f(0.98f, 0.70f, 0.28f, 1);
    private static final Vector4fc SENSOR = new Vector4f(0.24f, 0.72f, 0.68f, 0.42f);
    private static final Vector4fc FLOOR = new Vector4f(0.34f, 0.43f, 0.54f, 1);
    private static final Vector4fc ROPE = new Vector4f(0.48f, 0.84f, 0.98f, 1);
    private static final Vector4fc LABEL = new Vector4f(0.78f, 0.84f, 0.92f, 1);
    private static final String TICK_CAPTION = "Physics demo   Tick ";

    private final PhysicsDemoSession session;
    private final AutomationBridge bridge;
    private final Texture white;
    private final Model circle;
    private final RopeLayout ropeLayout = new RopeLayout();
    private final DemoCaption tickCaption = new DemoCaption(32, 26, 20, LABEL, TICK_CAPTION + 0);
    private final DemoCaption ropeCaption = new DemoCaption(512, 116, 16, LABEL, "Flexible rope");
    private final DemoCaption controlsCaption = new DemoCaption(32, 544, 16, LABEL,
            "Space  Step   Enter  Step 60   R  Reset");
    private long captionTick;
    private boolean closed;

    /**
     * @param window the initialized game window with a current OpenGL context
     * @throws IOException if the automation session cannot be opened
     */
    public PhysicsDemoScene(GameWindow window) throws IOException {
        super(window);
        Path sessionFile = PhysicsDemo.sessionFile(getGameManager().getArgsMap());
        glfwSetWindowTitle(window.getWindow(), "Cyan Potion Physics Demo");
        white = Colors.RESOURCE_INFO_WHITE.fetchResource(getResourceManager());
        circle = createCircle();
        session = new PhysicsDemoSession(this::capture);
        try {
            bridge = new AutomationBridge(session, sessionFile, 0);
        } catch (IOException | RuntimeException failure) {
            circle.close();
            throw failure;
        }
    }

    @Override
    protected void initProcessors() {
        registerProcessor(KeyboardEvent.class, event -> {
            if (event.getAction() == GLFW_PRESS) {
                switch (event.getKey()) {
                    case GLFW_KEY_SPACE -> execute(PhysicsDemoSession.STEP, JSON.createObjectNode().put("ticks", 1));
                    case GLFW_KEY_ENTER -> execute(PhysicsDemoSession.STEP, JSON.createObjectNode().put("ticks", 60));
                    case GLFW_KEY_R -> execute(PhysicsDemoSession.RESET, JSON.createObjectNode());
                    default -> {
                        return event;
                    }
                }
                return null;
            }
            return event;
        });
    }

    private void execute(String command, ObjectNode arguments) {
        JsonNode result = session.execute(command, arguments);
        bridge.record(command, arguments, result);
    }

    @Override
    public boolean update() {
        if (!getGameWindow().isFramebufferDrawable()) {
            bridge.drain();
        }
        return true;
    }

    @Override
    public boolean draw() {
        bridge.drain();
        render();
        return true;
    }

    private void render() {
        GameWindow window = getGameWindow();
        int width = window.getLogicWindowWidth();
        int height = window.getLogicWindowHeight();
        window.drawBindableRelativeCenter(white, width / 2F, height / 2F, width, height,
                Model.COMMON_MODEL, BACKGROUND);

        for (BodyState body : session.bodies()) {
            float x = (float) body.x();
            float y = (float) body.y();
            if (body.shape() instanceof ColliderShape.Circle shape) {
                float diameter = (float) (shape.radius() * 2);
                window.drawBindableRelativeCenter(white, x, y, diameter, diameter, circle, BALL);
            } else if (body.shape() instanceof ColliderShape.Box shape) {
                window.drawBindableRelativeCenter(white, x, y, (float) (shape.halfWidth() * 2),
                        (float) (shape.halfHeight() * 2), Model.COMMON_MODEL, body.sensor() ? SENSOR : FLOOR);
            }
        }

        renderRope(window);

        Font font = Font.getDefaultFont();
        if (font != null && font.isInMemory()) {
            long tick = session.tick();
            if (captionTick != tick) {
                captionTick = tick;
                tickCaption.setText(TICK_CAPTION + tick);
            }
            tickCaption.draw(window, font);
            ropeCaption.draw(window, font);
            controlsCaption.draw(window, font);
        }
    }

    private void renderRope(GameWindow window) {
        float pegDiameter = (float) (PhysicsDemoSession.PEG_RADIUS * 2);
        window.drawBindableRelativeCenter(white, (float) PhysicsDemoSession.PEG_X,
                (float) PhysicsDemoSession.PEG_Y, pegDiameter, pegDiameter, circle, FLOOR);
        List<ParticleState> nodes = session.ropeNodes();
        float[] transforms = ropeLayout.transforms(nodes);
        for (int offset = 0; offset < transforms.length; offset += RopeLayout.TRANSFORM_SIZE) {
            window.drawBindableRelativeCenter(white, transforms[offset], transforms[offset + 1],
                    transforms[offset + 2], 3, Model.COMMON_MODEL, ROPE, transforms[offset + 3]);
        }
        for (ParticleState node : nodes) {
            float diameter = (float) (node.radius() * 2);
            window.drawBindableRelativeCenter(white, (float) node.x(), (float) node.y(),
                    diameter, diameter, circle, node.mass() == 0 ? BALL : ROPE);
        }
    }

    static final class RopeLayout {
        static final int TRANSFORM_SIZE = 4;

        private List<ParticleState> snapshot;
        private float[] transforms = new float[0];

        /** Returns center X, center Y, length and rotation for each segment in draw order. */
        float[] transforms(List<ParticleState> nodes) {
            if (nodes == snapshot) {
                return transforms;
            }

            int size = Math.max(0, nodes.size() - 1) * TRANSFORM_SIZE;
            if (transforms.length != size) {
                transforms = new float[size];
            }
            ParticleState previous = size == 0 ? null : nodes.get(0);
            for (int offset = 0, i = 1; offset < size; offset += TRANSFORM_SIZE, i++) {
                ParticleState node = nodes.get(i);
                double dx = node.x() - previous.x();
                double dy = node.y() - previous.y();
                transforms[offset] = (float) (previous.x() + dx / 2);
                transforms[offset + 1] = (float) (previous.y() + dy / 2);
                transforms[offset + 2] = (float) Math.hypot(dx, dy);
                transforms[offset + 3] = (float) Math.atan2(-dy, dx);
                previous = node;
            }
            snapshot = nodes;
            return transforms;
        }
    }

    private BufferedImage capture() throws IOException {
        GameWindow window = getGameWindow();
        if (!window.isFramebufferDrawable()) {
            throw new IOException("Screenshot unavailable while the window framebuffer is not drawable");
        }
        render();
        return FramebufferCapture.readBackBuffer(window, false);
    }

    private static Model createCircle() {
        int segments = 64;
        float[] vertices = new float[(segments + 1) * 3];
        float[] textureCoordinates = new float[(segments + 1) * 2];
        int[] indices = new int[segments * 3];
        for (int i = 0; i < segments; i++) {
            int vertex = i + 1;
            double angle = -2 * Math.PI * i / segments;
            vertices[vertex * 3] = (float) Math.cos(angle);
            vertices[vertex * 3 + 1] = (float) Math.sin(angle);
            indices[i * 3 + 1] = vertex;
            indices[i * 3 + 2] = 1 + (i + 1) % segments;
        }
        return new Model(vertices, textureCoordinates, indices);
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try (circle; bridge) {
            // Close both resources before removing the scene.
        } finally {
            super.close();
        }
    }
}
