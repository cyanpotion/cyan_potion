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

package com.xenoamess.cyan_potion.base.game_window_components.zsupport;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Button;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Panel;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.xenoamess.cyan_potion.base.game_window_components.zsupport.CoordinateSystemMode.LEGACY_MODE;
import static com.xenoamess.cyan_potion.base.game_window_components.zsupport.CoordinateSystemMode.Z_AXIS_MODE;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class ModeInheritanceTest {
    @Test
    void nestedTreeNodesInheritModeForDrawingAndInput() {
        assertNestedButtonsFollowAncestorMode(false);
    }

    @Test
    void nestedPanelContentsInheritModeForDrawingAndInput() {
        assertNestedButtonsFollowAncestorMode(true);
    }

    private static void assertNestedButtonsFollowAncestorMode(boolean usePanelContents) {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            var root = new Panel(window);
            var outer = new Panel(window);
            var inner = new Panel(window);
            try (var tree = new GameWindowComponentTree(manager, root)) {
                manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
                var calls = new ArrayList<String>();
                var front = new ButtonProbe(window, "front", 10, calls);
                var back = new ButtonProbe(window, "back", 0, calls);
                if (usePanelContents) {
                    root.addContent(outer);
                    outer.addContent(inner);
                    inner.addContent(front);
                    inner.addContent(back);
                } else {
                    var innerNode = tree.getRoot().newNode(outer).newNode(inner);
                    innerNode.newNode(front);
                    innerNode.newNode(back);
                }
                var legacyOrder = List.of("draw front", "draw back", "input front", "input back");
                var zOrder = List.of("draw back", "draw front", "input front");

                assertEquals(LEGACY_MODE, inner.getCoordinateSystemMode());
                assertEquals(LEGACY_MODE, inner.getEffectiveCoordinateSystemMode());
                assertEquals(legacyOrder, drawAndClick(tree, calls));

                root.setCoordinateSystemMode(Z_AXIS_MODE);
                assertAll(
                        () -> assertEquals(Z_AXIS_MODE, inner.getEffectiveCoordinateSystemMode()),
                        () -> assertEquals(zOrder, drawAndClick(tree, calls)));

                outer.setCoordinateSystemMode(LEGACY_MODE);
                assertEquals(LEGACY_MODE, inner.getEffectiveCoordinateSystemMode());
                assertEquals(legacyOrder, drawAndClick(tree, calls));

                outer.setCoordinateSystemMode(null);
                assertEquals(Z_AXIS_MODE, inner.getEffectiveCoordinateSystemMode());
                assertEquals(zOrder, drawAndClick(tree, calls));

                root.setCoordinateSystemMode(LEGACY_MODE);
                assertEquals(LEGACY_MODE, inner.getEffectiveCoordinateSystemMode());
                assertEquals(legacyOrder, drawAndClick(tree, calls));
            }
        }
    }

    @Test
    void unattachedComponentUsesItsOwnModeOrTheLegacyDefault() {
        try (var manager = new GameManager()) {
            var component = new Panel(new GameWindow(manager));
            assertEquals(LEGACY_MODE, component.getCoordinateSystemMode());
            assertEquals(LEGACY_MODE, component.getEffectiveCoordinateSystemMode());
            component.setCoordinateSystemMode(Z_AXIS_MODE);
            assertEquals(Z_AXIS_MODE, component.getCoordinateSystemMode());
            assertEquals(Z_AXIS_MODE, component.getEffectiveCoordinateSystemMode());
            component.setCoordinateSystemMode(null);
            assertEquals(LEGACY_MODE, component.getEffectiveCoordinateSystemMode());
        }
    }

    private static List<String> drawAndClick(GameWindowComponentTree tree, List<String> calls) {
        calls.clear();
        tree.draw();
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 20, 20));
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, 20, 20));
        return List.copyOf(calls);
    }

    private static final class ButtonProbe extends Button {
        private final String name;
        private final List<String> calls;

        private ButtonProbe(GameWindow window, String name, float z, List<String> calls) {
            super(window);
            this.name = name;
            this.calls = calls;
            setLeftTopPos(10, 10);
            setSize(60, 60);
            setZ(z);
            registerOnMouseButtonLeftDownCallback(event -> {
                calls.add("input " + name);
                return null;
            });
        }

        @Override
        public boolean ifVisibleThenDraw() {
            calls.add("draw " + name);
            return true;
        }
    }
}
