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

package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.events.EventsEvent;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import com.xenoamess.cyan_potion.base.game_window_components.Updater;
import com.xenoamess.cyan_potion.base.game_window_components.UpdaterBuilder;
import com.xenoamess.cyan_potion.base.game_window_components.UpdaterInterface;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.visual.Picture;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.Vector;


/**
 * <p>Panel class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class Panel extends AbstractControllableGameWindowComponent {

    @Getter
    private final List<AbstractGameWindowComponent> contents = new Vector<>();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean closeStarted;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean addedContentBeforeRoot;

    @Getter
    private final Picture backgroundPicture = new Picture();

    @Getter(AccessLevel.PROTECTED)
    private final GameWindowComponentTree subGameWindowComponentTree =
            new GameWindowComponentTree(
                    this.getGameManager(),
                    new AbstractGameWindowComponent(this.getGameWindow()) {
                        @Override
                        protected void initProcessors() {
                            //do nothing
                        }

                        @Override
                        protected AbstractGameWindowComponent getCoordinateSystemModeParent() {
                            return Panel.this;
                        }
                    });

    /**
     * UpdaterBuilder for
     * {@link com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.AbstractControllableGameWindowComponent}
     */
    public static final UpdaterBuilder<Panel> UPDATER_BUILDER_PANEL = new UpdaterBuilder<Panel>() {
        @Override
        public UpdaterInterface<Panel> build(UpdaterInterface<? super Panel> superUpdater) {
            return new Updater<Panel>(superUpdater) {
                @Override
                public boolean thisUpdate(Panel panel) {
                    for (AbstractGameWindowComponent abstractGameWindowComponent : panel.getContents()) {
                        if (abstractGameWindowComponent.getGameWindowComponentTreeNode() == null) {
                            abstractGameWindowComponent.addToGameWindowComponentTree(panel.getSubGameWindowComponentTree().getRoot());
                        }
                    }
                    panel.getBackgroundPicture().cover(panel);
                    panel.getSubGameWindowComponentTree().update();
                    return true;
                }
            };
        }
    };


    /**
     * default Updater for
     * {@link com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.AbstractControllableGameWindowComponent}
     */
    @SuppressWarnings("unused")
    public static final UpdaterInterface<Panel> DEFAULT_UPDATER_PANEL =
            UPDATER_BUILDER_PANEL.build(AbstractControllableGameWindowComponent.DEFAULT_UPDATER_ABSTRACT_CONTROLLABLE_GAME_WINDOW_COMPONENT);


    /**
     * <p>Constructor for Panel.</p>
     *
     * @param gameWindow gameWindow
     */
    public Panel(GameWindow gameWindow) {
        this(gameWindow, null);
    }

    /**
     * <p>Constructor for Panel.</p>
     *
     * @param gameWindow         a {@link com.xenoamess.cyan_potion.base.GameWindow} object.
     * @param backgroundBindable backgroundBindable
     */
    public Panel(GameWindow gameWindow, Bindable backgroundBindable) {
        super(gameWindow);
        this.getBackgroundPicture().setBindable(backgroundBindable);
        this.setUpdater(
                UPDATER_BUILDER_PANEL.build(super.getUpdater())
        );
    }

    /**
     * Adds an unattached component from this panel's window.
     *
     * @param gameWindowComponent the component to add
     * @return whether the component was accepted
     */
    public boolean addContent(AbstractGameWindowComponent gameWindowComponent) {
        synchronized (contents) {
            if (!canAddContent(gameWindowComponent)) {
                return false;
            }
            var subtree = getSubGameWindowComponentTree();
            var root = subtree.getRoot();
            if (root == null) {
                addedContentBeforeRoot = true;
                return contents.add(gameWindowComponent);
            }
            boolean attached;
            try {
                gameWindowComponent.addToGameWindowComponentTree(root);
            } finally {
                var node = gameWindowComponent.getGameWindowComponentTreeNode();
                attached = node != null && node.getGameWindowComponentTree() == subtree && node.isAlive();
                if (attached) {
                    contents.add(gameWindowComponent);
                }
            }
            return attached;
        }
    }

    final boolean canAddContent(AbstractGameWindowComponent gameWindowComponent) {
        if (closeStarted) {
            throw new IllegalStateException("Cannot add content to a closing or closed panel");
        }
        Objects.requireNonNull(gameWindowComponent, "gameWindowComponent");
        if (gameWindowComponent == this || gameWindowComponent.getGameWindow() != getGameWindow()
                || gameWindowComponent.getGameWindowComponentTreeNode() != null) {
            return false;
        }
        if (addedContentBeforeRoot) {
            for (var member : contents) {
                if (member == gameWindowComponent) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Removes and closes the registered component at the given index.
     *
     * @param index the content index
     * @return the removed component
     */
    @SuppressWarnings("unused")
    public AbstractGameWindowComponent removeContent(int index) {
        synchronized (this.contents) {
            return removeAndCloseContent(index);
        }
    }

    /**
     * Removes and closes the matching registered component.
     *
     * @param gameWindowComponent a
     *
     *
     *
     *
     *
     *
     *                      {@link com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent}
     *                           object.
     * @return whether a matching component was removed;
     * @see #contents
     * @see List#remove(Object)
     */
    public boolean removeContent(AbstractGameWindowComponent gameWindowComponent) {
        synchronized (this.contents) {
            int index = this.contents.indexOf(gameWindowComponent);
            if (index < 0) {
                return false;
            }
            removeAndCloseContent(index);
            return true;
        }
    }

    private AbstractGameWindowComponent removeAndCloseContent(int index) {
        var content = contents.remove(index);
        var node = content.getGameWindowComponentTreeNode();
        if (node != null && node.getGameWindowComponentTree() == getSubGameWindowComponentTree()) {
            node.close();
        } else {
            content.close();
        }
        return content;
    }

    /**
     * Clears and closes the current contents. Content added during cleanup remains in the panel.
     */
    public void clearContents() {
        List<Runnable> steps;
        synchronized (contents) {
            steps = takeContentCloseSteps(false);
        }
        runCloseSteps(steps);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean ifVisibleThenDraw() {
        this.getBackgroundPicture().draw(this.getGameWindow());
        this.getSubGameWindowComponentTree().draw();
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Nullable
    @Override
    public Event process(@Nullable Event event) {
        if (event == null) {
            return null;
        }
        synchronized (this) {
            Set<Event> followUps = new LinkedHashSet<>();
            if (getSubGameWindowComponentTree().getRoot().process(followUps, event)) {
                return followUps.isEmpty() ? null : new EventsEvent(followUps);
            }
            return super.process(event);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        List<Runnable> steps;
        synchronized (contents) {
            if (closeStarted) {
                return;
            }
            closeStarted = true;
            steps = takeContentCloseSteps(true);
        }
        steps.add(super::close);
        runCloseSteps(steps);
    }

    private List<Runnable> takeContentCloseSteps(boolean closeSubtree) {
        GameWindowComponentTree subtree = getSubGameWindowComponentTree();
        List<Runnable> steps = new ArrayList<>();
        if (closeSubtree) {
            steps.add(subtree::close);
        }
        Set<AbstractGameWindowComponent> scheduled = Collections.newSetFromMap(new IdentityHashMap<>());
        for (AbstractGameWindowComponent member : contents) {
            if (member == null || !scheduled.add(member)) {
                continue;
            }
            var node = member.getGameWindowComponentTreeNode();
            if (node != null && !node.isAlive()) {
                continue;
            }
            if (node == null || node.getGameWindowComponentTree() != subtree) {
                steps.add(member::close);
            } else if (!closeSubtree) {
                steps.add(node::close);
            }
        }
        contents.clear();
        return steps;
    }

    private static void runCloseSteps(List<Runnable> steps) {
        Throwable failure = null;
        for (Runnable step : steps) {
            try {
                step.run();
            } catch (RuntimeException | Error closeFailure) {
                if (failure == null) {
                    failure = closeFailure;
                } else if (failure != closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
        }
        if (failure instanceof RuntimeException runtimeFailure) {
            throw runtimeFailure;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }
}
