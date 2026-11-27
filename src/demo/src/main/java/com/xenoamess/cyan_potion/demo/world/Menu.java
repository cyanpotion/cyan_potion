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

package com.xenoamess.cyan_potion.demo.world;

import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.io.input.key.Keymap;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseScrollEvent;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.visual.Picture;
import com.xenoamess.cyan_potion.rpg_module.world.World;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.concurrent.atomic.AtomicBoolean;

import static com.xenoamess.cyan_potion.base.render.Texture.STRING_PICTURE;

/**
 * <p>Menu class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public final class Menu extends AbstractGameWindowComponent {

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    @Setter
    private World world;

    @EqualsAndHashCode.Exclude
    private final AtomicBoolean show = new AtomicBoolean(false);

    @Getter
    private final Texture menuBackGroundTexture =
            this.getGameWindow().getGameManager().getResourceManager().
                    fetchResource(
                            Texture.class,
                            STRING_PICTURE,
                            this.getGameManager().getDataCenter().getGameSettings().getDefaultResourcesFolderPath()
                                    +"www/img/pictures/menuBackGround.png"
                    );
    @Getter
    private final Picture menuBackGroundPicture = new Picture(menuBackGroundTexture);

    @EqualsAndHashCode.Exclude
    private int viewportWidth;
    @EqualsAndHashCode.Exclude
    private int viewportHeight;


    /**
     * <p>Constructor for Menu.</p>
     *
     * @param world world
     */
    public Menu(World world) {
        super(world.getGameWindow());
        this.setWorld(world);
        layoutBackdrop(getGameWindow());
    }

    private void layoutBackdrop(GameWindow window) {
        menuBackGroundPicture.cover(window);
        viewportWidth = window.getLogicWindowWidth();
        viewportHeight = window.getLogicWindowHeight();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void initProcessors() {
        this.registerProcessor(
                KeyboardEvent.class,
                (KeyboardEvent keyboardEvent) -> {
                    switch (keyboardEvent.getKeyTranslated(this.getGameWindow().getGameManager().getKeymap()).getKey()) {
                        case Keymap.XENOAMESS_KEY_ESCAPE:
                            if (keyboardEvent.getAction() == GLFW.GLFW_PRESS && keyboardEvent.getMods() == 0) {
                                this.setShow(false);
                            }
                            return null;
                        case Keymap.XENOAMESS_KEY_UP:
                        case Keymap.XENOAMESS_KEY_DOWN:
                        case Keymap.XENOAMESS_KEY_LEFT:
                        case Keymap.XENOAMESS_KEY_RIGHT:
                            return null;
                        default:
                            return keyboardEvent;
                    }
                }
        );
        this.registerProcessor(MouseScrollEvent.class, event -> null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean draw() {
        if (!isShow()) {
            return false;
        }
        GameWindow window = getGameWindow();
        if (viewportWidth != window.getLogicWindowWidth() || viewportHeight != window.getLogicWindowHeight()) {
            layoutBackdrop(window);
        }
        menuBackGroundPicture.draw(window);
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Nullable
    @Override
    public Event process(@Nullable Event event) {
        if (!isShow()) {
            return event;
        }
        return super.process(event);
    }

    /**
     * <p>Getter for the field <code>show</code>.</p>
     *
     * @return a boolean.
     */
    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    public boolean isShow() {
        return show.get();
    }

    /**
     * <p>Setter for the field <code>show</code>.</p>
     *
     * @param show a boolean.
     */
    public void setShow(boolean show) {
        this.show.set(show);
    }
}
