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
import lombok.AccessLevel;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;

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

    private static final int INFERRED_WIDTH = 1;
    private static final int INFERRED_HEIGHT = 1 << 1;
    private static final int INFERRED_SCALE_X = 1 << 2;
    private static final int INFERRED_SCALE_Y = 1 << 3;
    private static final int INFERRED_SIZE = INFERRED_WIDTH | INFERRED_HEIGHT | INFERRED_SCALE_X | INFERRED_SCALE_Y;
    private static final int INFERRED_LEFT_TOP = 1 << 4;
    private static final int INFERRED_CENTER = 1 << 5;
    private static final int INFERRED_POSITION = INFERRED_LEFT_TOP | INFERRED_CENTER;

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

    @JsonIgnore
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private int inferredValues;

    @JsonIgnore
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private long measuredAtlasRevision;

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
        this.inferredValues = drawTextStruct.inferredValues;
        this.measuredAtlasRevision = drawTextStruct.measuredAtlasRevision;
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

    public void setLeftTopPosX(float leftTopPosX) {
        this.leftTopPosX = leftTopPosX;
        preferAnchor(INFERRED_CENTER, leftTopPosX, leftTopPosY);
    }

    public void setLeftTopPosY(float leftTopPosY) {
        this.leftTopPosY = leftTopPosY;
        preferAnchor(INFERRED_CENTER, leftTopPosX, leftTopPosY);
    }

    public void setCenterPosX(float centerPosX) {
        this.centerPosX = centerPosX;
        preferAnchor(INFERRED_LEFT_TOP, centerPosX, centerPosY);
    }

    public void setCenterPosY(float centerPosY) {
        this.centerPosY = centerPosY;
        preferAnchor(INFERRED_LEFT_TOP, centerPosX, centerPosY);
    }

    private void preferAnchor(int inferredPosition, float x, float y) {
        // Keep left-top precedence on the first bake when the caller supplies both anchors.
        if ((inferredValues & INFERRED_POSITION) != 0 && Float.isFinite(x) && Float.isFinite(y)) {
            inferredValues = (inferredValues & ~INFERRED_POSITION) | inferredPosition;
        }
    }

    public void setWidth(float width) {
        invalidateSize();
        this.width = width;
    }

    public void setHeight(float height) {
        invalidateSize();
        this.height = height;
    }

    public void setScaleX(float scaleX) {
        invalidateSize();
        this.scaleX = scaleX;
    }

    public void setScaleY(float scaleY) {
        invalidateSize();
        this.scaleY = scaleY;
    }

    public void setText(String text) {
        if (!Objects.equals(this.text, text)) {
            this.text = text;
            invalidateSize();
        }
    }

    public void setCharacterSpace(float characterSpace) {
        if (Float.compare(this.characterSpace, characterSpace) != 0) {
            this.characterSpace = characterSpace;
            invalidateSize();
        }
    }

    private void invalidateSize() {
        if ((inferredValues & INFERRED_SIZE) == 0) {
            return;
        }
        if ((inferredValues & INFERRED_WIDTH) != 0) {
            width = Float.NaN;
        }
        if ((inferredValues & INFERRED_HEIGHT) != 0) {
            height = Float.NaN;
        }
        if ((inferredValues & INFERRED_SCALE_X) != 0) {
            scaleX = Float.NaN;
        }
        if ((inferredValues & INFERRED_SCALE_Y) != 0) {
            scaleY = Float.NaN;
        }
        inferredValues &= ~INFERRED_SIZE;
    }

    /**
     * <p>bakePosXY.</p>
     */
    public void bakePosXY() {
        if (!Float.isFinite(width) || !Float.isFinite(height)) {
            return;
        }
        boolean hasCenter = Float.isFinite(centerPosX) && Float.isFinite(centerPosY);
        boolean hasLeftTop = Float.isFinite(leftTopPosX) && Float.isFinite(leftTopPosY);
        if (hasLeftTop && (!hasCenter || (inferredValues & INFERRED_LEFT_TOP) == 0)) {
            centerPosX = leftTopPosX + width / 2f;
            centerPosY = leftTopPosY + height / 2f;
            inferredValues = (inferredValues & ~INFERRED_POSITION) | INFERRED_CENTER;
        } else if (hasCenter) {
            leftTopPosX = centerPosX - width / 2f;
            leftTopPosY = centerPosY - height / 2f;
            inferredValues = (inferredValues & ~INFERRED_POSITION) | INFERRED_LEFT_TOP;
        }
    }

    /**
     * Recalculates scales from explicitly supplied dimensions and infers missing dimensions.
     * An axis without a supplied dimension retains its explicit scale.
     */
    public void calculateScaleXYFromWidthHeight() {
        if (!Float.isFinite(width) && !Float.isFinite(height)) {
            return;
        }
        float requestedWidth = explicitValue(width, INFERRED_WIDTH);
        float requestedHeight = explicitValue(height, INFERRED_HEIGHT);
        float requestedScaleX = Float.isFinite(requestedWidth) ? Float.NaN : explicitValue(scaleX, INFERRED_SCALE_X);
        float requestedScaleY = Float.isFinite(requestedHeight) ? Float.NaN : explicitValue(scaleY, INFERRED_SCALE_Y);
        resolveSize(resolveFont(), requestedWidth, requestedHeight, requestedScaleX, requestedScaleY);
    }

    private float explicitValue(float value, int inferredFlag) {
        return (inferredValues & inferredFlag) == 0 ? value : Float.NaN;
    }

    private Font resolveFont() {
        if (font == null) {
            font = Font.getCurrentFont();
        }
        return font;
    }

    private void resolveSize(Font layoutFont, float requestedWidth, float requestedHeight,
                             float requestedScaleX, float requestedScaleY) {
        if (layoutFont == null || text == null || !Float.isFinite(characterSpace)) {
            return;
        }
        if (!Float.isFinite(requestedWidth) && !Float.isFinite(requestedHeight)
                && !Float.isFinite(requestedScaleX) && !Float.isFinite(requestedScaleY)) {
            return;
        }

        Font.TextMetrics metrics;
        long atlasRevision;
        synchronized (layoutFont) {
            metrics = layoutFont.measureText(text, characterSpace);
            atlasRevision = layoutFont.atlasRevision();
        }
        float naturalWidth = metrics.width();
        float naturalHeight = metrics.height();
        float resolvedScaleX = scaleForSize(requestedScaleX, requestedWidth, naturalWidth);
        float resolvedScaleY = scaleForSize(requestedScaleY, requestedHeight, naturalHeight);

        if (Float.isNaN(resolvedScaleX)) {
            resolvedScaleX = Float.isNaN(resolvedScaleY) ? 1f : resolvedScaleY;
        }
        if (Float.isNaN(resolvedScaleY)) {
            resolvedScaleY = resolvedScaleX;
        }

        float resolvedWidth = Float.isNaN(requestedWidth) ? naturalWidth * resolvedScaleX : requestedWidth;
        float resolvedHeight = Float.isNaN(requestedHeight) ? naturalHeight * resolvedScaleY : requestedHeight;
        if (Float.isFinite(resolvedWidth) && Float.isFinite(resolvedHeight)
                && Float.isFinite(resolvedScaleX) && Float.isFinite(resolvedScaleY)) {
            inferredValues = (inferredValues & ~INFERRED_SIZE)
                    | (Float.isNaN(requestedWidth) ? INFERRED_WIDTH : 0)
                    | (Float.isNaN(requestedHeight) ? INFERRED_HEIGHT : 0)
                    | (Float.isNaN(requestedScaleX) ? INFERRED_SCALE_X : 0)
                    | (Float.isNaN(requestedScaleY) ? INFERRED_SCALE_Y : 0);
            width = resolvedWidth;
            height = resolvedHeight;
            scaleX = resolvedScaleX;
            scaleY = resolvedScaleY;
            measuredAtlasRevision = atlasRevision;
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
        Font layoutFont = resolveFont();
        if ((inferredValues & INFERRED_SIZE) != 0 && layoutFont != null) {
            layoutFont.retrySupplementaryIfDue();
            if (measuredAtlasRevision != layoutFont.atlasRevision()) {
                invalidateSize();
            }
        }
        if (!hasResolvedSize()) {
            resolveSize(layoutFont, width, height, scaleX, scaleY);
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
        Font layoutFont = resolveFont();
        if (layoutFont == null) {
            bake();
            LOGGER.debug("Cannot draw incomplete text layout {}", this);
            return;
        }
        synchronized (layoutFont) {
            bake();
            if (text == null || !hasResolvedSize() || !Float.isFinite(characterSpace)
                    || !Float.isFinite(leftTopPosX) || !Float.isFinite(leftTopPosY)) {
                LOGGER.debug("Cannot draw incomplete text layout {}", this);
                return;
            }
            if (!text.isEmpty()) {
                layoutFont.paintTextLeftTop(this);
            }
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
        if (this.font != font) {
            this.font = font;
            invalidateSize();
        }
    }
}
