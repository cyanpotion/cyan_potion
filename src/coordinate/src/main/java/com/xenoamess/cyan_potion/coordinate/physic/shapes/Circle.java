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

package com.xenoamess.cyan_potion.coordinate.physic.shapes;

import com.xenoamess.cyan_potion.base.areas.AbstractArea;
import com.xenoamess.cyan_potion.coordinate.entity.AbstractEntity;
import com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.joml.Vector3f;

import java.math.BigDecimal;

/**
 * A circle in the XY plane at its center's Z coordinate. The X size gives
 * its diameter on both axes.
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class Circle extends AbstractShape {
    /**
     * <p>Constructor for Circle.</p>
     *
     * @param entity    a {@link com.xenoamess.cyan_potion.coordinate.entity.AbstractEntity} object.
     * @param centerPos centerPos
     * @param size      a {@link org.joml.Vector3f} object.
     */
    @SuppressWarnings("unused")
    public Circle(AbstractEntity entity, Vector3f centerPos, Vector3f size) {
        super(entity, centerPos, size);
    }

    /**
     * <p>Constructor for Circle.</p>
     *
     * @param circle circle
     */
    @SuppressWarnings("unused")
    public Circle(Circle circle) {
        super(circle);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean ifIn(Vector3f point) {
        Vector3f center = getCenterPos();
        return point.z == center.z && hasValidGeometry()
                && withinRadius(center, point, 0.0, 0.0, radius(), 0.0);
    }

    /**
     * {@inheritDoc}
     */
    @SuppressWarnings("unused")
    public ShapeRelation relation(Circle target, boolean rough) {
        Vector3f center = getCenterPos();
        Vector3f targetCenter = target.getCenterPos();
        if (center.z != targetCenter.z || !hasValidGeometry() || !target.hasValidGeometry()) {
            return ShapeRelation.RELATION_NO_COLLIDE;
        }

        double radius = radius();
        double targetRadius = target.radius();
        if (!withinRadius(center, targetCenter, 0.0, 0.0, radius, targetRadius)) {
            return ShapeRelation.RELATION_NO_COLLIDE;
        }
        if (rough) {
            return ShapeRelation.RELATION_COLLIDE;
        }

        double radiusDifference = radius - targetRadius;
        if (!withinRadius(center, targetCenter, 0.0, 0.0, radius, -targetRadius)) {
            return ShapeRelation.RELATION_COLLIDE;
        }
        if (radiusDifference < 0) {
            return ShapeRelation.RELATION_INNER;
        }
        if (radiusDifference > 0) {
            return ShapeRelation.RELATION_OUTER;
        }
        return ShapeRelation.RELATION_EQUAL;
    }

    @Override
    public float minY() {
        return (float) (getCenterPos().y - radius());
    }

    @Override
    public float maxY() {
        return (float) (getCenterPos().y + radius());
    }

    /**
     * Returns the diameter as the height of this circle's bounding area.
     *
     * @return the diameter
     */
    @Override
    public float getHeight() {
        return getSize().x();
    }

    /**
     * Resizes the circle through the height of its bounding area.
     *
     * @param newHeight the new diameter
     */
    @Override
    public void setHeight(float newHeight) {
        setWidth(newHeight);
        super.setHeight(newHeight);
    }

    /**
     * Takes the diameter from the source width and preserves its height in the size vector.
     *
     * @param area the source dimensions
     */
    @Override
    public void setSize(AbstractArea area) {
        setSize(area.getWidth(), area.getHeight());
    }

    /**
     * Sets the diameter and the stored vertical component as separate values.
     *
     * @param width the diameter
     * @param height the Y component of the size vector
     */
    @Override
    public void setSize(float width, float height) {
        setWidth(width);
        super.setHeight(height);
    }

    /** {@inheritDoc} */
    @Override
    public void enlargeSize(float enlargedWidth, float enlargedHeight) {
        setSize(getWidth() + enlargedWidth, getSize().y() + enlargedHeight);
    }

    /** {@inheritDoc} */
    @Override
    public void scaleSize(float ratio) {
        setSize(getWidth() * ratio, getSize().y() * ratio);
    }

    double radius() {
        return getSize().x / 2.0;
    }

    boolean hasValidGeometry() {
        Vector3f center = getCenterPos();
        float diameter = getSize().x;
        return Float.isFinite(center.x) && Float.isFinite(center.y) && Float.isFinite(center.z)
                && Float.isFinite(diameter) && diameter >= 0f;
    }

    static boolean withinRadius(Vector3f first, Vector3f second, double marginX, double marginY,
                                double radius, double radiusAdjustment) {
        double x = Math.max(0.0, Math.abs((double) first.x - second.x) + marginX);
        double y = Math.max(0.0, Math.abs((double) first.y - second.y) + marginY);
        double limit = Math.abs(radius + radiusAdjustment);
        double distanceSquared = x * x + y * y;
        double radiusSquared = limit * limit;
        if (distanceSquared != radiusSquared) {
            return distanceSquared < radiusSquared;
        }
        if ((x != limit || y == 0.0) && (y != limit || x == 0.0)) {
            return true;
        }

        // Rebuild from the source values when rounding may have hidden an off-axis separation.
        BigDecimal exactX = exactAdjustedDistance(first.x, second.x, marginX);
        BigDecimal exactY = exactAdjustedDistance(first.y, second.y, marginY);
        BigDecimal exactRadius = new BigDecimal(radius).add(new BigDecimal(radiusAdjustment));
        return exactX.multiply(exactX).add(exactY.multiply(exactY))
                .compareTo(exactRadius.multiply(exactRadius)) <= 0;
    }

    private static BigDecimal exactAdjustedDistance(float first, float second, double margin) {
        BigDecimal distance = new BigDecimal((double) first).subtract(new BigDecimal((double) second)).abs();
        return distance.add(new BigDecimal(margin)).max(BigDecimal.ZERO);
    }
}
