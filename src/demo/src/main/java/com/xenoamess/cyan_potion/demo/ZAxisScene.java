/*
 * MIT License
 *
 * Copyright (c) 2020 XenoAmess
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.xenoamess.cyan_potion.demo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTreeNode;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Panel;
import com.xenoamess.cyan_potion.base.game_window_components.zsupport.CoordinateSystemMode;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.render.FramebufferCapture;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.cyan_potion.mcp.AutomationBridge;
import com.xenoamess.cyan_potion.mcp.AutomationTarget;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

import static com.xenoamess.cyan_potion.mcp.AutomationBridge.JSON;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.glfw.GLFW.glfwSetWindowTitle;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.glClear;
import static org.lwjgl.opengl.GL11.glClearColor;

/** Displays overlapping panels and reports the layer that receives the click. */
public final class ZAxisScene extends AbstractGameWindowComponent implements AutomationTarget {
    private static final String CLICK = "ui_click";
    private static final String NO_SELECTION = "Click a panel to see which layer receives it";
    private static final Vector4fc CAPTION_COLOR = new Vector4f(0.9f, 0.94f, 1, 1);

    private final AutomationBridge bridge;
    private final DemoCaption layersCaption = new DemoCaption(20, 518, 20, CAPTION_COLOR,
            "Z layers: 0, 10, 20, 1000");
    private final DemoCaption selectionCaption = new DemoCaption(20, 552, 20, CAPTION_COLOR,
            NO_SELECTION);
    private Integer lastClickedZ;
    private boolean dispatchingMcpClick;

    public ZAxisScene(GameWindow window) throws IOException {
        super(window);
        setCoordinateSystemMode(CoordinateSystemMode.Z_AXIS_MODE);
        glfwSetWindowTitle(window.getWindow(), "Cyan Potion Z-Axis Example");
        bridge = new AutomationBridge(this, ZAxisExample.sessionFile(getGameManager().getArgsMap()), 0);
    }

    @Override
    protected void initProcessors() {
        // Each panel registers its own click callback.
    }

    @Override
    public synchronized void addToGameWindowComponentTree(GameWindowComponentTreeNode parent) {
        if (!isAlive()) {
            throw new IllegalStateException("Cannot attach a closed Z-axis scene");
        }
        boolean alreadyAttached = getGameWindowComponentTreeNode() != null;
        super.addToGameWindowComponentTree(parent);
        if (alreadyAttached) {
            return;
        }

        // Insertion order differs from Z order for both rendering and input.
        addLayer(1000, 250, 200, 300, 150, "0.91,0.67,0.24,1");
        addLayer(10, 100, 100, 500, 300, "0.12,0.47,0.49,1");
        addLayer(20, 200, 200, 300, 200, "0.66,0.30,0.40,1");
        addLayer(0, 10, 10, 680, 480, "0.15,0.24,0.35,1");
    }

    private void addLayer(int z, int x, int y, int width, int height, String color) {
        Texture texture = getResourceManager().fetchResource(Texture.class, Texture.STRING_PURE_COLOR,
                "z-axis-layer-" + z, color);
        Panel layer = new Panel(getGameWindow(), texture) {
            @Override
            public boolean ifPosXInArea(float posX) {
                return posX >= getLeftPosX() && posX < getRightPosX();
            }

            @Override
            public boolean ifPosYInArea(float posY) {
                return posY >= getTopPosY() && posY < getBottomPosY();
            }
        };
        layer.setZ(z);
        layer.setLeftTopPosX(x);
        layer.setLeftTopPosY(y);
        layer.setWidth(width);
        layer.setHeight(height);
        layer.registerOnMouseButtonLeftDownCallback(event -> {
            if (lastClickedZ == null || lastClickedZ != z) {
                setClickedLayer(z);
            }
            if (!dispatchingMcpClick) {
                recordPhysicalClick(event);
            }
            return null;
        });
        layer.addToGameWindowComponentTree(getGameWindowComponentTreeNode());
    }

    private void recordPhysicalClick(MouseButtonEvent event) {
        // Rounding down preserves the hit for these integer-aligned panels.
        int x = (int) Math.floor(event.getMousePosX());
        int y = (int) Math.floor(event.getMousePosY());
        GameWindow window = getGameWindow();
        if (x >= 0 && x < window.getLogicWindowWidth() && y >= 0 && y < window.getLogicWindowHeight()) {
            bridge.record(CLICK, JSON.createObjectNode().put("x", x).put("y", y), state());
        }
    }

    private void setClickedLayer(Integer z) {
        lastClickedZ = z;
        selectionCaption.setText(z == null ? NO_SELECTION : "Clicked layer: Z = " + z);
    }

    @Override
    public boolean update() {
        bridge.drain();
        return true;
    }

    @Override
    public boolean draw() {
        Font font = Font.getDefaultFont();
        if (font != null && font.isInMemory()) {
            GameWindow window = getGameWindow();
            layersCaption.draw(window, font);
            selectionCaption.draw(window, font);
        }
        return true;
    }

    @Override
    public ObjectNode state() {
        ObjectNode state = JSON.createObjectNode().put("runtime", "native");
        state.putObject("viewport").put("width", getGameWindow().getLogicWindowWidth())
                .put("height", getGameWindow().getLogicWindowHeight());
        state.put("lastClickedZ", lastClickedZ);
        return state;
    }

    @Override
    public List<Command> commands() {
        ObjectNode schema = JSON.createObjectNode().put("type", "object").put("additionalProperties", false);
        schema.putArray("required").add("x").add("y");
        ObjectNode properties = schema.putObject("properties");
        properties.putObject("x").put("type", "integer").put("minimum", 0)
                .put("maximum", getGameWindow().getLogicWindowWidth() - 1);
        properties.putObject("y").put("type", "integer").put("minimum", 0)
                .put("maximum", getGameWindow().getLogicWindowHeight() - 1);
        return List.of(new Command(CLICK,
                "Left-click a position in the logical window when the physical left button is released", schema));
    }

    @Override
    public boolean supportsCommand(String name) {
        return CLICK.equals(name);
    }

    @Override
    public ObjectNode execute(String command, JsonNode arguments) {
        if (!CLICK.equals(command)) {
            throw new IllegalArgumentException("Unknown Z-axis example command: " + command);
        }
        if (arguments == null || !arguments.isObject() || arguments.size() != 2) {
            throw new IllegalArgumentException("ui_click expects x and y");
        }
        GameWindow window = getGameWindow();
        int x = coordinate(arguments.path("x"), window.getLogicWindowWidth());
        int y = coordinate(arguments.path("y"), window.getLogicWindowHeight());
        Integer previousZ = lastClickedZ;
        // AutomationBridge publishes the MCP command once it succeeds.
        dispatchingMcpClick = true;
        try {
            dispatchClick(window, x, y);
        } catch (RuntimeException | Error failure) {
            if (!Objects.equals(previousZ, lastClickedZ)) {
                setClickedLayer(previousZ);
            }
            throw failure;
        } finally {
            dispatchingMcpClick = false;
        }
        return state();
    }

    static void dispatchClick(GameWindow window, int x, int y) {
        var manager = window.getGameManager();
        var press = new MouseButtonEvent(window.getWindow(), GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, x, y);
        if (manager.getKeymap().isKeyDownRaw(press.getKeyRaw())) {
            throw new IllegalStateException("Release the left mouse button before using ui_click");
        }
        var release = new MouseButtonEvent(window.getWindow(), GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, x, y);
        try {
            press.apply(manager);
        } catch (RuntimeException | Error pressFailure) {
            try {
                release.apply(manager);
            } catch (RuntimeException | Error releaseFailure) {
                if (pressFailure != releaseFailure) {
                    pressFailure.addSuppressed(releaseFailure);
                }
            }
            throw pressFailure;
        }
        release.apply(manager);
    }

    static int coordinate(JsonNode value, int limit) {
        if (value.canConvertToInt() && value.canConvertToExactIntegral()) {
            int coordinate = value.intValue();
            if (coordinate >= 0 && coordinate < limit) {
                return coordinate;
            }
        }
        throw new IllegalArgumentException("ui_click coordinates must be integers inside the logical window");
    }

    @Override
    public byte[] screenshot() throws Exception {
        return prepareScreenshot().encodePng();
    }

    @Override
    public PreparedScreenshot prepareScreenshot() {
        GameWindow window = getGameWindow();
        if (!window.isFramebufferDrawable()) {
            throw new IllegalStateException("The game window has no drawable framebuffer");
        }
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        window.bindGlViewportToFullWindow();
        getGameWindowComponentTreeNode().draw();
        BufferedImage image = FramebufferCapture.readBackBuffer(window, false);
        return () -> DemoScreenshot.encodePng(image);
    }

    @Override
    public synchronized void close() {
        try (bridge) {
            // Release session ownership even if the component tree closes this scene.
        } finally {
            super.close();
        }
    }
}
