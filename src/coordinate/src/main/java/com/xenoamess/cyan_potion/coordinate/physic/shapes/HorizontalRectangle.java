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

import com.xenoamess.cyan_potion.coordinate.entity.AbstractEntity;
import com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.joml.Vector3f;

/**
 * <p>HorizontalRectangle class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class HorizontalRectangle extends AbstractShape {
    /**
     * <p>Constructor for HorizontalRectangle.</p>
     *
     * @param entity    a {@link com.xenoamess.cyan_potion.coordinate.entity.AbstractEntity} object.
     * @param centerPos centerPos
     * @param size      a {@link org.joml.Vector3f} object.
     */
    public HorizontalRectangle(AbstractEntity entity, Vector3f centerPos,
                               Vector3f size) {
        super(entity, centerPos, size);
    }

    /**
     * <p>Constructor for HorizontalRectangle.</p>
     *
     * @param horizontalRectangle a {@link com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle}
     *                            object.
     */
    @SuppressWarnings("unused")
    public HorizontalRectangle(HorizontalRectangle horizontalRectangle) {
        super(horizontalRectangle);
    }

    /**
     * {@inheritDoc}
     */
    @SuppressWarnings("unused")
    @Override
    public boolean ifIn(Vector3f point) {
        Vector3f center = getCenterPos();
        Vector3f size = getSize();
        return hasValidGeometry(center, size) && center.z == point.z
                && Math.abs((double) center.x - point.x) <= size.x / 2.0
                && Math.abs((double) center.y - point.y) <= size.y / 2.0;
    }

    /**
     * {@inheritDoc}
     */
    @SuppressWarnings("unused")
    public ShapeRelation relation(HorizontalRectangle target, boolean rough) {
        Vector3f center = getCenterPos();
        Vector3f size = getSize();
        Vector3f targetCenter = target.getCenterPos();
        Vector3f targetSize = target.getSize();
        if (center.z != targetCenter.z || !hasValidGeometry(center, size)
                || !hasValidGeometry(targetCenter, targetSize)) {
            return ShapeRelation.RELATION_NO_COLLIDE;
        }

        double distanceX = Math.abs((double) center.x - targetCenter.x);
        double distanceY = Math.abs((double) center.y - targetCenter.y);
        double halfWidth = size.x / 2.0;
        double halfHeight = size.y / 2.0;
        double targetHalfWidth = targetSize.x / 2.0;
        double targetHalfHeight = targetSize.y / 2.0;
        if (distanceX > halfWidth + targetHalfWidth || distanceY > halfHeight + targetHalfHeight) {
            return ShapeRelation.RELATION_NO_COLLIDE;
        }
        if (rough) {
            return ShapeRelation.RELATION_COLLIDE;
        }
        if (distanceX == 0.0 && distanceY == 0.0 && halfWidth == targetHalfWidth && halfHeight == targetHalfHeight) {
            return ShapeRelation.RELATION_EQUAL;
        }
        if (distanceX <= targetHalfWidth - halfWidth && distanceY <= targetHalfHeight - halfHeight) {
            return ShapeRelation.RELATION_INNER;
        }
        if (distanceX <= halfWidth - targetHalfWidth && distanceY <= halfHeight - targetHalfHeight) {
            return ShapeRelation.RELATION_OUTER;
        }
        return ShapeRelation.RELATION_COLLIDE;
    }

    /**
     * {@inheritDoc}
     */
    @SuppressWarnings("unused")
    public ShapeRelation relation(Circle target, boolean rough) {
        Vector3f center = getCenterPos();
        Vector3f size = getSize();
        Vector3f targetCenter = target.getCenterPos();
        if (center.z != targetCenter.z || !hasValidGeometry(center, size) || !target.hasValidGeometry()) {
            return ShapeRelation.RELATION_NO_COLLIDE;
        }

        double distanceX = Math.abs((double) center.x - targetCenter.x);
        double distanceY = Math.abs((double) center.y - targetCenter.y);
        double halfWidth = size.x / 2.0;
        double halfHeight = size.y / 2.0;
        double radius = target.radius();
        double radiusSquared = radius * radius;
        double nearestX = Math.max(0.0, distanceX - halfWidth);
        double nearestY = Math.max(0.0, distanceY - halfHeight);
        if (nearestX * nearestX + nearestY * nearestY > radiusSquared) {
            return ShapeRelation.RELATION_NO_COLLIDE;
        }
        if (rough) {
            return ShapeRelation.RELATION_COLLIDE;
        }
        if (halfWidth == 0.0 && halfHeight == 0.0 && radius == 0.0) {
            return ShapeRelation.RELATION_EQUAL;
        }
        if (distanceX <= halfWidth - radius && distanceY <= halfHeight - radius) {
            return ShapeRelation.RELATION_OUTER;
        }
        double farthestX = distanceX + halfWidth;
        double farthestY = distanceY + halfHeight;
        if (farthestX * farthestX + farthestY * farthestY <= radiusSquared) {
            return ShapeRelation.RELATION_INNER;
        }
        return ShapeRelation.RELATION_COLLIDE;
    }

    private static boolean hasValidGeometry(Vector3f center, Vector3f size) {
        return center.isFinite() && Float.isFinite(size.x) && Float.isFinite(size.y)
                && size.x >= 0.0f && size.y >= 0.0f;
    }
}
