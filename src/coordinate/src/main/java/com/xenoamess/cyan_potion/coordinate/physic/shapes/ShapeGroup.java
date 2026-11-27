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
import lombok.Getter;
import lombok.ToString;
import org.apache.commons.lang3.NotImplementedException;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Compound collision shape whose children are positioned in world coordinates.
 * Relations involving a group report whether any of its children collide.
 * The child instances and the list returned by {@code getShapes()} are shared with callers.
 * Register the group as a single shape and use {@link #tryMove(float, float)} or
 * {@link #forceMove(float, float)} to move its indexed geometry. After direct moves or
 * edits to the children, call {@link #register()} again to refresh the group's collision index.
 * A built-in group whose enclosing rectangle exceeds the cell limit uses its members' cells.
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class ShapeGroup extends AbstractShape {

    @Getter
    private final List<AbstractShape> shapes;

    /**
     * <p>Constructor for ShapeGroup.</p>
     *
     * @param entity    a {@link com.xenoamess.cyan_potion.coordinate.entity.AbstractEntity} object.
     * @param centerPos centerPos
     * @param size      a {@link org.joml.Vector3f} object.
     * @param shapes    the child shapes to include in this group
     */
    @SuppressWarnings("unused")
    public ShapeGroup(AbstractEntity entity, Vector3f centerPos,
                      Vector3f size, Collection<? extends AbstractShape> shapes) {
        super(entity, centerPos, size);
        this.shapes = new ArrayList<>(shapes);
    }

    /**
     * Copies the children and preserves shared instances between built-in group branches.
     *
     * @param shapeGroup shapeGroup
     */
    @SuppressWarnings("unused")
    public ShapeGroup(ShapeGroup shapeGroup) {
        this(shapeGroup, null);
    }

    private ShapeGroup(ShapeGroup shapeGroup, IdentityHashMap<AbstractShape, AbstractShape> copiesBySource) {
        super(shapeGroup);
        int memberCount = shapeGroup.shapes.size();
        shapes = new ArrayList<>(memberCount);
        if (copiesBySource == null) {
            if (memberCount < 2) {
                for (AbstractShape child : shapeGroup.shapes) {
                    shapes.add(child.copy());
                }
                return;
            }
            copiesBySource = new IdentityHashMap<>(memberCount + 1);
        }
        copiesBySource.put(shapeGroup, this);
        for (AbstractShape child : shapeGroup.shapes) {
            AbstractShape copy = copiesBySource.get(child);
            if (copy == null) {
                if (child.getClass() == ShapeGroup.class) {
                    try {
                        copy = new ShapeGroup((ShapeGroup) child, copiesBySource);
                    } catch (RuntimeException | Error failure) {
                        throw new NotImplementedException("Cannot copy a nested shape group", failure);
                    }
                } else {
                    copy = child.copy();
                    copiesBySource.put(child, copy);
                }
            }
            shapes.add(copy);
        }
    }

    @Override
    public ShapeRelation relation(AbstractShape other, boolean rough) {
        return relationWithChildren(other);
    }

    ShapeRelation relationWithChildren(AbstractShape other) {
        for (AbstractShape child : shapes) {
            if (child.relation(other, true) == ShapeRelation.RELATION_COLLIDE) {
                return ShapeRelation.RELATION_COLLIDE;
            }
        }
        return ShapeRelation.RELATION_NO_COLLIDE;
    }

    @Override
    public void move(float movementX, float movementY) {
        translate(movementX, movementY);
    }

    @Override
    public void moveX(float movementX) {
        if (movementX != 0f) {
            translate(movementX, 0f);
        }
    }

    @Override
    public void moveY(float movementY) {
        if (movementY != 0f) {
            translate(0f, movementY);
        }
    }

    private void translate(float movementX, float movementY) {
        Set<AbstractShape> moved = Collections.newSetFromMap(new IdentityHashMap<>());
        moved.add(this);
        translate(movementX, movementY, moved);
    }

    private void translate(float movementX, float movementY, Set<AbstractShape> moved) {
        super.moveX(movementX);
        super.moveY(movementY);
        for (AbstractShape child : shapes) {
            if (!moved.add(child)) {
                continue;
            }
            if (child instanceof ShapeGroup group) {
                group.translate(movementX, movementY, moved);
            } else {
                child.move(movementX, movementY);
            }
        }
    }

    @Override
    Set<ImmutablePair<Integer, Integer>> getBoxesForOversizedBounds() {
        if (getClass() != ShapeGroup.class) {
            return super.getBoxesForOversizedBounds();
        }
        Set<ImmutablePair<Integer, Integer>> boxes = new HashSet<>();
        Set<AbstractShape> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        collectMemberBoxes(boxes, visited);
        return boxes;
    }

    private void collectMemberBoxes(Set<ImmutablePair<Integer, Integer>> boxes, Set<AbstractShape> visited) {
        for (AbstractShape child : shapes) {
            if (!visited.add(child)) {
                continue;
            }
            if (child instanceof ShapeGroup group && group.getClass() == ShapeGroup.class) {
                group.collectMemberBoxes(boxes, visited);
                continue;
            }
            for (var box : child.getBoxes()) {
                boxes.add(box);
                if (boxes.size() > MAX_ENUMERATED_BOXES) {
                    throw spatialCellLimitExceeded();
                }
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @SuppressWarnings("unused")
    @Override
    public float minX() {
        float minX = Float.POSITIVE_INFINITY;
        for (AbstractShape child : shapes) {
            minX = Math.min(minX, child.minX());
        }
        return minX;
    }

    /**
     * {@inheritDoc}
     */
    @SuppressWarnings("unused")
    @Override
    public float maxX() {
        float maxX = Float.NEGATIVE_INFINITY;
        for (AbstractShape child : shapes) {
            maxX = Math.max(maxX, child.maxX());
        }
        return maxX;
    }

    /**
     * {@inheritDoc}
     */
    @SuppressWarnings("unused")
    @Override
    public float minY() {
        float minY = Float.POSITIVE_INFINITY;
        for (AbstractShape child : shapes) {
            minY = Math.min(minY, child.minY());
        }
        return minY;
    }

    /**
     * {@inheritDoc}
     */
    @SuppressWarnings("unused")
    @Override
    public float maxY() {
        float maxY = Float.NEGATIVE_INFINITY;
        for (AbstractShape child : shapes) {
            maxY = Math.max(maxY, child.maxY());
        }
        return maxY;
    }

    /**
     * {@inheritDoc}
     * <p>
     * detect if a point is in the shape.
     */
    @SuppressWarnings("unused")
    @Override
    public boolean ifIn(Vector3f point) {
        for (AbstractShape child : shapes) {
            if (child.ifIn(point)) {
                return true;
            }
        }
        return false;
    }
}
