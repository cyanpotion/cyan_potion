package com.xenoamess.cyan_potion.demo.world;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTreeNode;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Button;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.InputBox;
import com.xenoamess.cyan_potion.base.io.input.gamepad.GamepadButtonEvent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.TextEvent;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseScrollEvent;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.steam.SteamTextureUtils;
import com.xenoamess.cyan_potion.base.visual.DrawTextStruct;
import com.xenoamess.cyan_potion.rpg_module.render.WalkingAnimation4DirsResource;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

import static com.xenoamess.cyan_potion.base.io.input.gamepad.JXInputGamepadData.JXINPUT_KEY_RIGHT;
import static com.xenoamess.cyan_potion.base.io.input.gamepad.JXInputGamepadData.JXINPUT_KEY_UP;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_D;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class WorldForDemoMenuTest {
    @TempDir
    Path resources;

    @Test
    void filtersKeyboardMovementWhileEditingTheFocusedTextBox() throws IOException {
        writeMap();
        try (var manager = new HeadlessManager()) {
            var world = startDemo(manager);
            manager.getKeymap().put("GLFW_KEY_D", "XENOAMESS_KEY_RIGHT");
            manager.getKeymap().put("GLFW_KEY_LEFT", "XENOAMESS_KEY_LEFT");
            manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
            manager.getKeymap().put("JXINPUT_KEY_UP", "XENOAMESS_KEY_UP");
            manager.getKeymap().put("JXINPUT_KEY_RIGHT", "XENOAMESS_KEY_RIGHT");
            var components = manager.getGameWindowComponentTree();
            var player = world.getPlayer();
            var input = world.getGameWindowComponentTreeNode().getChildren().stream()
                    .map(GameWindowComponentTreeNode::getGameWindowComponent)
                    .filter(InputBox.class::isInstance).map(InputBox.class::cast).findFirst().orElseThrow();

            components.update();
            assertTrue(input.isInFocusNow());
            float initialX = player.getCenterPosX();

            key(manager, GLFW_KEY_D, GLFW_PRESS);
            new TextEvent(0, "d").apply(manager);
            components.update();
            assertEquals("d", input.getContentString());
            assertEquals(1, input.getNowInsertPos());
            assertEquals(initialX, player.getCenterPosX());

            float initialY = player.getCenterPosY();
            new GamepadButtonEvent(0, JXINPUT_KEY_UP, GLFW_PRESS, null).apply(manager);
            components.update();
            assertEquals(initialX, player.getCenterPosX());
            assertTrue(player.getCenterPosY() < initialY);
            new GamepadButtonEvent(0, JXINPUT_KEY_UP, GLFW_RELEASE, null).apply(manager);

            new GamepadButtonEvent(0, JXINPUT_KEY_RIGHT, GLFW_PRESS, null).apply(manager);
            components.update();
            float positionAfterGamepad = player.getCenterPosX();
            assertTrue(positionAfterGamepad > initialX);
            new GamepadButtonEvent(0, JXINPUT_KEY_RIGHT, GLFW_RELEASE, null).apply(manager);
            components.update();
            assertEquals(positionAfterGamepad, player.getCenterPosX());
            key(manager, GLFW_KEY_D, GLFW_RELEASE);

            key(manager, GLFW_KEY_LEFT, GLFW_PRESS);
            components.update();
            assertEquals(0, input.getNowInsertPos());
            assertEquals(positionAfterGamepad, player.getCenterPosX());

            tapEscape(manager);
            components.update();
            assertFalse(input.isInFocusNow());
            assertFalse(world.getMenu().isShow());
            float positionAfterEditing = player.getCenterPosX();
            assertTrue(positionAfterEditing < positionAfterGamepad);

            mouse(manager, input, GLFW_PRESS);
            mouse(manager, input, GLFW_RELEASE);
            components.update();
            assertTrue(input.isInFocusNow());
            assertEquals(positionAfterEditing, player.getCenterPosX());
            key(manager, GLFW_KEY_LEFT, GLFW_RELEASE);
        }
    }

    @Test
    void keepsThePlayerStillWhileTheMenuConsumesMovementKeys() throws IOException {
        writeMap();
        try (var manager = new HeadlessManager()) {
            var world = startDemo(manager);
            manager.getKeymap().put("GLFW_KEY_D", "XENOAMESS_KEY_RIGHT");
            manager.getKeymap().put("GLFW_KEY_RIGHT", "XENOAMESS_KEY_RIGHT");
            var components = manager.getGameWindowComponentTree();
            var player = world.getPlayer();

            components.update();
            tapEscape(manager);
            components.update();
            assertFalse(world.getMenu().isShow());
            float startX = player.getCenterPosX();
            key(manager, GLFW_KEY_D, GLFW_PRESS);
            components.update();
            float beforeMenu = player.getCenterPosX();
            assertTrue(beforeMenu > startX);

            tapEscape(manager);
            assertTrue(world.getMenu().isShow());
            components.update();
            float whileHolding = player.getCenterPosX();

            key(manager, GLFW_KEY_D, GLFW_RELEASE);
            key(manager, GLFW_KEY_RIGHT, GLFW_PRESS);
            components.update();
            float whilePressing = player.getCenterPosX();

            tapEscape(manager);
            assertFalse(world.getMenu().isShow());
            components.update();
            assertAll(
                    () -> assertEquals(beforeMenu, whileHolding, "A held movement key cannot move behind the menu"),
                    () -> assertEquals(whileHolding, whilePressing, "A new movement key cannot move behind the menu"),
                    () -> assertTrue(player.getCenterPosX() > whilePressing));
        }
    }

    @Test
    void menuPreventsNewMouseFocusAndLetsExistingGesturesFinish() throws IOException {
        writeMap();
        try (var manager = new HeadlessManager()) {
            var world = startDemo(manager);
            manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
            var components = manager.getGameWindowComponentTree();
            var input = world.getGameWindowComponentTreeNode().getChildren().stream()
                    .map(GameWindowComponentTreeNode::getGameWindowComponent)
                    .filter(InputBox.class::isInstance).map(InputBox.class::cast).findFirst().orElseThrow();
            components.update();
            tapEscape(manager);
            components.update();
            tapEscape(manager);
            assertTrue(world.getMenu().isShow());
            assertFalse(input.isInFocusNow());

            mouse(manager, input, GLFW_PRESS);
            mouse(manager, input, GLFW_RELEASE);
            components.update();
            boolean focusBehindMenu = input.isInFocusNow();
            new TextEvent(0, "blocked").apply(manager);
            String textBehindMenu = input.getContentString();
            tapEscape(manager);

            assertAll(
                    () -> assertFalse(focusBehindMenu),
                    () -> assertEquals("", textBehindMenu),
                    () -> assertFalse(world.getMenu().isShow()));

            mouse(manager, input, GLFW_PRESS);
            mouse(manager, input, GLFW_RELEASE);
            components.update();
            assertTrue(input.isInFocusNow());
            new TextEvent(0, "allowed").apply(manager);
            assertEquals("allowed", input.getContentString());

            mouse(manager, input, GLFW_PRESS);
            assertTrue(input.getNowSelectStartPos() >= 0);
            tapEscape(manager);
            components.update();
            tapEscape(manager);
            assertTrue(world.getMenu().isShow());
            mouse(manager, input, GLFW_RELEASE);
            assertEquals(-1, input.getNowSelectStartPos());
        }
    }

    @Test
    void keepsTheUnderlyingButtonUnchangedUntilTheCursorReentersAfterTheMenuCloses() throws IOException {
        writeMap();
        try (var manager = new HeadlessManager()) {
            var world = startDemo(manager);
            var button = world.getGameWindowComponentTreeNode().getChildren().stream()
                    .map(GameWindowComponentTreeNode::getGameWindowComponent)
                    .filter(Button.class::isInstance).map(Button.class::cast).findFirst().orElseThrow();
            var initialIcon = button.getButtonPicture().getBindable();
            assertNotNull(initialIcon);

            moveCursor(manager, 250, 220);
            tapEscape(manager);
            manager.getGameWindowComponentTree().update();
            tapEscape(manager);
            assertTrue(world.getMenu().isShow());

            moveCursor(manager, 50, 50);
            moveCursor(manager, 250, 220);
            moveCursor(manager, 50, 50);
            assertEquals("DEMO", button.getButtonText());
            assertSame(initialIcon, button.getButtonPicture().getBindable());

            tapEscape(manager);
            manager.getGameWindowComponentTree().update();
            assertFalse(world.getMenu().isShow());
            assertEquals("DEMO", button.getButtonText());

            moveCursor(manager, 250, 220);
            moveCursor(manager, 50, 50);
            assertEquals("", button.getButtonText());
            assertSame(initialIcon, button.getButtonPicture().getBindable());

            moveCursor(manager, 250, 220);
            moveCursor(manager, 50, 50);
            assertEquals("LOL", button.getButtonText());
            assertNull(button.getButtonPicture().getBindable());

            moveCursor(manager, 250, 220);
            moveCursor(manager, 50, 50);
            assertEquals("DEMO", button.getButtonText());
            assertSame(initialIcon, button.getButtonPicture().getBindable());
        }
    }

    @Test
    void repositionsDemoWidgetsOnlyWhenTheLogicalViewportChanges() throws IOException {
        writeMap();
        try (var manager = new HeadlessManager()) {
            var world = startDemo(manager);
            var components = manager.getGameWindowComponentTree();
            var input = world.getGameWindowComponentTreeNode().getChildren().stream()
                    .map(GameWindowComponentTreeNode::getGameWindowComponent)
                    .filter(InputBox.class::isInstance).map(InputBox.class::cast).findFirst().orElseThrow();
            int initialLayoutReads = manager.avatarAnchorReads;
            assertEquals(320, input.getRightBottomPosX());
            assertEquals(240, input.getRightBottomPosY());

            for (int i = 0; i < 10; i++) {
                components.update();
            }
            assertEquals(initialLayoutReads, manager.avatarAnchorReads);

            manager.getGameWindow().setRealWindowSize(960, 720);
            components.update();
            assertEquals(initialLayoutReads, manager.avatarAnchorReads);
            assertEquals(320, input.getRightBottomPosX());
            assertEquals(240, input.getRightBottomPosY());

            manager.getGameWindow().setLogicWindowSize(640, 480);
            components.update();
            assertAll(
                    () -> assertEquals(initialLayoutReads + 1, manager.avatarAnchorReads),
                    () -> assertEquals(640, input.getRightBottomPosX()),
                    () -> assertEquals(480, input.getRightBottomPosY()),
                    () -> assertEquals(200, input.getWidth()),
                    () -> assertEquals(200, input.getHeight()));
            components.update();
            assertEquals(initialLayoutReads + 1, manager.avatarAnchorReads);
        }
    }

    @Test
    void reusesTheAvatarNameLayoutAtTheCurrentPictureAnchor() throws IOException {
        writeMap();
        try (var manager = new HeadlessManager()) {
            WalkingAnimation4DirsResource.PUT_WALKING_ANIMATION_4_DIRS_RESOURCE_LOADERS.apply(manager);
            var world = startDemo(manager);
            var components = manager.getGameWindowComponentTree();
            components.update();

            assertTrue(world.draw());
            var firstCaption = manager.lastCaption;
            assertEquals("RunSteamFirst", firstCaption.layout().getText());
            assertEquals(220, firstCaption.x());
            assertEquals(212.5f, firstCaption.y());
            assertEquals(25, firstCaption.height());

            assertTrue(world.draw());
            assertSame(firstCaption.layout(), manager.lastCaption.layout());

            int beforeResize = manager.avatarAnchorReads;
            manager.getGameWindow().setLogicWindowSize(640, 480);
            assertTrue(world.draw());
            assertAll(
                    () -> assertSame(firstCaption.layout(), manager.lastCaption.layout()),
                    () -> assertEquals(540, manager.lastCaption.x()),
                    () -> assertEquals(212.5f, manager.lastCaption.y()),
                    () -> assertEquals(25, manager.lastCaption.height()),
                    () -> assertEquals(beforeResize + 1, manager.avatarAnchorReads));

            components.update();
            assertEquals(beforeResize + 1, manager.avatarAnchorReads);
        }
    }

    @Test
    void routesClicksToTheResizedTextboxBeforeTheNextUpdateOrDraw() throws IOException {
        writeMap();
        try (var manager = new HeadlessManager()) {
            var world = startDemo(manager);
            manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
            var components = manager.getGameWindowComponentTree();
            var input = world.getGameWindowComponentTreeNode().getChildren().stream()
                    .map(GameWindowComponentTreeNode::getGameWindowComponent)
                    .filter(InputBox.class::isInstance).map(InputBox.class::cast).findFirst().orElseThrow();
            input.setContentString("AB");
            input.setNowInsertPos(0);
            components.update();
            int beforeResize = manager.avatarAnchorReads;

            manager.getGameWindow().setLogicWindowSize(640, 480);
            manager.eventListAdd(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 440, 280));
            manager.eventListAdd(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, 440, 280));
            manager.eventListAdd(new TextEvent(0, "x"));
            manager.solveEvents();
            boolean newPositionFocused = input.isWillStillInFocus();

            manager.eventListAdd(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 160, 80));
            manager.eventListAdd(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, 160, 80));
            manager.solveEvents();

            assertAll(
                    () -> assertEquals("xAB", input.getContentString()),
                    () -> assertTrue(newPositionFocused),
                    () -> assertFalse(input.isWillStillInFocus()),
                    () -> assertEquals(640, input.getRightBottomPosX()),
                    () -> assertEquals(480, input.getRightBottomPosY()),
                    () -> assertEquals(beforeResize + 1, manager.avatarAnchorReads));
        }
    }

    @Test
    void zoomsOnlyForVerticalScrollOutsideTheMenu() throws IOException {
        writeMap();
        try (var manager = new HeadlessManager()) {
            var world = startDemo(manager);
            var components = manager.getGameWindowComponentTree();
            components.update();
            tapEscape(manager);
            components.update();

            float initialScale = world.getScale();
            scroll(manager, 0, 1);
            float zoomed = world.getScale();
            var zoomedMatrix = world.getScaleMatrix4f();
            assertTrue(zoomed > initialScale);

            tapEscape(manager);
            assertTrue(world.getMenu().isShow());
            scroll(manager, 0, -1);
            float scaleBehindMenu = world.getScale();
            var matrixBehindMenu = world.getScaleMatrix4f();

            tapEscape(manager);
            assertFalse(world.getMenu().isShow());
            scroll(manager, 2, 0);
            var matrixAfterHorizontalScroll = world.getScaleMatrix4f();

            for (int i = 0; i < 100; i++) {
                scroll(manager, 0, 1);
            }
            assertEquals(WorldForDemo.MAX_SCALE, world.getScale());
            var matrixAtMaximum = world.getScaleMatrix4f();
            scroll(manager, 0, 1);
            var matrixPastMaximum = world.getScaleMatrix4f();
            scroll(manager, 0, -1);
            assertTrue(world.getScale() < WorldForDemo.MAX_SCALE);

            for (int i = 0; i < 100; i++) {
                scroll(manager, 0, -1);
            }
            assertEquals(WorldForDemo.MIN_SCALE, world.getScale());
            var matrixAtMinimum = world.getScaleMatrix4f();
            scroll(manager, 0, -1);

            assertAll(
                    () -> assertEquals(zoomed, scaleBehindMenu),
                    () -> assertSame(zoomedMatrix, matrixBehindMenu),
                    () -> assertSame(matrixBehindMenu, matrixAfterHorizontalScroll),
                    () -> assertSame(matrixAtMaximum, matrixPastMaximum),
                    () -> assertSame(matrixAtMinimum, world.getScaleMatrix4f()));
        }
    }

    @Test
    void scalesByTheFullVerticalScrollOffsetFromTheWindowCallback() throws IOException {
        writeMap();
        try (var grouped = new HeadlessManager(); var split = new HeadlessManager()) {
            WorldForDemo combined = startDemo(grouped);
            WorldForDemo separate = startDemo(split);
            float initialScale = combined.getScale();

            dispatchScroll(grouped, 0, 2);
            dispatchScroll(split, 0, 1);
            dispatchScroll(split, 0, 1);
            assertAll(
                    () -> assertEquals(initialScale + 0.2f, combined.getScale(), 0.00001f),
                    () -> assertEquals(separate.getScale(), combined.getScale(), 0.00001f),
                    () -> assertEquals(combined.getScale(), combined.getScaleMatrix4f().m00()));

            dispatchScroll(grouped, 5, -0.25);
            assertEquals(initialScale + 0.175f, combined.getScale(), 0.00001f);
            assertEquals(combined.getScale(), combined.getScaleMatrix4f().m00());
            var currentMatrix = combined.getScaleMatrix4f();
            for (double vertical : new double[]{0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
                dispatchScroll(grouped, 5, vertical);
                assertSame(currentMatrix, combined.getScaleMatrix4f());
            }

            dispatchScroll(grouped, 0, Double.MAX_VALUE);
            assertEquals(WorldForDemo.MAX_SCALE, combined.getScale());
            dispatchScroll(grouped, 0, -Double.MAX_VALUE);
            assertEquals(WorldForDemo.MIN_SCALE, combined.getScale());
            assertEquals(combined.getScale(), combined.getScaleMatrix4f().m00());
        }
    }

    private static void dispatchScroll(GameManager manager, double horizontal, double vertical) {
        manager.getCallbackManager().getScrollCallback().invoke(0, horizontal, vertical);
        manager.solveEvents();
    }

    @Test
    void drawsTheOpenMenuAcrossTheCurrentLogicalViewport() throws IOException {
        writeMap();
        try (var manager = new HeadlessManager()) {
            var menu = startDemo(manager).getMenu();
            var components = manager.getGameWindowComponentTree();
            components.update();
            tapEscape(manager);
            components.update();
            tapEscape(manager);
            assertTrue(menu.isShow());

            assertTrue(menu.draw());
            var initial = new SubmittedPicture(160, 120, 320, 240);
            assertEquals(initial, manager.lastPicture);

            manager.getGameWindow().setRealWindowSize(960, 720);
            assertTrue(menu.draw());
            assertEquals(initial, manager.lastPicture);

            manager.getGameWindow().setLogicWindowSize(640, 480);
            assertTrue(menu.draw());
            assertEquals(new SubmittedPicture(320, 240, 640, 480), manager.lastPicture);

            manager.getGameWindow().setLogicWindowSize(240, 160);
            assertTrue(menu.draw());
            assertEquals(new SubmittedPicture(120, 80, 240, 160), manager.lastPicture);
        }
    }

    private WorldForDemo startDemo(HeadlessManager manager) {
        GameSettings settings = new GameSettings(null);
        settings.setDefaultResourcesFolderPath(resources.toUri().toString());
        settings.setIconFilePath(resources.resolve("icon.png").toUri().toString());
        manager.getDataCenter().setGameSettings(settings);
        manager.setTimeToLastUpdate(1.0 / 60);
        Texture.PUT_TEXTURE_LOADERS.apply(manager);
        SteamTextureUtils.PUT_TEXTURE_LOADER_STEAM_AVATAR.apply(manager);
        manager.getKeymap().put("GLFW_KEY_ESCAPE", "XENOAMESS_KEY_ESCAPE");
        var components = manager.getGameWindowComponentTree();
        components.init();
        var world = new WorldForDemo(manager.getGameWindow());
        world.addToGameWindowComponentTree(components.getRoot());
        return world;
    }

    private void writeMap() throws IOException {
        Path data = Files.createDirectories(resources.resolve("www/data"));
        Files.writeString(data.resolve("System.json"), "{\"startMapId\":1,\"startX\":2,\"startY\":2}");
        Files.writeString(data.resolve("MapInfos.json"), "[null,{\"id\":1,\"name\":\"Field\"}]");
        Files.writeString(data.resolve("Tilesets.json"),
                "[null,{\"id\":1,\"tilesetNames\":[\"\",\"\",\"\",\"\",\"\",\"\",\"\",\"\",\"\"]}]");
        String tiles = String.join(",", Collections.nCopies(25, "0"));
        Files.writeString(data.resolve("Map001.json"), """
                {"width":5,"height":5,"tilesetId":1,"data":[%s],"events":[null]}
                """.formatted(tiles));
    }

    private static void tapEscape(GameManager manager) {
        key(manager, GLFW_KEY_ESCAPE, GLFW_PRESS);
        key(manager, GLFW_KEY_ESCAPE, GLFW_RELEASE);
    }

    private static void key(GameManager manager, int key, int action) {
        new KeyboardEvent(0, key, 0, action, 0).apply(manager);
    }

    private static void moveCursor(GameManager manager, float x, float y) {
        var window = manager.getGameWindow();
        window.setMousePosX(x);
        window.setMousePosY(y);
        manager.getGameWindowComponentTree().update();
    }

    private static void scroll(GameManager manager, double horizontal, double vertical) {
        new MouseScrollEvent(0, horizontal, vertical).apply(manager);
    }

    private static void mouse(GameManager manager, InputBox input, int action) {
        new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, action, 0,
                input.getCenterPosX(), input.getCenterPosY()).apply(manager);
    }

    private record SubmittedPicture(float x, float y, float width, float height) {
    }

    private record SubmittedCaption(DrawTextStruct layout, float x, float y, float height) {
    }

    private static final class HeadlessManager extends GameManager {
        private SubmittedPicture lastPicture;
        private SubmittedCaption lastCaption;
        private final GameWindow window = new GameWindow(this) {
            @Override
            public float getRightTopPosX() {
                avatarAnchorReads++;
                return super.getRightTopPosX();
            }

            @Override
            public void pollEvents() {
            }

            @Override
            public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                                   float width, float height, Model model, Vector4fc colorScale,
                                                   float rotateRadius) {
                lastPicture = new SubmittedPicture(centerPosX, centerPosY, width, height);
            }

            @Override
            public void drawTextCenter(DrawTextStruct layout, float centerPosX, float centerPosY, float height) {
                lastCaption = new SubmittedCaption(layout, centerPosX, centerPosY, height);
            }
        };
        private int avatarAnchorReads;

        private HeadlessManager() {
            window.setLogicWindowSize(320, 240);
            window.setRealWindowSize(320, 240);
        }

        @Override
        public GameWindow getGameWindow() {
            return window;
        }
    }
}
