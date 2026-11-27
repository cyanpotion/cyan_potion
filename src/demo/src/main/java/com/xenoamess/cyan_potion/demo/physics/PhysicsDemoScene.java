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
import com.xenoamess.cyan_potion.mcp.AutomationBridge;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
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

    private final PhysicsDemoSession session;
    private final AutomationBridge bridge;
    private final Thread shutdownHook;
    private final Texture white;
    private final Model circle;
    private boolean closed;

    /**
     * @param window the initialized game window with a current OpenGL context
     * @throws IOException if the automation session cannot be opened
     */
    public PhysicsDemoScene(GameWindow window) throws IOException {
        super(window);
        Path sessionFile = PhysicsDemo.sessionFile(getGameManager());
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
        shutdownHook = new Thread(bridge::close, "physics-demo-automation-shutdown");
        try {
            Runtime.getRuntime().addShutdownHook(shutdownHook);
        } catch (RuntimeException failure) {
            bridge.close();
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
            window.drawTextLeftTop(font, 32, 26, 20, LABEL, "Physics demo   Tick " + session.tick());
            window.drawTextLeftTop(font, 512, 116, 16, LABEL, "Flexible rope");
            window.drawTextLeftTop(font, 32, 544, 16, LABEL, "Space  Step   Enter  Step 60   R  Reset");
        }
    }

    private void renderRope(GameWindow window) {
        float pegDiameter = (float) (PhysicsDemoSession.PEG_RADIUS * 2);
        window.drawBindableRelativeCenter(white, (float) PhysicsDemoSession.PEG_X,
                (float) PhysicsDemoSession.PEG_Y, pegDiameter, pegDiameter, circle, FLOOR);
        List<ParticleState> nodes = session.ropeNodes();
        for (int i = 1; i < nodes.size(); i++) {
            ParticleState previous = nodes.get(i - 1);
            ParticleState node = nodes.get(i);
            double dx = node.x() - previous.x();
            double dy = node.y() - previous.y();
            window.drawBindableRelativeCenter(white, (float) (previous.x() + dx / 2),
                    (float) (previous.y() + dy / 2), (float) Math.hypot(dx, dy), 3,
                    Model.COMMON_MODEL, ROPE, (float) Math.atan2(-dy, dx));
        }
        for (ParticleState node : nodes) {
            float diameter = (float) (node.radius() * 2);
            window.drawBindableRelativeCenter(white, (float) node.x(), (float) node.y(),
                    diameter, diameter, circle, node.mass() == 0 ? BALL : ROPE);
        }
    }

    private byte[] capture() throws IOException {
        GameWindow window = getGameWindow();
        if (!window.isFramebufferDrawable()) {
            throw new IOException("Screenshot unavailable while the window framebuffer is not drawable");
        }
        render();
        BufferedImage image = FramebufferCapture.readBackBuffer(window, false);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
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
            try {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
            } catch (IllegalStateException ignored) {
                // The hook can already be running during JVM shutdown.
            }
        } finally {
            super.close();
        }
    }
}
