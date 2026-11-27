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

package com.xenoamess.cyan_potion.base.visual;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * DrawTextStruct
 * DrawTextStruct is a struct to describe how to draw texts.
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@Data
public class DrawTextStruct {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(DrawTextStruct.class);

    private static final Vector4fc DEFAULT_TEXT_COLOR = Colors.BLACK;

    private Font font = Font.getCurrentFont();
    private float leftTopPosX = Float.NaN;
    private float leftTopPosY = Float.NaN;
    private float centerPosX = Float.NaN;
    private float centerPosY = Float.NaN;
    private float width = Float.NaN;
    private float height = Float.NaN;
    private float scaleX = Float.NaN;
    private float scaleY = Float.NaN;
    private float characterSpace = 0;

    private final Vector4f color = new Vector4f(1, 1, 1, 1);
    private String text = "";

    /**
     * <p>Constructor for DrawTextStruct.</p>
     */
    public DrawTextStruct() {
        //do nothing
    }

    /**
     * <p>Constructor for DrawTextStruct.</p>
     *
     * @param drawTextStruct a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    public DrawTextStruct(DrawTextStruct drawTextStruct) {
        this.setFont(drawTextStruct.getFont());
        this.setLeftTopPosX(drawTextStruct.getLeftTopPosX());
        this.setLeftTopPosY(drawTextStruct.getLeftTopPosY());
        this.setCenterPosX(drawTextStruct.getCenterPosX());
        this.setCenterPosY(drawTextStruct.getCenterPosY());
        this.setWidth(drawTextStruct.getWidth());
        this.setHeight(drawTextStruct.getHeight());
        this.setScaleX(drawTextStruct.getScaleX());
        this.setScaleY(drawTextStruct.getScaleY());
        this.setCharacterSpace(drawTextStruct.getCharacterSpace());
        if (drawTextStruct.color != null) {
            this.color.set(drawTextStruct.color);
        } else {
            this.color.set(DEFAULT_TEXT_COLOR);
        }
        this.setText(drawTextStruct.getText());
    }

    /**
     * <p>setLeftTopPosXY.</p>
     *
     * @param leftTopPosX a float.
     * @param leftTopPosY a float.
     */
    public void setLeftTopPosXY(float leftTopPosX, float leftTopPosY) {
        this.setLeftTopPosX(leftTopPosX);
        this.setLeftTopPosY(leftTopPosY);
    }

    /**
     * <p>setCenterPosXY.</p>
     *
     * @param centerPosX a float.
     * @param centerPosY a float.
     */
    public void setCenterPosXY(float centerPosX, float centerPosY) {
        this.setCenterPosX(centerPosX);
        this.setCenterPosY(centerPosY);
    }

    /**
     * <p>setWidthHeight.</p>
     *
     * @param width  a float.
     * @param height a float.
     */
    public void setWidthHeight(float width, float height) {
        this.setWidth(width);
        this.setHeight(height);
    }

    /**
     * <p>setScaleXY.</p>
     *
     * @param scaleX a float.
     * @param scaleY a float.
     */
    public void setScaleXY(float scaleX, float scaleY) {
        this.setScaleX(scaleX);
        this.setScaleY(scaleY);
    }

    /**
     * <p>bakePosXY.</p>
     */
    public void bakePosXY() {
        if (!Float.isFinite(width) || !Float.isFinite(height)) {
            return;
        }
        if (Float.isFinite(leftTopPosX) && Float.isFinite(leftTopPosY)) {
            setCenterPosXY(leftTopPosX + width / 2f, leftTopPosY + height / 2f);
        } else if (Float.isFinite(centerPosX) && Float.isFinite(centerPosY)) {
            setLeftTopPosXY(centerPosX - width / 2f, centerPosY - height / 2f);
        }
    }

    /**
     * Recalculates the scales from the available dimensions and infers any missing dimension.
     */
    public void calculateScaleXYFromWidthHeight() {
        resolveSize(Float.NaN, Float.NaN);
    }

    private void resolveSize(float requestedScaleX, float requestedScaleY) {
        if (font == null || text == null || !Float.isFinite(characterSpace)) {
            return;
        }
        if (!Float.isFinite(width) && !Float.isFinite(height)
                && !Float.isFinite(requestedScaleX) && !Float.isFinite(requestedScaleY)) {
            return;
        }

        Font.TextMetrics metrics = font.measureText(text, characterSpace);
        float naturalWidth = metrics.width();
        float naturalHeight = metrics.height();
        float resolvedScaleX = scaleForSize(requestedScaleX, width, naturalWidth);
        float resolvedScaleY = scaleForSize(requestedScaleY, height, naturalHeight);

        if (Float.isNaN(resolvedScaleX)) {
            resolvedScaleX = Float.isNaN(resolvedScaleY) ? 1f : resolvedScaleY;
        }
        if (Float.isNaN(resolvedScaleY)) {
            resolvedScaleY = resolvedScaleX;
        }

        float resolvedWidth = Float.isNaN(width) ? naturalWidth * resolvedScaleX : width;
        float resolvedHeight = Float.isNaN(height) ? naturalHeight * resolvedScaleY : height;
        if (Float.isFinite(resolvedWidth) && Float.isFinite(resolvedHeight)
                && Float.isFinite(resolvedScaleX) && Float.isFinite(resolvedScaleY)) {
            setWidthHeight(resolvedWidth, resolvedHeight);
            setScaleXY(resolvedScaleX, resolvedScaleY);
        }
    }

    private static float scaleForSize(float requestedScale, float size, float naturalSize) {
        if (Float.isNaN(requestedScale) && Float.isFinite(size) && naturalSize > 0f) {
            return size / naturalSize;
        }
        return requestedScale;
    }

    /**
     * Resolves dimensions, scales, and positions without drawing.
     */
    public void bake() {
        if (!hasResolvedSize()) {
            resolveSize(scaleX, scaleY);
        }
        bakePosXY();
    }

    private boolean hasResolvedSize() {
        return Float.isFinite(width) && Float.isFinite(height)
                && Float.isFinite(scaleX) && Float.isFinite(scaleY);
    }

    /**
     * Draws the text using the resolved geometry.
     */
    public void draw() {
        bake();
        if (font == null || text == null || !hasResolvedSize() || !Float.isFinite(characterSpace)
                || !Float.isFinite(leftTopPosX) || !Float.isFinite(leftTopPosY)) {
            LOGGER.debug("Cannot draw incomplete text layout {}", this);
            return;
        }
        if (!text.isEmpty()) {
            font.paintTextLeftTop(this);
        }
    }

    /**
     * <p>Getter for the field <code>color</code>.</p>
     *
     * @return a {@link org.joml.Vector4fc} object.
     */
    public Vector4fc getColor() {
        return new Vector4f(color);
    }

    /**
     * <p>Setter for the field <code>color</code>.</p>
     *
     * @param color a {@link org.joml.Vector4fc} object.
     */
    public void setColor(Vector4fc color) {
        if (color == null) {
            color = DEFAULT_TEXT_COLOR;
        }
        this.color.set(color);
    }

    /**
     * <p>Setter for the field <code>font</code>.</p>
     *
     * @param font a {@link com.xenoamess.cyan_potion.base.visual.Font} object.
     */
    public void setFont(Font font) {
        if (font == null) {
            font = Font.getCurrentFont();
        }
        this.font = font;
    }
}
