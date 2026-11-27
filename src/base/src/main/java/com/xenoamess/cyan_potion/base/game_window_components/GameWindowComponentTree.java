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


import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.SubManager;
import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.io.input.key.Keymap;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;


/**
 * In normal cases the GameWindowComponentTree Shall be a List(Stack).
 * In other means there shall be one leafNode in the same time.
 * If there be more than one leafNodes,events would be processed by EVERY
 * leafNode,thus can cause a same Event be handled several times.
 * Please be careful about this situation when use.
 *
 * @author XenoAmess
 * @version 0.162.3
 */

@EqualsAndHashCode(callSuper = true)
@ToString
public class GameWindowComponentTree extends SubManager {

    @Getter
    private volatile GameWindowComponentTreeNode root;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean closeStarted;

    private final Set<GameWindowComponentTreeNode> leafNodes = Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * <p>Constructor for GameWindowComponentTree.</p>
     *
     * @param gameManager gameManager
     */
    public GameWindowComponentTree(GameManager gameManager) {
        super(gameManager);
    }

    /**
     * Creates a default root if the tree does not already have one and has not been closed.
     */
    @Override
    public synchronized void init() {
        if (root != null || closeStarted) {
            return;
        }
        GameWindow gameWindow = this.getGameManager().getGameWindow();
        AbstractGameWindowComponent baseComponent =
                new AbstractGameWindowComponent(gameWindow) {
                    @Override
                    protected void initProcessors() {
                        this.registerProcessor(KeyboardEvent.class,
                                (KeyboardEvent keyboardEvent) -> {
                                    //noinspection SwitchStatementWithTooFewBranches
                                    switch (keyboardEvent.getKeyTranslated(this.getGameWindow().getGameManager().getKeymap()).getKey()) {
                                        case Keymap.XENOAMESS_KEY_ENTER:
                                            if (keyboardEvent.getAction() == GLFW.GLFW_PRESS && keyboardEvent.checkMods(GLFW.GLFW_MOD_ALT)) {
                                                this.getGameWindow().changeFullScreen();
                                            }
                                            return null;
                                        default:
                                            return null;
                                    }
                                });
                    }

                    @Override
                    public void close() {
                        super.close();
                        this.getGameWindow().getGameManager().shutdown();
                    }
                };
        root = new GameWindowComponentTreeNode(this, null, baseComponent);
    }

    /**
     * <p>Constructor for GameWindowComponentTree.</p>
     *
     * @param gameManager                 a {@link com.xenoamess.cyan_potion.base.GameManager} object.
     * @param abstractGameWindowComponent a
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *                      {@link com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent}
     *                                   object.
     * @throws IllegalArgumentException if the root window belongs to a different game manager
     */
    public GameWindowComponentTree(GameManager gameManager, AbstractGameWindowComponent abstractGameWindowComponent) {
        super(gameManager);
        root = new GameWindowComponentTreeNode(this, null, abstractGameWindowComponent);
    }

    /**
     * <p>leafNodesAdd.</p>
     *
     * @param gameWindowComponentTreeNode gameWindowComponentTreeNode
     */
    protected void leafNodesAdd(GameWindowComponentTreeNode gameWindowComponentTreeNode) {
        synchronized (leafNodes) {
            leafNodes.add(gameWindowComponentTreeNode);
        }
    }

    /**
     * <p>leafNodesRemove.</p>
     *
     * @param gameWindowComponentTreeNode gameWindowComponentTreeNode
     */
    protected void leafNodesRemove(GameWindowComponentTreeNode gameWindowComponentTreeNode) {
        synchronized (leafNodes) {
            leafNodes.remove(gameWindowComponentTreeNode);
        }
    }

    /**
     * <p>leafNodesFirst.</p>
     *
     * @return return
     */
    @SuppressWarnings("unused")
    protected GameWindowComponentTreeNode leafNodesFirst() {
        GameWindowComponentTreeNode res = null;
        synchronized (leafNodes) {
            Iterator<GameWindowComponentTreeNode> iterator = leafNodes.iterator();
            if (iterator.hasNext()) {
                res = iterator.next();
            }
        }
        return res;
    }

    /**
     * <p>leafNodesClear.</p>
     */
    @SuppressWarnings("unused")
    protected void leafNodesClear() {
        synchronized (leafNodes) {
            leafNodes.clear();
        }
    }

    /**
     * <p>getAllNodes.</p>
     *
     * @return return
     */
    @SuppressWarnings("unused")
    public List<GameWindowComponentTreeNode> getAllNodes() {
        List<GameWindowComponentTreeNode> res = new ArrayList<>();
        this.getAllNodes(this.getRoot(), res);
        return res;
    }

    private void getAllNodes(GameWindowComponentTreeNode nowNode,
                             List<GameWindowComponentTreeNode> res) {
        for (GameWindowComponentTreeNode au : nowNode.getChildren()) {
            getAllNodes(au, res);
        }
        res.add(nowNode);
    }

    /**
     * <p>init.</p>
     *
     * @param gameWindow gameWindow
     */
    public void init(@SuppressWarnings("unused") GameWindow gameWindow) {
        //do nothing
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        GameWindowComponentTreeNode closingRoot;
        synchronized (this) {
            if (closeStarted) {
                return;
            }
            closeStarted = true;
            closingRoot = root;
        }
        try {
            if (closingRoot != null) {
                closingRoot.close();
            }
        } finally {
            leafNodesClear();
        }
    }

    /**
     * Dispatches an event from the root according to each node's effective coordinate mode.
     * See {@link GameWindowComponentTreeNode#process(Set, Event)} for the traversal and consumption rules.
     *
     * @param event the event to dispatch, or {@code null} to skip dispatch
     * @return the follow-up events in the order they were first produced, possibly empty
     */
    @NotNull
    public Set<Event> process(@Nullable Event event) {
        Set<Event> res = new LinkedHashSet<>();
        if (event == null) {
            return res;
        }
        this.getRoot().process(res, event);
        return res;
    }


    /**
     * <p>update.</p>
     */
    @Override
    public void update() {
        getRoot().update();
    }

    /**
     * <p>draw.</p>
     */
    public void draw() {
        getRoot().draw();
    }

//    /**
//     * <p>newNode.</p>
//     *
//     * @param gameWindowComponent gameWindowComponent
//     * @return return
//     */
//    public GameWindowComponentTreeNode newNode(AbstractGameWindowComponent gameWindowComponent) {
//        return this.leafNodesFirst().newNode(gameWindowComponent);
//    }

    /**
     * <p>findNode.</p>
     *
     * @param gameWindowComponent gameWindowComponent
     * @return return
     */
    @SuppressWarnings("unused")
    public GameWindowComponentTreeNode findNode(AbstractGameWindowComponent gameWindowComponent) {
        return this.getRoot().findNode(gameWindowComponent);
    }

    /**
     * <p>contains.</p>
     *
     * @param gameWindowComponentTreeNode gameWindowComponentTreeNode
     * @return a boolean.
     */
    @SuppressWarnings("unused")
    public boolean contains(GameWindowComponentTreeNode gameWindowComponentTreeNode) {
        return this.getRoot().childrenTreeContains(gameWindowComponentTreeNode);
    }

    /**
     * <p>deleteNode.</p>
     *
     * @param gameWindowComponent gameWindowComponent
     * @return a boolean.
     */
    @SuppressWarnings("unused")
    public boolean deleteNode(AbstractGameWindowComponent gameWindowComponent) {
        return this.getRoot().deleteNode(gameWindowComponent);
    }

    /**
     * <p>deleteNode.</p>
     *
     * @param gameWindowComponentTreeNode gameWindowComponentTreeNode
     * @return a boolean.
     */
    @SuppressWarnings("unused")
    public boolean deleteNode(GameWindowComponentTreeNode gameWindowComponentTreeNode) {
        return this.getRoot().deleteNode(gameWindowComponentTreeNode);
    }


}
