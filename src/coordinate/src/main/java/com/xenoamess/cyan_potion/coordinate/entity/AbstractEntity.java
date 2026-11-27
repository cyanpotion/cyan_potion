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

package com.xenoamess.cyan_potion.coordinate.entity;

import com.xenoamess.cyan_potion.base.areas.AbstractMutableArea;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.visual.AbstractPictureInterface;
import com.xenoamess.cyan_potion.base.visual.Picture;
import com.xenoamess.cyan_potion.coordinate.AbstractEntityScene;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * Entity means some thing in your game, alive or not.
 * it can be a tree, a person, a player, or something.
 * it can have size, have shape, have picture.
 * But you can also make it dont't have them.
 * Entity just mean a basic Object in cyan_potion.coordinate
 * If a thing wanna use functions in cyan_potion.coordinate like collided detect, then it is common to make it an
 * Entity.
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode
@ToString
public abstract class AbstractEntity implements AbstractMutableArea {
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final AbstractEntityScene scene;

    @Getter
    @Setter
    private float leftTopPosX;

    @Getter
    @Setter
    private float leftTopPosY;

    @Getter
    @Setter
    private int layer;

    @Getter
    @Setter
    private float width;

    @Getter
    @Setter
    private float height;

    @Getter
    private AbstractShape shape;

    @Getter
    @Setter
    private AbstractPictureInterface picture;


    /**
     * <p>Constructor for AbstractEntity.</p>
     *
     * @param scene      a {@link com.xenoamess.cyan_potion.coordinate.AbstractEntityScene} object.
     * @param bindable   a {@link com.xenoamess.cyan_potion.base.render.Bindable} object.
     * @param shape      a {@link com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape} object.
     * @param centerPosX a float.
     * @param centerPosY a float.
     * @param width      a float.
     * @param height     a float.
     * @param layer      a int.
     */
    public AbstractEntity(
            AbstractEntityScene scene,
            float centerPosX, float centerPosY,
            float width, float height,
            int layer,
            Bindable bindable,
            AbstractShape shape
    ) {
        var initialPicture = new Picture();
        this.picture = initialPicture;
        this.scene = scene;
        this.width = width;
        this.height = height;
        this.setCenterPos(centerPosX, centerPosY);
        this.layer = layer;
        this.setShape(shape);
        initialPicture.setBindable(bindable);
        this.setPicture(initialPicture);
        AbstractPictureInterface installedPicture = getPicture();
        if (installedPicture != null) {
            installedPicture.cover(this);
        }
    }

    /**
     * Installs the shape and replaces any active scene registration.
     *
     * @param shape replacement shape, or null to remove the current shape
     * @throws IllegalArgumentException if another entity owns the replacement or its registration fails validation
     */
    public void setShape(AbstractShape shape) {
        synchronized (scene != null ? scene : this) {
            AbstractShape previous = this.shape;
            if (previous == shape) {
                return;
            }

            if (shape != null) {
                AbstractEntity owner = shape.getEntity();
                if (owner != this && (shape.isRegistered() || (owner != null && owner.getShape() == shape))) {
                    throw new IllegalArgumentException("Collision shape already belongs to another entity");
                }
                boolean registerReplacement =
                        previous == null ? shouldRegisterShapeWhenAbsent() : previous.isRegistered();
                shape.setEntity(this);
                if (registerReplacement) {
                    try {
                        shape.register();
                    } catch (RuntimeException | Error failure) {
                        shape.setEntity(owner);
                        throw failure;
                    }
                }
            }
            if (previous != null) {
                previous.unregister();
                previous.setEntity(null);
            }
            this.shape = shape;
        }
    }

    /**
     * Reports whether a shape should register immediately when this entity has no current shape.
     * Called under the scene monitor, or the entity monitor if it has no scene.
     *
     * @return whether to register the replacement immediately
     */
    protected boolean shouldRegisterShapeWhenAbsent() {
        return false;
    }

    /**
     * Sets the entity's picture, or removes it.
     *
     * @param picture the picture to cover the entity's current bounds, or null
     */
    public void setPicture(AbstractPictureInterface picture) {
        this.picture = picture;
        if (this.picture != null) {
            this.picture.cover(this);
        }
    }

    /**
     * <p>draw.</p>
     *
     * @param scene scene
     */
    public void draw(AbstractEntityScene scene) {
        AbstractPictureInterface picture = getPicture();
        if (picture != null) {
            picture.draw(scene);
        }
    }

    /**
     * register this.shape into the scene if shape exist
     */
    public void registerShape() {
        if (this.getShape() != null) {
            this.getShape().register();
        }
    }
}
