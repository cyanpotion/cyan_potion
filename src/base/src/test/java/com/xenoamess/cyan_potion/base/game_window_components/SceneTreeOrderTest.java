package com.xenoamess.cyan_potion.base.game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Button;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.EventProcessor;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Panel;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.SingleContentPanel;
import com.xenoamess.cyan_potion.base.game_window_components.zsupport.CoordinateSystemMode;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;

class SceneTreeOrderTest {
    @Test
    void cachesChildrenAndReordersRenderingAndInputWhenZChanges() {
        GameManager manager = new GameManager();
        GameWindow window = new GameWindow(manager);
        var tree = new GameWindowComponentTree(manager, new TestComponent(window));
        var root = tree.getRoot();
        root.getGameWindowComponent().setCoordinateSystemMode(CoordinateSystemMode.Z_AXIS_MODE);
        List<String> calls = new ArrayList<>();
        Probe front = new Probe(window, "front", 2, calls);
        Probe back = new Probe(window, "back", -2, calls);
        Probe tied = new Probe(window, "tied", 2, calls);
        var frontNode = root.newNode(front);
        var backNode = root.newNode(back);
        var tiedNode = root.newNode(tied);

        assertSame(root.getChildren(), root.getChildren());
        var firstDrawOrder = root.getSortedChildren();
        assertSame(firstDrawOrder, root.getSortedChildren());
        assertThrows(UnsupportedOperationException.class, firstDrawOrder::clear);
        tree.draw();
        tree.process(new Pulse());
        assertEquals(List.of("draw back", "draw front", "draw tied", "input front"), calls);

        calls.clear();
        back.setZ(3);
        tree.draw();
        tree.process(new Pulse());
        assertEquals(List.of("draw front", "draw tied", "draw back", "input back"), calls);
        assertEquals(List.of(backNode, frontNode, tiedNode), firstDrawOrder);
        assertEquals(List.of(frontNode, tiedNode, backNode), root.getSortedChildren());

        calls.clear();
        backNode.close();
        tree.process(new Pulse());
        assertEquals(List.of("input front"), calls);
        assertEquals(2, root.getChildren().size());
    }

    @Test
    void buildsDrawAndInputOrdersWithOneReadPerChildAndFloatOrdering() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            var component = new TestComponent(window);
            component.setCoordinateSystemMode(CoordinateSystemMode.Z_AXIS_MODE);
            try (var tree = new GameWindowComponentTree(manager, component)) {
                float[] depths = {Float.NEGATIVE_INFINITY, -Float.MAX_VALUE, -0.0f, 0.0f,
                        Float.MIN_VALUE, Float.POSITIVE_INFINITY, Float.intBitsToFloat(0xffc00001), Float.NaN};
                int[] insertionOrder = {3, 6, 1, 4, 5, 2, 7, 0};
                var nodesByZ = new GameWindowComponentTreeNode[depths.length];
                var inputOrder = new ArrayList<Integer>();
                var zReads = new int[depths.length];
                for (int index : insertionOrder) {
                    var child = new TestComponent(window) {
                        @Override
                        public float getZ() {
                            zReads[index]++;
                            return super.getZ();
                        }

                        @Override
                        public boolean preProcess(Event event) {
                            inputOrder.add(index);
                            return false;
                        }
                    };
                    child.setZ(depths[index]);
                    nodesByZ[index] = tree.getRoot().newNode(child);
                }

                var drawOrder = tree.getRoot().getSortedChildren();
                assertEquals(nodesByZ.length, drawOrder.size());
                for (int index = 0; index < nodesByZ.length; index++) {
                    assertSame(nodesByZ[index], drawOrder.get(index));
                    assertEquals(1, zReads[index]);
                }
                tree.process(new Pulse());
                assertEquals(List.of(6, 7, 5, 4, 3, 2, 1, 0), inputOrder);
            }
        }
    }

    @Test
    void leafIndexTracksNodeIdentityAcrossChildrenAndGeometryChanges() {
        var manager = new GameManager();
        var window = new GameWindow(manager);
        var tree = new GameWindowComponentTree(manager, new TestComponent(window));
        var root = tree.getRoot();
        var parent = root.newNode(new TestComponent(window));
        var component = new TestComponent(window);
        var leaf = parent.newNode(component);
        assertSame(leaf, tree.leafNodesFirst());

        component.setSize(120, 50);
        component.setZ(20);
        leaf.close();
        assertSame(parent, tree.leafNodesFirst());

        parent.close();
        assertSame(root, tree.leafNodesFirst());
        tree.close();
        assertNull(tree.leafNodesFirst());
    }

    @Test
    void detachedBranchDoesNotIndexLeavesUntilItIsReattached() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            List<String> calls = new ArrayList<>();
            try (var tree = new GameWindowComponentTree(manager, new TestComponent(window))) {
                var parent = tree.getRoot().newNode(new TestComponent(window));
                var branch = parent.newNode(new TestComponent(window));
                var leaf = branch.newNode(new Probe(window, "original", 1, calls));
                assertSame(leaf, tree.leafNodesFirst());

                parent.childrenRemove(branch);
                var indexAfterDetach = tree.leafNodesFirst();
                var added = new Probe(window, "added", 2, calls) {
                    @Override
                    public boolean update() {
                        calls.add("update added");
                        return true;
                    }
                };
                var addedLeaf = leaf.newNode(added);
                var indexAfterOfflineAdd = tree.leafNodesFirst();
                tree.update();
                tree.draw();
                tree.process(new Pulse());
                var detachedCalls = List.copyOf(calls);

                parent.childrenAdd(branch);
                tree.update();
                tree.draw();
                tree.process(new Pulse());

                assertAll(
                        () -> assertSame(parent, indexAfterDetach),
                        () -> assertSame(parent, indexAfterOfflineAdd),
                        () -> assertEquals(List.of(), detachedCalls),
                        () -> assertSame(branch, parent.getChildren().get(0)),
                        () -> assertSame(addedLeaf, tree.leafNodesFirst()),
                        () -> assertEquals(List.of("update added", "draw original", "draw added", "input added"), calls));
            }
        }
    }

    @Test
    void closingTheLastLeafOfADetachedBranchDoesNotIndexThatBranch() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            try (var tree = new GameWindowComponentTree(manager, new TestComponent(window))) {
                var parent = tree.getRoot().newNode(new TestComponent(window));
                var branch = parent.newNode(new TestComponent(window));
                var leaf = branch.newNode(new TestComponent(window));

                parent.childrenRemove(branch);
                leaf.close();
                var indexAfterOfflineClose = tree.leafNodesFirst();

                parent.childrenAdd(branch);
                var indexAfterReattach = tree.leafNodesFirst();
                branch.close();

                assertAll(
                        () -> assertSame(parent, indexAfterOfflineClose),
                        () -> assertSame(branch, indexAfterReattach),
                        () -> assertSame(parent, tree.leafNodesFirst()),
                        () -> assertFalse(leaf.isAlive()),
                        () -> assertFalse(branch.isAlive()));
            }
        }
    }

    @Test
    void closesAndDetachesEveryNodeAfterComponentCleanupFails() {
        var manager = new GameManager();
        var window = new GameWindow(manager);
        var tree = new GameWindowComponentTree(manager, new TestComponent(window));
        var root = tree.getRoot();
        var primary = new IllegalStateException("first close failed");
        var secondary = new AssertionError("second close failed");
        List<String> calls = new ArrayList<>();
        var parent = root.newNode(new TestComponent(window) {
            @Override
            public void close() {
                calls.add("parent");
                super.close();
            }
        });
        var first = parent.newNode(new TestComponent(window) {
            @Override
            public void close() {
                calls.add("first");
                throw primary;
            }
        });
        var second = parent.newNode(new TestComponent(window) {
            @Override
            public void close() {
                calls.add("second");
                throw secondary;
            }
        });
        var grandchild = first.newNode(new TestComponent(window) {
            @Override
            public void close() {
                calls.add("grandchild");
                super.close();
            }
        });

        assertSame(primary, assertThrows(IllegalStateException.class, parent::close));
        assertEquals(List.of(secondary), List.of(primary.getSuppressed()));
        assertEquals(List.of("grandchild", "first", "second", "parent"), calls);
        for (var node : List.of(parent, first, second, grandchild)) {
            assertFalse(node.isAlive());
            assertFalse(node.getGameWindowComponent().isAlive());
            assertEquals(List.of(), node.getChildren());
        }
        assertEquals(List.of(root), tree.getAllNodes());
        assertSame(root, tree.leafNodesFirst());

        parent.close();
        tree.close();
        assertEquals(List.of("grandchild", "first", "second", "parent"), calls);
        assertNull(tree.leafNodesFirst());
    }

    @Test
    void closingAPanelClosesMountedAndUnattachedContentOnce() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            try (var tree = new GameWindowComponentTree(manager, new TestComponent(window))) {
                List<String> calls = new ArrayList<>();
                var panel = new Panel(window);
                var panelNode = tree.getRoot().newNode(panel);
                var mounted = closeProbe(window, calls, "mounted", () -> { });
                var unattached = closeProbe(window, calls, "unattached", () -> { });
                panel.addContent(mounted);
                panel.getContents().add(unattached);
                panel.getContents().add(unattached);

                panel.close();
                panel.close();
                assertThrows(IllegalStateException.class, () -> panel.addContent(new TestComponent(window)));

                assertAll(
                        () -> assertEquals(List.of("mounted", "unattached"), calls),
                        () -> assertEquals(List.of(), panel.getContents()),
                        () -> assertFalse(panel.isAlive()),
                        () -> assertFalse(panelNode.isAlive()),
                        () -> assertEquals(List.of(tree.getRoot()), tree.getAllNodes()));
            }
        }
    }

    @Test
    void closingAPanelContinuesAcrossSubtreeAndUnattachedFailures() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            try (var tree = new GameWindowComponentTree(manager, new TestComponent(window))) {
                var primary = new IllegalStateException("mounted close failed");
                var secondary = new AssertionError("unattached close failed");
                List<String> calls = new ArrayList<>();
                var panel = new Panel(window);
                var panelNode = tree.getRoot().newNode(panel);
                panel.addContent(closeProbe(window, calls, "failing mounted", () -> { throw primary; }));
                panel.addContent(closeProbe(window, calls, "healthy mounted", () -> { }));
                panel.getContents().add(closeProbe(window, calls, "failing unattached", () -> { throw secondary; }));
                panel.getContents().add(closeProbe(window, calls, "healthy unattached", () -> { }));

                assertSame(primary, assertThrows(IllegalStateException.class, panel::close));

                assertAll(
                        () -> assertEquals(List.of(secondary), List.of(primary.getSuppressed())),
                        () -> assertEquals(List.of("failing mounted", "healthy mounted",
                                "failing unattached", "healthy unattached"), calls),
                        () -> assertEquals(List.of(), panel.getContents()),
                        () -> assertFalse(panel.isAlive()),
                        () -> assertFalse(panelNode.isAlive()),
                        () -> assertEquals(List.of(tree.getRoot()), tree.getAllNodes()));
            }
        }
    }

    private static TestComponent closeProbe(GameWindow window, List<String> calls, String name, Runnable cleanup) {
        return new TestComponent(window) {
            @Override
            public void close() {
                calls.add(name);
                cleanup.run();
                super.close();
            }
        };
    }

    @Test
    void clearingPanelContentDetachesEveryMemberWhenCloseCallbacksFail() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            try (var tree = new GameWindowComponentTree(manager, new TestComponent(window))) {
                var panel = new Panel(window);
                tree.getRoot().newNode(panel);
                var primary = new IllegalStateException("first close failed");
                var secondary = new AssertionError("second close failed");
                var throwOnClose = new AtomicBoolean(true);
                List<String> calls = new ArrayList<>();
                var first = closeProbe(window, calls, "first close", () -> {
                    if (throwOnClose.get()) {
                        throw primary;
                    }
                });
                var second = closeProbe(window, calls, "second close", () -> {
                    if (throwOnClose.get()) {
                        throw secondary;
                    }
                });
                var last = closeProbe(window, calls, "last close", () -> { });
                last.registerProcessor(Pulse.class, input -> {
                    calls.add("old input");
                    return null;
                });
                panel.addContent(first);
                panel.addContent(second);
                panel.addContent(last);

                var failure = assertThrows(IllegalStateException.class, panel::clearContents);
                throwOnClose.set(false);
                tree.process(new Pulse());

                assertAll(
                        () -> assertSame(primary, failure),
                        () -> assertEquals(List.of(secondary), List.of(failure.getSuppressed())),
                        () -> assertEquals(List.of("first close", "second close", "last close"), calls),
                        () -> assertEquals(List.of(), panel.getContents()),
                        () -> assertFalse(first.getGameWindowComponentTreeNode().isAlive()),
                        () -> assertFalse(second.getGameWindowComponentTreeNode().isAlive()),
                        () -> assertFalse(last.getGameWindowComponentTreeNode().isAlive()));
            }
        }
    }

    @Test
    void clearingPanelContentKeepsNewMembersAddedByCloseCallbacks() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            try (var tree = new GameWindowComponentTree(manager, new TestComponent(window))) {
                var panel = new Panel(window);
                tree.getRoot().newNode(panel);
                List<String> calls = new ArrayList<>();
                var replacement = new TestComponent(window);
                replacement.registerProcessor(Pulse.class, input -> {
                    calls.add("replacement input");
                    return null;
                });
                var first = closeProbe(window, calls, "first close", () -> panel.addContent(replacement));
                var second = closeProbe(window, calls, "second close", () -> { });
                panel.addContent(first);
                panel.addContent(second);

                panel.clearContents();
                tree.process(new Pulse());

                assertAll(
                        () -> assertEquals(List.of(replacement), panel.getContents()),
                        () -> assertEquals(List.of("first close", "second close", "replacement input"), calls),
                        () -> assertFalse(first.getGameWindowComponentTreeNode().isAlive()),
                        () -> assertFalse(second.getGameWindowComponentTreeNode().isAlive()));
            }
        }
    }

    @Test
    void replacingSinglePanelContentKeepsOnlyTheReplacementAddedByCleanup() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            try (var panel = new SingleContentPanel(window)) {
                var callbackReplacement = new TestComponent(window);
                var requestedReplacement = new TestComponent(window);
                var original = new TestComponent(window) {
                    @Override
                    public void close() {
                        assertTrue(panel.addContent(callbackReplacement));
                        super.close();
                    }
                };
                assertTrue(panel.addContent(original));

                assertFalse(panel.addContent(requestedReplacement));
                assertEquals(List.of(callbackReplacement), panel.getContents());
                assertNull(requestedReplacement.getGameWindowComponentTreeNode());

                assertTrue(panel.addContent(requestedReplacement));
                assertEquals(List.of(requestedReplacement), panel.getContents());
                assertFalse(callbackReplacement.getGameWindowComponentTreeNode().isAlive());
            }
        }
    }

    @Test
    void cannotAttachDuringTreeClose() {
        var manager = new GameManager();
        var window = new GameWindow(manager);
        var tree = new GameWindowComponentTree(manager, new TestComponent(window));
        var root = tree.getRoot();
        var unattached = new TestComponent(window);
        root.newNode(new TestComponent(window) {
            @Override
            public void close() {
                assertThrows(IllegalStateException.class, () -> root.newNode(unattached));
                super.close();
            }
        });

        tree.close();
        assertNull(unattached.getGameWindowComponentTreeNode());
        assertEquals(List.of(), root.getChildren());
        assertNull(tree.leafNodesFirst());
    }

    @Test
    void closingAComponentDirectlyDoesNotReenterItsOverride() {
        var manager = new GameManager();
        var window = new GameWindow(manager);
        var tree = new GameWindowComponentTree(manager, new TestComponent(window));
        List<String> calls = new ArrayList<>();
        var component = new TestComponent(window) {
            @Override
            public void close() {
                calls.add("component before");
                super.close();
                calls.add("component after");
            }
        };
        var parent = tree.getRoot().newNode(component);
        var child = parent.newNode(new TestComponent(window) {
            @Override
            public void close() {
                calls.add("child");
                super.close();
            }
        });

        component.close();

        assertEquals(List.of("component before", "child", "component after"), calls);
        assertFalse(child.isAlive());
        assertFalse(parent.isAlive());
        assertEquals(List.of(tree.getRoot()), tree.getAllNodes());
        assertSame(tree.getRoot(), tree.leafNodesFirst());
    }

    @Test
    void legacyModeVisitsAllSiblingsAndKeepsFollowUpOrder() {
        var manager = new GameManager();
        var window = new GameWindow(manager);
        var tree = new GameWindowComponentTree(manager, new TestComponent(window));
        List<String> calls = new ArrayList<>();
        var first = new Probe(window, "first", 4, calls);
        var second = new Probe(window, "second", -4, calls);
        tree.getRoot().newNode(first);
        tree.getRoot().newNode(second);

        List<Event> output = new ArrayList<>(tree.process(new Pulse()));
        assertEquals(List.of(first.followUp, second.followUp), output);
        assertEquals(List.of("input first", "input second"), calls);
    }

    @Test
    void pausedSubtreeLeavesInputAvailableToItsParentInBothModes() {
        for (var mode : List.of(CoordinateSystemMode.LEGACY_MODE, CoordinateSystemMode.Z_AXIS_MODE)) {
            var manager = new GameManager();
            var window = new GameWindow(manager);
            List<String> calls = new ArrayList<>();
            var parent = new Probe(window, "parent", 0, calls);
            parent.setCoordinateSystemMode(mode);
            try (var tree = new GameWindowComponentTree(manager, parent)) {
                var page = tree.getRoot().newNode(new Probe(window, "page", 1, calls));
                var child = new Probe(window, "child", 2, calls);
                page.newNode(child);

                assertEquals(List.of(child.followUp), List.copyOf(tree.process(new Pulse())));
                assertEquals(List.of("input child"), calls);

                calls.clear();
                page.setEventDispatchEnabled(false);
                assertEquals(List.of(parent.followUp), List.copyOf(tree.process(new Pulse())));
                tree.draw();
                assertEquals(List.of("input parent", "draw parent", "draw page", "draw child"), calls);

                calls.clear();
                page.setEventDispatchEnabled(true);
                assertEquals(List.of(child.followUp), List.copyOf(tree.process(new Pulse())));
                assertEquals(List.of("input child"), calls);
            }
        }
    }

    @Test
    void pausingInPreprocessingSkipsTheCurrentPressAndLetsItReachTheParent() {
        for (var mode : CoordinateSystemMode.values()) {
            try (var manager = new GameManager()) {
                var window = mouseWindow(manager);
                List<String> calls = new ArrayList<>();
                var underlying = new TestComponent(window);
                underlying.setCoordinateSystemMode(mode);
                underlying.registerProcessor(MouseButtonEvent.class, event -> {
                    calls.add("underlying");
                    return null;
                });
                try (var tree = new GameWindowComponentTree(manager, underlying)) {
                    var pauseDuringPreprocess = new AtomicBoolean(true);
                    var page = tree.getRoot().newNode(new TestComponent(window) {
                        @Override
                        public boolean preProcess(Event event) {
                            if (pauseDuringPreprocess.get()) {
                                getGameWindowComponentTreeNode().setEventDispatchEnabled(false);
                            }
                            return false;
                        }
                    });
                    page.newNode(mouseButton(window, 0, event -> {
                        calls.add("page button");
                        return null;
                    }));

                    tree.process(mousePress());
                    var firstPress = List.copyOf(calls);
                    calls.clear();

                    pauseDuringPreprocess.set(false);
                    page.setEventDispatchEnabled(true);
                    tree.process(mousePress());

                    assertAll(
                            () -> assertEquals(List.of("underlying"), firstPress),
                            () -> assertEquals(List.of("page button"), calls));
                }
            }
        }
    }

    @Test
    void pausingFromAChildSkipsLaterControlsAndPreservesWhatWasConsumed() {
        for (var mode : CoordinateSystemMode.values()) {
            try (var manager = new GameManager()) {
                var window = mouseWindow(manager);
                List<String> calls = new ArrayList<>();
                var underlying = new TestComponent(window);
                underlying.setCoordinateSystemMode(mode);
                underlying.registerProcessor(MouseButtonEvent.class, event -> {
                    calls.add("underlying");
                    return null;
                });
                try (var tree = new GameWindowComponentTree(manager, underlying)) {
                    var pageComponent = new TestComponent(window);
                    pageComponent.registerProcessor(MouseButtonEvent.class, event -> {
                        calls.add("page");
                        return event;
                    });
                    var page = tree.getRoot().newNode(pageComponent);
                    var consume = new AtomicBoolean(false);
                    var followUp = new Pulse();
                    page.newNode(mouseButton(window, 20, event -> {
                        calls.add("switch");
                        page.setEventDispatchEnabled(false);
                        return consume.get() ? followUp : event;
                    }));
                    page.newNode(mouseButton(window, 10, event -> {
                        calls.add("overlapping button");
                        return event;
                    }));

                    tree.process(mousePress());
                    var passedThrough = List.copyOf(calls);
                    calls.clear();

                    page.setEventDispatchEnabled(true);
                    consume.set(true);
                    var produced = tree.process(mousePress());

                    assertAll(
                            () -> assertEquals(List.of("switch", "underlying"), passedThrough),
                            () -> assertEquals(List.of("switch"), calls),
                            () -> assertEquals(Set.of(followUp), produced));
                }
            }
        }
    }

    private static GameWindow mouseWindow(GameManager manager) {
        manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
        return new GameWindow(manager);
    }

    private static MouseButtonEvent mousePress() {
        return new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 30, 40);
    }

    private static Button mouseButton(GameWindow window, float z, EventProcessor<MouseButtonEvent> callback) {
        var button = new Button(window);
        button.init(10, 20, 80, 60);
        button.setZ(z);
        button.registerOnMouseButtonLeftDownCallback(callback);
        return button;
    }

    private static class TestComponent extends AbstractGameWindowComponent {
        TestComponent(GameWindow window) {
            super(window);
        }

        @Override
        protected void initProcessors() {
        }
    }

    private static class Probe extends TestComponent {
        private final String name;
        private final List<String> calls;
        private final Event followUp = new Pulse();

        Probe(GameWindow window, String name, float z, List<String> calls) {
            super(window);
            this.name = name;
            this.calls = calls;
            setZ(z);
            registerProcessor(Pulse.class, input -> {
                this.calls.add("input " + this.name);
                return followUp;
            });
        }

        @Override
        public boolean draw() {
            calls.add("draw " + name);
            return true;
        }
    }

    private static class Pulse implements Event {
        @Override
        public Set<Event> apply(GameManager gameManager) {
            return Set.of();
        }
    }
}
