package com.xenoamess.cyan_potion.demo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.render.FramebufferCapture;
import com.xenoamess.cyan_potion.engine3d.GltfRenderer;
import com.xenoamess.cyan_potion.live2d.CubismAnimation;
import com.xenoamess.cyan_potion.live2d.CubismRenderer;
import com.xenoamess.cyan_potion.mcp.AutomationBridge;
import com.xenoamess.cyan_potion.mcp.AutomationTarget;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static com.xenoamess.cyan_potion.mcp.AutomationBridge.JSON;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33.*;

/** Native sample showing Cubism and glTF in separate viewports of the same engine framebuffer. */
public final class ModelRenderingScene extends AbstractGameWindowComponent implements AutomationTarget {
    private static final String BAIQI = "baiqi_pose";
    private static final String DELTA = "delta_pose";
    private static final String CLIP = "handoff_arm_check";
    private static final Path ASSETS = Path.of("resources", "model-demo");
    private static final Vector3f AIM = new Vector3f(0, 0.84f, 0);
    private static final Vector3f UP = new Vector3f(0, 1, 0);
    private static final List<String> FORMS = List.of("coat_on", "coat_off");
    private static final List<String> VIEWS = List.of("front", "oblique", "back");
    private static final List<String> DELTA_POSES = List.of("default", "blink", "coat", "motion");

    private final GltfRenderer coatOn;
    private final GltfRenderer coatOff;
    private final CubismRenderer delta;
    private final CubismAnimation.Expression deltaCoat;
    private final CubismAnimation.Motion deltaMotion;
    private final AutomationBridge bridge;
    private final String openGl = glGetString(GL_VERSION);
    private final Matrix4f viewProjection = new Matrix4f();
    private final Matrix4f world = new Matrix4f();
    private final Vector3f eye = new Vector3f();
    private final int[] viewport = new int[4];
    private String form = "coat_on";
    private String view = "front";
    private float baiqiSeconds;
    private String deltaPose = "default";
    private float deltaSeconds;
    private boolean closed;

    public ModelRenderingScene(GameWindow window) throws IOException {
        super(window);
        var options = getGameManager().getArgsMap();
        GltfRenderer first = null;
        GltfRenderer second = null;
        CubismRenderer portrait = null;
        try {
            first = new GltfRenderer(ASSETS.resolve("BaiQi/BaiQi_611_coat_on.glb"));
            second = new GltfRenderer(ASSETS.resolve("BaiQi/BaiQi_611_coat_off.glb"));
            String core = options.get("CubismCore");
            Path deltaDirectory = ASSETS.resolve("Delta");
            if (core != null) {
                portrait = new CubismRenderer(Path.of(core), deltaDirectory.resolve("delta.model3.json"));
            }
            coatOn = first;
            coatOff = second;
            delta = portrait;
            deltaCoat = delta == null ? null
                    : CubismAnimation.loadExpression(deltaDirectory.resolve("Emotion/E-Body-Coat.exp3.json"));
            deltaMotion = delta == null ? null
                    : CubismAnimation.loadMotion(deltaDirectory.resolve("Animation/右手.motion3.json"));
            setBaiqi(form, view, 0);
            bridge = new AutomationBridge(this, ModelRenderingDemo.sessionFile(options), 0);
        } catch (IOException | RuntimeException | Error failure) {
            if (portrait != null) {
                portrait.close();
            }
            if (second != null) {
                second.close();
            }
            if (first != null) {
                first.close();
            }
            throw failure;
        }
        String controls = "BaiQi  C: Coat  V: View  Space: Pose";
        if (delta != null) {
            controls += "   |   Delta  1: Reset  2: Blink  3: Coat  4: Motion";
        }
        glfwSetWindowTitle(window.getWindow(), controls);
    }

    @Override
    protected void initProcessors() {
        registerProcessor(KeyboardEvent.class, event -> {
            if (event.getAction() != GLFW_PRESS) {
                return event;
            }
            int poseKey = event.getKey() - GLFW_KEY_1;
            if (delta != null && poseKey >= 0 && poseKey < DELTA_POSES.size()) {
                var arguments = JSON.createObjectNode().put("pose", DELTA_POSES.get(poseKey))
                        .put("seconds", poseKey == 3 ? 1 : 0);
                bridge.record(DELTA, arguments, execute(DELTA, arguments));
                return null;
            }
            var arguments = JSON.createObjectNode().put("form", form).put("view", view).put("seconds", baiqiSeconds);
            switch (event.getKey()) {
                case GLFW_KEY_C -> arguments.put("form", form.equals("coat_on") ? "coat_off" : "coat_on");
                case GLFW_KEY_V -> arguments.put("view", VIEWS.get((VIEWS.indexOf(view) + 1) % VIEWS.size()));
                case GLFW_KEY_SPACE -> arguments.put("seconds", baiqiSeconds == 0 ? 1 : 0);
                default -> {
                    return event;
                }
            }
            bridge.record(BAIQI, arguments, execute(BAIQI, arguments));
            return null;
        });
    }

    private void setBaiqi(String nextForm, String nextView, float seconds) {
        (nextForm.equals("coat_on") ? coatOn : coatOff).seek(CLIP, seconds);
        form = nextForm;
        view = nextView;
        baiqiSeconds = seconds;
    }

    private void setDelta(String pose, float seconds) {
        var model = delta.model();
        model.reset();
        switch (pose) {
            case "blink" -> {
                model.setParameter("ParamEyeLOpen", 0);
                model.setParameter("ParamEyeROpen", 0);
            }
            case "coat" -> deltaCoat.apply(model);
            case "motion" -> deltaMotion.sample(model, seconds);
            default -> { }
        }
        deltaPose = pose;
        deltaSeconds = seconds;
    }

    @Override
    public boolean update() {
        bridge.drain();
        return true;
    }

    @Override
    public boolean draw() {
        render();
        return true;
    }

    private void render() {
        getGameWindow().bindGlViewportToFullWindow();
        glGetIntegerv(GL_VIEWPORT, viewport);
        int width = viewport[2];
        int height = viewport[3];
        if (width < 2 || height < 1) {
            return;
        }
        glClearColor(0.105f, 0.131f, 0.163f, 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        int split = delta == null ? 0 : width / 2;
        if (delta != null) {
            glEnable(GL_SCISSOR_TEST);
            glScissor(0, 0, split, height);
            glClearColor(0.14f, 0.17f, 0.20f, 1);
            glClear(GL_COLOR_BUFFER_BIT);
            glDisable(GL_SCISSOR_TEST);
            glViewport(0, 0, split, height);
            delta.drawFitted(0.94f);
        }
        glViewport(split, 0, width - split, height);
        switch (view) {
            case "oblique" -> eye.set(2.25f, 1.12f, 3.6f);
            case "back" -> eye.set(0, 1.1f, -4);
            default -> eye.set(0, 1.1f, 4);
        }
        float aspect = (width - split) / (float) height;
        float halfHeight = Math.max(0.96f, 0.72f / aspect);
        float halfWidth = halfHeight * aspect;
        viewProjection.setOrtho(-halfWidth, halfWidth, -halfHeight, halfHeight, 0.01f, 25).lookAt(eye, AIM, UP);
        activeBaiqi().draw(viewProjection, world, eye);
        getGameWindow().bindGlViewportToFullWindow();
    }

    private GltfRenderer activeBaiqi() {
        return form.equals("coat_on") ? coatOn : coatOff;
    }

    @Override
    public ObjectNode state() {
        var result = JSON.createObjectNode().put("runtime", "native").put("openGl", openGl);
        result.putObject("viewport").put("width", getGameWindow().getLogicWindowWidth())
                .put("height", getGameWindow().getLogicWindowHeight());
        var baiqi = activeBaiqi();
        var baiqiState = result.putObject("baiqi").put("form", form).put("view", view).put("seconds", baiqiSeconds)
                .put("clip", CLIP).put("primitives", baiqi.primitiveCount()).put("joints", baiqi.jointCount());
        baiqiState.set("morphTargets", JSON.valueToTree(baiqi.morphTargets()));
        var deltaState = result.putObject("delta").put("available", delta != null);
        if (delta != null) {
            var model = delta.model();
            deltaState.put("pose", deltaPose).put("seconds", deltaSeconds).put("drawables", model.drawableCount())
                    .put("parameters", model.parameters().size());
            deltaState.putObject("values").put("ParamEyeLOpen", model.parameter("ParamEyeLOpen"))
                    .put("ParamEyeROpen", model.parameter("ParamEyeROpen"))
                    .put("CoatS", model.parameter("CoatS")).put("RAU", model.parameter("RAU"));
        }
        return result;
    }

    @Override
    public List<Command> commands() {
        var baiqi = new Command(BAIQI, "Set BaiQi's GLB, animation time in seconds, and camera",
                schema(2, "form", FORMS, "view", VIEWS));
        if (delta == null) {
            return List.of(baiqi);
        }
        return List.of(baiqi, new Command(DELTA, "Set Delta's parameter, expression, or motion pose",
                schema(deltaMotion.duration(), "pose", DELTA_POSES, null, List.of())));
    }

    private static ObjectNode schema(float duration, String first, List<String> firstValues,
                                     String second, List<String> secondValues) {
        var result = JSON.createObjectNode().put("type", "object").put("additionalProperties", false);
        var required = result.putArray("required").add(first).add("seconds");
        var properties = result.putObject("properties");
        var options = properties.putObject(first).put("type", "string").putArray("enum");
        firstValues.forEach(options::add);
        if (second != null) {
            required.add(second);
            var more = properties.putObject(second).put("type", "string").putArray("enum");
            secondValues.forEach(more::add);
        }
        properties.putObject("seconds").put("type", "number").put("minimum", 0).put("maximum", duration);
        return result;
    }

    @Override
    public boolean supportsCommand(String command) {
        return BAIQI.equals(command) || (delta != null && DELTA.equals(command));
    }

    @Override
    public ObjectNode execute(String command, JsonNode arguments) {
        if (arguments == null || !arguments.isObject() || !supportsCommand(command)) {
            throw new IllegalArgumentException("Unknown model command or non-object arguments");
        }
        if (BAIQI.equals(command) && arguments.size() == 3) {
            String nextForm = option(arguments, "form", FORMS);
            String nextView = option(arguments, "view", VIEWS);
            setBaiqi(nextForm, nextView, time(arguments, 2));
        } else if (DELTA.equals(command) && arguments.size() == 2) {
            String pose = option(arguments, "pose", DELTA_POSES);
            setDelta(pose, time(arguments, deltaMotion.duration()));
        } else {
            throw new IllegalArgumentException("Unexpected model command arguments");
        }
        return state();
    }

    private static String option(JsonNode arguments, String field, List<String> choices) {
        String value = arguments.path(field).textValue();
        if (value == null || !choices.contains(value)) {
            throw new IllegalArgumentException("Invalid " + field + ", expected one of " + choices);
        }
        return value;
    }

    private static float time(JsonNode arguments, float end) {
        var value = arguments.path("seconds");
        double seconds = value.doubleValue();
        if (!value.isNumber() || !Double.isFinite(seconds) || seconds < 0 || seconds > end) {
            throw new IllegalArgumentException("seconds must be a number from 0 to " + end);
        }
        return (float) seconds;
    }

    @Override
    public byte[] screenshot() throws Exception {
        return prepareScreenshot().encodePng();
    }

    @Override
    public PreparedScreenshot prepareScreenshot() {
        var window = getGameWindow();
        if (!window.isFramebufferDrawable()) {
            throw new IllegalStateException("The game window has no drawable framebuffer");
        }
        render();
        var image = FramebufferCapture.readBackBuffer(window, false);
        return () -> DemoScreenshot.encodePng(image);
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            try (var on = coatOn; var off = coatOff; var portrait = delta; var automation = bridge) {
                // The try scope closes the bridge before releasing its scene resources.
            } finally {
                super.close();
            }
        }
    }
}
