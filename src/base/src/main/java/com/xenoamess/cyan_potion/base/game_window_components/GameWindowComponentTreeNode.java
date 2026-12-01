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

package com.xenoamess.cyan_potion.base.game_window_components;

import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.game_window_components.zsupport.CoordinateSystemMode;
import com.xenoamess.cyan_potion.base.game_window_components.zsupport.ZIndexSorter;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.AbstractControllableGameWindowComponent;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * <p>GameWindowComponentTreeNode class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode
@ToString
public class GameWindowComponentTreeNode implements Closeable {
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final GameWindowComponentTree gameWindowComponentTree;

    @Getter
    private final GameWindowComponentTreeNode parent;

    @Getter
    private final AbstractGameWindowComponent gameWindowComponent;

    @Getter
    private final int depth;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final List<GameWindowComponentTreeNode> children =
            new ArrayList<>();

    private final AtomicBoolean alive = new AtomicBoolean(true);

    // Guarded by children after construction.
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean attachedToRoot;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile boolean eventDispatchEnabled = true;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile List<GameWindowComponentTreeNode> childSnapshot;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile ZOrder zOrder;

    private record ZOrder(List<GameWindowComponentTreeNode> draw, List<GameWindowComponentTreeNode> input) {
    }

    /**
     * <p>Constructor for GameWindowComponentTreeNode.</p>
     *
     * @param gameWindowComponentTree gameWindowComponentTree
     * @param parent                  parent
     * @param gameWindowComponent     gameWindowComponent
     */
    protected GameWindowComponentTreeNode(GameWindowComponentTree gameWindowComponentTree,
                                          GameWindowComponentTreeNode parent,
                                          AbstractGameWindowComponent gameWindowComponent) {
        super();
        this.gameWindowComponentTree = gameWindowComponentTree;
        this.gameWindowComponent = gameWindowComponent;
        this.parent = parent;
        this.depth = parent == null ? 0 : parent.getDepth() + 1;
        if (parent == null) {
            var window = gameWindowComponent.getGameWindow();
            if (window != null && window.getGameManager() != gameWindowComponentTree.getGameManager()) {
                throw new IllegalArgumentException("The root window belongs to a different game manager");
            }
            attachedToRoot = true;
            gameWindowComponent.attachToTreeNode(this);
            return;
        }
        if (parent.gameWindowComponentTree != gameWindowComponentTree) {
            throw new IllegalArgumentException("The parent belongs to a different scene tree");
        }
        if (gameWindowComponent.getGameWindow() != parent.gameWindowComponent.getGameWindow()) {
            throw new IllegalArgumentException("The component belongs to a different game window");
        }
        synchronized (parent.children) {
            parent.requireOpenForChild();
            attachedToRoot = parent.attachedToRoot;
            gameWindowComponent.attachToTreeNode(this);
            if (attachedToRoot) {
                gameWindowComponentTree.leafNodesRemove(parent);
                gameWindowComponentTree.leafNodesAdd(this);
            }
            parent.appendChild(this);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        close(true);
    }

    void closeFromComponent() {
        close(false);
    }

    private void close(boolean closeComponent) {
        List<GameWindowComponentTreeNode> closingChildren;
        synchronized (children) {
            if (!alive.compareAndSet(true, false)) {
                return;
            }
            closingChildren = getChildren();
        }

        Throwable failure = null;
        for (GameWindowComponentTreeNode child : closingChildren) {
            try {
                child.close();
            } catch (RuntimeException | Error childFailure) {
                failure = collectCloseFailure(failure, childFailure);
            }
        }
        try {
            if (closeComponent) {
                gameWindowComponent.close();
            }
        } catch (RuntimeException | Error componentFailure) {
            failure = collectCloseFailure(failure, componentFailure);
        } finally {
            gameWindowComponent.setAlive(false);
            detachClosedNode();
        }

        if (failure instanceof RuntimeException runtimeFailure) {
            throw runtimeFailure;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }

    private static Throwable collectCloseFailure(Throwable first, Throwable next) {
        if (first == null) {
            return next;
        }
        if (first != next) {
            first.addSuppressed(next);
        }
        return first;
    }

    private void detachClosedNode() {
        setSubtreeAttachedToRoot(false);
        if (parent != null) {
            parent.childrenRemove(this);
        }
    }

    /**
     * <p>update.</p>
     */
    public void update() {
        if (!isAlive()) {
            return;
        }
        for (GameWindowComponentTreeNode child : getChildren()) {
            child.update();
        }
        if (isAlive()) {
            getGameWindowComponent().update();
        }
    }

    /**
     * <p>draw.</p>
     * <p>
     * When in Z_AXIS_MODE, children are drawn in Z coordinate order (low to high).
     * When in LEGACY_MODE, children are drawn in tree traversal order.
     * </p>
     */
    public void draw() {
        if (!isAlive()) {
            return;
        }
        getGameWindowComponent().draw();
        List<GameWindowComponentTreeNode> childrenToDraw = usesZOrder() ? getSortedChildren() : getChildren();
        for (GameWindowComponentTreeNode child : childrenToDraw) {
            child.draw();
        }
    }

    public boolean preProcess(final Set<Event> res, final Event event) {
        return this.getGameWindowComponent().preProcess(event);
    }

    /**
     * Enables event dispatch to this node and its descendants.
     *
     * @param enabled whether the subtree receives events
     */
    public void setEventDispatchEnabled(boolean enabled) {
        this.eventDispatchEnabled = enabled;
    }

    /**
     * Dispatches an event to this subtree of live nodes with event dispatch enabled. The component's
     * {@link AbstractGameWindowComponent#preProcess(Event) preprocessor} can consume it before traversal.
     * <p>
     * In {@link CoordinateSystemMode#LEGACY_MODE}, visits all children in insertion order.
     * In {@link CoordinateSystemMode#Z_AXIS_MODE}, visits children from highest to lowest Z
     * and stops at the first child that consumes the event. The component's ordinary processor
     * runs only if no child consumed it and this node can still dispatch events.
     *
     * @param res   collects follow-up events produced by the processors
     * @param event the event to dispatch
     * @return whether this subtree consumed the event
     */
    public boolean process(final Set<Event> res, final Event event) {
        if (!canDispatchEvents()) {
            return false;
        }
        if (this.preProcess(res, event)) {
            return true;
        }
        if (!canDispatchEvents()) {
            return false;
        }

        boolean zOrdered = usesZOrder();
        List<GameWindowComponentTreeNode> childrenToProcess = zOrdered ? getZOrder().input() : getChildren();
        boolean consumed = false;
        for (GameWindowComponentTreeNode child : childrenToProcess) {
            if (!canDispatchEvents()) {
                return consumed;
            }
            if (child.process(res, event)) {
                if (zOrdered) {
                    return true;
                }
                consumed = true;
            }
        }
        if (consumed || !canDispatchEvents()) {
            return consumed;
        }
        Event result = getGameWindowComponent().process(event);
        if (result == event) {
            return false;
        }
        if (result != null) {
            res.add(result);
        }
        return true;
    }

    private boolean canDispatchEvents() {
        return isAlive() && eventDispatchEnabled;
    }

    private boolean usesZOrder() {
        return getGameWindowComponent().getEffectiveCoordinateSystemMode() == CoordinateSystemMode.Z_AXIS_MODE;
    }

    /**
     * <p>newNode.</p>
     *
     * @param gameWindowComponent gameWindowComponent
     * @return the newly attached node
     * @throws IllegalArgumentException if the component belongs to a different window
     * @throws IllegalStateException if the parent is closed or the component already belongs to a node
     */
    @SuppressWarnings("UnusedReturnValue")
    public GameWindowComponentTreeNode newNode(AbstractGameWindowComponent gameWindowComponent) {
        return new GameWindowComponentTreeNode(this.getGameWindowComponentTree(), this, gameWindowComponent);
    }

    /**
     * <p>findNode.</p>
     *
     * @param gameWindowComponent gameWindowComponent
     * @return return
     */
    public GameWindowComponentTreeNode findNode(AbstractGameWindowComponent gameWindowComponent) {
        if (this.getGameWindowComponent() == gameWindowComponent) {
            return this;
        }

        for (GameWindowComponentTreeNode child : getChildren()) {
            GameWindowComponentTreeNode found = child.findNode(gameWindowComponent);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /**
     * this function is used to detect if param gameWindowComponentTreeNode is in the child tree of this node.
     *
     * @param gameWindowComponentTreeNode gameWindowComponentTreeNode
     * @return gameWindowComponentTreeNode if be there,
     */
    public boolean childrenTreeContains(GameWindowComponentTreeNode gameWindowComponentTreeNode) {
        if (this == gameWindowComponentTreeNode) {
            return true;
        }
        for (GameWindowComponentTreeNode child : getChildren()) {
            if (child.childrenTreeContains(gameWindowComponentTreeNode)) {
                return true;
            }
        }
        return false;
    }


    /**
     * <p>deleteNode.</p>
     *
     * @param gameWindowComponent gameWindowComponent
     * @return if the delete succeed.
     */
    public boolean deleteNode(AbstractGameWindowComponent gameWindowComponent) {
        GameWindowComponentTreeNode res = findNode(gameWindowComponent);
        if (res == null) {
            return false;
        } else {
            res.close();
            return true;
        }
    }

    /**
     * <p>deleteNode.</p>
     *
     * @param gameWindowComponentTreeNode gameWindowComponentTreeNode
     * @return a boolean.
     */
    public boolean deleteNode(GameWindowComponentTreeNode gameWindowComponentTreeNode) {
        if (childrenTreeContains(gameWindowComponentTreeNode)) {
            gameWindowComponentTreeNode.close();
            return true;
        }
        return false;
    }

    /**
     * <p>childrenCopy.</p>
     *
     * @return return
     */
    public List<GameWindowComponentTreeNode> childrenCopy() {
        return new ArrayList<>(getChildren());
    }

    /**
     * Returns a read-only snapshot in insertion order. Use the node operations to change the tree.
     *
     * @return the current child snapshot
     */
    public List<GameWindowComponentTreeNode> getChildren() {
        List<GameWindowComponentTreeNode> snapshot = childSnapshot;
        if (snapshot != null) {
            return snapshot;
        }
        synchronized (children) {
            if (childSnapshot == null) {
                childSnapshot = List.copyOf(children);
            }
            return childSnapshot;
        }
    }

    /**
     * Adds a live node that was created for this parent, restoring its reachable leaves when needed.
     * Adding the same child again is idempotent.
     *
     * @param child the existing direct child
     * @throws IllegalArgumentException if the child's parent or tree is different
     * @throws IllegalStateException if this node or the child is closed
     */
    public void childrenAdd(GameWindowComponentTreeNode child) {
        Objects.requireNonNull(child, "child");
        if (child.parent != this || child.gameWindowComponentTree != gameWindowComponentTree) {
            throw new IllegalArgumentException("The child belongs to a different scene parent");
        }
        synchronized (children) {
            requireOpenForChild();
            synchronized (child.children) {
                if (!child.isAlive()) {
                    throw new IllegalStateException("Cannot add a closed scene node");
                }
                for (var existingChild : children) {
                    if (existingChild == child) {
                        return;
                    }
                }
                appendChild(child);
                if (attachedToRoot) {
                    gameWindowComponentTree.leafNodesRemove(this);
                    child.setSubtreeAttachedToRoot(true);
                }
            }
        }
    }

    private void appendChild(GameWindowComponentTreeNode child) {
        children.add(child);
        childSnapshot = null;
        zOrder = null;
    }

    private void requireOpenForChild() {
        if (!isAlive()) {
            throw new IllegalStateException("Cannot add a child to a closed scene node");
        }
    }

    /**
     * Temporarily removes a direct child and its leaves from the tree. The caller can reattach the child
     * to this parent or close it.
     *
     * @param gameWindowComponentTreeNode the direct child to remove
     */
    public void childrenRemove(GameWindowComponentTreeNode gameWindowComponentTreeNode) {
        synchronized (children) {
            if (children.removeIf(child -> child == gameWindowComponentTreeNode)) {
                childSnapshot = null;
                zOrder = null;
                if (attachedToRoot) {
                    gameWindowComponentTreeNode.setSubtreeAttachedToRoot(false);
                    if (children.isEmpty() && isAlive()) {
                        gameWindowComponentTree.leafNodesAdd(this);
                    }
                }
            }
        }
    }

    private void setSubtreeAttachedToRoot(boolean attached) {
        synchronized (children) {
            if (attachedToRoot == attached || (attached && !isAlive())) {
                return;
            }
            attachedToRoot = attached;
            if (children.isEmpty()) {
                if (attached) {
                    gameWindowComponentTree.leafNodesAdd(this);
                } else {
                    gameWindowComponentTree.leafNodesRemove(this);
                }
                return;
            }
            for (var child : children) {
                child.setSubtreeAttachedToRoot(attached);
            }
        }
    }

    /**
     * <p>Getter for the field <code>alive</code>.</p>
     *
     * @return a boolean.
     */
    public boolean isAlive() {
        return alive.get();
    }

    /**
     * <p>Setter for the field <code>alive</code>.</p>
     *
     * @param alive a boolean.
     */
    public void setAlive(boolean alive) {
        this.alive.set(alive);
    }

    public void setVisible(boolean visible) {
        if (this.getGameWindowComponent() instanceof AbstractControllableGameWindowComponent) {
            if (((AbstractControllableGameWindowComponent) this.getGameWindowComponent()).isVisible() != visible) {
                ((AbstractControllableGameWindowComponent) this.getGameWindowComponent()).setVisible(visible);
            }
        }
        for (GameWindowComponentTreeNode child : getChildren()) {
            child.setVisible(visible);
        }
    }

    /**
     * Returns a read-only snapshot in ascending Z order, preserving insertion order for equal Z.
     *
     * @return a list of children sorted by Z coordinate
     * @see ZIndexSorter
     */
    public List<GameWindowComponentTreeNode> getSortedChildren() {
        return getZOrder().draw();
    }

    private ZOrder getZOrder() {
        ZOrder order = zOrder;
        if (order != null) {
            return order;
        }
        synchronized (children) {
            if (zOrder == null) {
                List<GameWindowComponentTreeNode> snapshot = getChildren();
                zOrder = snapshot.size() < 2 ? new ZOrder(snapshot, snapshot) : buildZOrder(snapshot);
            }
            return zOrder;
        }
    }

    private static ZOrder buildZOrder(List<GameWindowComponentTreeNode> children) {
        int size = children.size();
        long[] keys = new long[size];
        for (int index = 0; index < size; index++) {
            int bits = Float.floatToIntBits(children.get(index).getGameWindowComponent().getZ());
            // Reverse the magnitude of negatives for Float.compare order, including signed zero and NaN.
            int zKey = bits < 0 ? bits ^ Integer.MAX_VALUE : bits;
            // The low bits break ties by insertion order and identify the child.
            keys[index] = ((long) zKey << Integer.SIZE) | index;
        }
        Arrays.sort(keys);

        var draw = new GameWindowComponentTreeNode[size];
        var input = new GameWindowComponentTreeNode[size];
        int groupStart = 0;
        while (groupStart < size) {
            long zKey = keys[groupStart] >>> Integer.SIZE;
            int groupEnd = groupStart + 1;
            while (groupEnd < size && keys[groupEnd] >>> Integer.SIZE == zKey) {
                groupEnd++;
            }
            // Visit higher Z groups first for input, preserving insertion order within each group.
            int inputIndex = size - groupEnd;
            for (int index = groupStart; index < groupEnd; index++) {
                var child = children.get((int) keys[index]);
                draw[index] = child;
                input[inputIndex++] = child;
            }
            groupStart = groupEnd;
        }
        return new ZOrder(List.of(draw), List.of(input));
    }

    /**
     * Mark the sorted children cache as dirty.
     * <p>
     * This should be called when:
     * </p>
     * <ul>
     *   <li>A child's Z coordinate changes</li>
     *   <li>A child is added or removed</li>
     * </ul>
     * <p>
     * The next call to getSortedChildren() will recompute the sorted order.
     * </p>
     */
    public void markSortDirty() {
        synchronized (children) {
            this.zOrder = null;
        }
    }

}

