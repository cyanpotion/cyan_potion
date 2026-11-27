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


import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.cyan_potion.base.areas.AbstractMutableArea;
import com.xenoamess.cyan_potion.coordinate.AbstractEntityScene;
import com.xenoamess.cyan_potion.coordinate.entity.AbstractEntity;
import com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation;
import com.xenoamess.cyan_potion.coordinate.physic.shape_relation_judges.ShapeRelationJudge;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.apache.commons.lang3.NotImplementedException;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_COLLIDE;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_INNER;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_OUTER;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_UNDEFINED;

/**
 * Shape is a shape of something.
 * shape is used for calculating collide or something.
 * every entity have a shape (if you want to use collide for it)
 *
 * Equality and hashing depend on the owning entity's identity and current geometry.
 * Use a snapshot as a hash key when the live shape can change.
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode
@ToString
public abstract class AbstractShape implements AbstractMutableArea {
    static final long MAX_ENUMERATED_BOXES = 1L << 20;
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(AbstractShape.class);

    /**
     * Constant <code>STRING_RELATION="relation"</code>
     */
    public static final String STRING_RELATION = "relation";

    @Getter
    private static final Map<ImmutablePair<Class, Class>, ShapeRelationJudge>
            SHAPE_RELATION_JUDGES = new ConcurrentHashMap<>();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    @Setter
    private volatile AbstractEntity entity;

    @Getter
    @Setter
    private Vector3f centerPos;

    @Getter
    @Setter
    private Vector3f size;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile AbstractEntityScene registeredScene;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Set<ImmutablePair<Integer, Integer>> registeredBoxes = Set.of();

    /**
     * <p>Constructor for AbstractShape.</p>
     *
     * @param entity    a {@link com.xenoamess.cyan_potion.coordinate.entity.AbstractEntity} object.
     * @param centerPos centerPos
     * @param size      a {@link org.joml.Vector3f} object.
     */
    public AbstractShape(AbstractEntity entity, Vector3f centerPos,
                         Vector3f size) {
        this.setEntity(entity);
        this.setCenterPos(new Vector3f(centerPos));
        this.setSize(new Vector3f(size));
    }

    /**
     * <p>Constructor for AbstractShape.</p>
     *
     * @param shape shape
     */
    public AbstractShape(AbstractShape shape) {
        this(shape.getEntity(), shape.getCenterPos(), shape.getSize());
    }

    /**
     * Resolves exact overloads, registered rules, and the geometry fallbacks for the two shapes.
     *
     * @param k     shape.
     * @param v     another shape.
     * @param rough if rough.
     * @param <K>   shape class.
     * @param <V>   another shape class.
     * @return return
     */
    public static <K extends AbstractShape, V extends AbstractShape> ShapeRelation relation(K k, V v, boolean rough) {
        ShapeRelation res;
        try {
            res = builtInRelation(k, v, rough);
        } catch (RuntimeException | Error ignored) {
            // Let reflective dispatch report the failed overload and apply its usual fallback.
            res = RELATION_UNDEFINED;
        }
        if (res != RELATION_UNDEFINED) {
            return res;
        }
        res = invokeRelation(k, v, v.getClass(), rough);
        if (res != RELATION_UNDEFINED) {
            return res;
        }
        res = reverseRelation(invokeRelation(v, k, k.getClass(), rough));
        if (res != RELATION_UNDEFINED) {
            return res;
        }

        ShapeRelationJudge shapeComparator =
                getSHAPE_RELATION_JUDGES().get(
                        new ImmutablePair(k.getClass(), v.getClass()));
        if (shapeComparator == null) {
            shapeComparator =
                    getSHAPE_RELATION_JUDGES().get(
                            new ImmutablePair(v.getClass(), k.getClass()));
            if (shapeComparator != null) {
                res = reverseRelation(shapeComparator.relation(v, k, rough));
            }
        } else {
            res = shapeComparator.relation(k, v, rough);
        }
        if (res != RELATION_UNDEFINED) {
            return res;
        }
        if (k instanceof ShapeGroup group) {
            return group.relationWithChildren(v);
        }
        if (v instanceof ShapeGroup group) {
            return group.relationWithChildren(k);
        }
        res = inheritedRelation(k, v, rough);
        return res != RELATION_UNDEFINED ? res : reverseRelation(inheritedRelation(v, k, rough));
    }

    private static ShapeRelation builtInRelation(AbstractShape first, AbstractShape second, boolean rough) {
        Class<?> firstType = first.getClass();
        Class<?> secondType = second.getClass();
        if (firstType == HorizontalRectangle.class) {
            var rectangle = (HorizontalRectangle) first;
            if (secondType == HorizontalRectangle.class) {
                return rectangle.relation((HorizontalRectangle) second, rough);
            }
            if (secondType == Circle.class) {
                return rectangle.relation((Circle) second, rough);
            }
        } else if (firstType == Circle.class) {
            var circle = (Circle) first;
            if (secondType == Circle.class) {
                return circle.relation((Circle) second, rough);
            }
            if (secondType == HorizontalRectangle.class) {
                return reverseRelation(((HorizontalRectangle) second).relation(circle, rough));
            }
        }
        return RELATION_UNDEFINED;
    }

    private static ShapeRelation invokeRelation(AbstractShape source, AbstractShape target, Class<?> targetType,
                                                 boolean rough) {
        try {
            Method method = source.getClass().getMethod(STRING_RELATION, targetType, boolean.class);
            return (ShapeRelation) method.invoke(source, target, rough);
        } catch (NoSuchMethodException ignored) {
            return RELATION_UNDEFINED;
        } catch (IllegalAccessException | InvocationTargetException failure) {
            LOGGER.error("AbstractShape.relation(K k, V v, boolean rough) fails:", failure);
            return RELATION_UNDEFINED;
        }
    }

    private static ShapeRelation inheritedRelation(AbstractShape source, AbstractShape target, boolean rough) {
        // AbstractShape.relation(AbstractShape, boolean) is the shared dispatch entry point.
        for (Class<?> type = target.getClass().getSuperclass(); type != AbstractShape.class; type = type.getSuperclass()) {
            ShapeRelation relation = invokeRelation(source, target, type, rough);
            if (relation != RELATION_UNDEFINED) {
                return relation;
            }
        }
        return RELATION_UNDEFINED;
    }

    private static ShapeRelation reverseRelation(ShapeRelation relation) {
        if (relation == RELATION_INNER) {
            return RELATION_OUTER;
        }
        if (relation == RELATION_OUTER) {
            return RELATION_INNER;
        }
        return relation;
    }

    /**
     * <p>relation.</p>
     *
     * @param shape the other shape
     * @param rough if true, then only return RELATION_UNDEFINED = -1,
     *              RELATION_NO_COLLIDE = 0,or RELATION_COLLIDE = 1;
     *              if false, then can return all the 6 status.
     * @return return the relationship between the two shapes.
     */
    public ShapeRelation relation(AbstractShape shape, boolean rough) {
        return relation(this, shape, rough);
    }

    /**
     * <p>minX.</p>
     *
     * @return a float.
     */
    public float minX() {
        return this.getCenterPos().x - this.getSize().x / 2;
    }

    /**
     * <p>maxX.</p>
     *
     * @return a float.
     */
    public float maxX() {
        return this.getCenterPos().x + this.getSize().x / 2;
    }

    /**
     * <p>minY.</p>
     *
     * @return a float.
     */
    public float minY() {
        return this.getCenterPos().y - this.getSize().y / 2;
    }

    /**
     * <p>maxY.</p>
     *
     * @return a float.
     */
    public float maxY() {
        return this.getCenterPos().y + this.getSize().y / 2;
    }

    /**
     * detect if a point is in the shape.
     *
     * @param point the point
     * @return true/false
     */
    @SuppressWarnings("unused")
    public abstract boolean ifIn(Vector3f point);

    /**
     * Returns the spatial cells occupied by this shape. The scene retains a snapshot
     * when it installs a cell set returned by a custom shape.
     *
     * @return boxes that the shape is in.
     * box size is 128*128.
     * @throws IllegalArgumentException if the bounds exceed the spatial index's range or cell limit
     */
    public Set<ImmutablePair<Integer, Integer>> getBoxes() {
        return collectBoxes(null);
    }

    private Set<ImmutablePair<Integer, Integer>> collectBoxes(Set<ImmutablePair<Integer, Integer>> reusableBoxes) {
        float left = minX();
        float right = maxX();
        float top = minY();
        float bottom = maxY();
        if (left > right || top > bottom) {
            return new HashSet<>();
        }

        int minBoxX = boxIndex(left);
        int maxBoxX = boxIndex(right);
        int minBoxY = boxIndex(top);
        int maxBoxY = boxIndex(bottom);
        long columns = (long) maxBoxX - minBoxX + 1;
        long rows = (long) maxBoxY - minBoxY + 1;
        if (rows > MAX_ENUMERATED_BOXES / columns) {
            return getBoxesForOversizedBounds();
        }
        int boxCount = (int) (columns * rows);
        if (boxCount == 1 && reusableBoxes != null && reusableBoxes.size() == 1) {
            var previous = reusableBoxes.iterator().next();
            if (previous.left == minBoxX && previous.right == minBoxY) {
                return reusableBoxes;
            }
        }

        var firstBox = new ImmutablePair<>(minBoxX, minBoxY);
        // Both corners and the count determine equality for rectangular cell coverage.
        if (boxCount > 1 && reusableBoxes != null && reusableBoxes.size() == boxCount && reusableBoxes.contains(firstBox)
                && reusableBoxes.contains(new ImmutablePair<>(maxBoxX, maxBoxY))) {
            return reusableBoxes;
        }
        int initialCapacity = (boxCount * 4 + 2) / 3; // Round up for the default 0.75 load factor.
        Set<ImmutablePair<Integer, Integer>> boxes = new HashSet<>(initialCapacity);
        boxes.add(firstBox);
        for (long y = minBoxY; y <= maxBoxY; y++) {
            long firstX = y == minBoxY ? (long) minBoxX + 1 : minBoxX;
            for (long x = firstX; x <= maxBoxX; x++) {
                boxes.add(new ImmutablePair<>((int) x, (int) y));
            }
        }
        return boxes;
    }

    Set<ImmutablePair<Integer, Integer>> getBoxesForOversizedBounds() {
        throw spatialCellLimitExceeded();
    }

    static IllegalArgumentException spatialCellLimitExceeded() {
        return new IllegalArgumentException("Shape covers more than " + MAX_ENUMERATED_BOXES + " spatial index cells");
    }

    /**
     * Determines the spatial cell for a world coordinate on either axis.
     *
     * @param position the world coordinate
     * @return the cell index
     * @throws IllegalArgumentException if the coordinate is outside the spatial index range
     */
    public static int boxIndex(float position) {
        double cell = Math.ceil(position / AbstractEntityScene.BOX_SIZE);
        if (!Double.isFinite(cell) || cell < Integer.MIN_VALUE || cell > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Shape coordinate is outside the spatial index range: " + position);
        }
        return (int) cell;
    }

    /**
     * <p>copy.</p>
     *
     * @param source source shape.
     * @param <T>    shape class.
     * @return copied shape
     */
    public static <T extends AbstractShape> T copy(T source) {
        T res;
        try {
            Constructor<? extends AbstractShape> constructor =
                    source.getClass().getDeclaredConstructor(source.getClass());
            res = (T) constructor.newInstance(source);
        } catch (NoSuchMethodException | IllegalAccessException | InstantiationException | InvocationTargetException e) {
            throw new NotImplementedException(e.getMessage());
        }
        return res;
    }

    /**
     * <p>copy.</p>
     *
     * @return return
     */
    public AbstractShape copy() {
        return AbstractShape.copy(this);
    }

    /**
     * register the shape into the scene;
     *
     * @return if succeed with no collisions then return true;
     * else (it collide with exist shape then) return false, but it will
     * still register.
     */
    @SuppressWarnings("UnusedReturnValue")
    public boolean register() {
        AbstractEntityScene scene = getEntity().getScene();
        AbstractEntityScene previousScene = registeredScene;
        Set<ImmutablePair<Integer, Integer>> transferBoxes = null;
        if (previousScene != null && previousScene != scene) {
            // Keep the old registration if the destination bounds fail validation.
            transferBoxes = getBoxes();
            unregister();
        }
        synchronized (scene) {
            Set<ImmutablePair<Integer, Integer>> boxes = transferBoxes == null ? getBoxes() : transferBoxes;
            Set<AbstractShape> collisions = findCollisions(scene, this, boxes);
            updateRegistration(scene, boxes, collisions);
            registeredScene = scene;
            return collisions.isEmpty();
        }
    }

    /** Returns whether the shape belongs to a scene index. */
    @JsonIgnore
    public boolean isRegistered() {
        return registeredScene != null;
    }

    /** Removes this shape and its collision links from the scene it was registered in at entry. */
    public void unregister() {
        AbstractEntityScene scene = registeredScene;
        if (scene == null) {
            return;
        }
        synchronized (scene) {
            if (registeredScene != scene) {
                return;
            }
            updateRegistration(scene, Set.of(), Set.of());
            registeredScene = null;
        }
    }

    /**
     * Checks movement for the current owner. Returns false if the shape is detached
     * or if ownership changes while waiting for the scene.
     *
     * @param movementX a float.
     * @param movementY a float.
     * @return true: can move. false: cannot move.
     */
    public boolean canMove(float movementX, float movementY) {
        return checkMovement(movementX, movementY, false);
    }

    private AbstractShape projectMovement(float movementX, float movementY) {
        AbstractShape projected;
        Class<?> type = getClass();
        if (type == HorizontalRectangle.class || type == Circle.class) {
            try {
                projected = type == HorizontalRectangle.class
                        ? new HorizontalRectangle((HorizontalRectangle) this)
                        : new Circle((Circle) this);
            } catch (RuntimeException | Error failure) {
                String shape = type == HorizontalRectangle.class ? "rectangle" : "circle";
                throw new NotImplementedException("Cannot copy a " + shape + " for movement", failure);
            }
        } else {
            projected = copy();
        }
        projected.move(movementX, movementY);
        return projected;
    }

    private Set<ImmutablePair<Integer, Integer>> projectedBoxes(AbstractShape projected) {
        Class<?> type = getClass();
        if (type == HorizontalRectangle.class || type == Circle.class) {
            return projected.collectBoxes(registeredBoxes);
        }
        return projected.getBoxes();
    }

    private boolean checkMovement(float movementX, float movementY, boolean commit) {
        AbstractEntity owner = getEntity();
        AbstractEntityScene scene = owner == null ? null : owner.getScene();
        if (scene == null) {
            return false;
        }
        synchronized (scene) {
            if (getEntity() != owner) {
                return false;
            }
            AbstractShape projected = projectMovement(movementX, movementY);
            Set<ImmutablePair<Integer, Integer>> boxes = projectedBoxes(projected);
            Set<AbstractShape> collisions = findCollisions(scene, projected, boxes);
            if (!scene.getShapeCollisionSet().getOrDefault(this, Set.of()).containsAll(collisions)) {
                return false;
            }
            if (commit) {
                move(movementX, movementY);
                if (registeredScene == scene) {
                    updateRegistration(scene, boxes, collisions);
                }
            }
            return true;
        }
    }

    private Set<AbstractShape> findCollisions(AbstractEntityScene scene, AbstractShape candidate,
                                              Set<ImmutablePair<Integer, Integer>> boxes) {
        boolean canRepeatCandidates = boxes.size() > 1;
        Set<AbstractShape> visited = null;
        Set<AbstractShape> collisions = null;
        for (var box : boxes) {
            for (AbstractShape other : scene.getBoxToShapeMap().getOrDefault(box, Set.of())) {
                if (other == this) {
                    continue;
                }
                if (canRepeatCandidates) {
                    if (visited == null) {
                        visited = newIdentitySet();
                    }
                    if (!visited.add(other)) {
                        continue;
                    }
                }
                if (collidesInScene(candidate, other)) {
                    if (collisions == null) {
                        collisions = newIdentitySet();
                    }
                    collisions.add(other);
                }
            }
        }
        return collisions == null ? Set.of() : collisions;
    }

    private static boolean collidesInScene(AbstractShape candidate, AbstractShape other) {
        if (candidate.getClass() == ShapeGroup.class) {
            Class<?> otherType = other.getClass();
            // The built-in group's instance relation checks its children. Include extension rules in the index.
            if (!SHAPE_RELATION_JUDGES.isEmpty()
                    || (otherType != ShapeGroup.class && otherType != HorizontalRectangle.class
                    && otherType != Circle.class)) {
                return relation(candidate, other, true) == RELATION_COLLIDE;
            }
        }
        return candidate.relation(other, true) == RELATION_COLLIDE;
    }

    private void updateRegistration(AbstractEntityScene scene, Set<ImmutablePair<Integer, Integer>> boxes,
                                    Set<AbstractShape> collisions) {
        if (boxes != registeredBoxes) {
            Class<?> type = getClass();
            if (type != HorizontalRectangle.class && type != Circle.class && type != ShapeGroup.class) {
                // A custom shape can reuse the same cell set for later reads or previews.
                boxes = registeredBoxes.equals(boxes) ? registeredBoxes : Set.copyOf(boxes);
            }
        }
        if (boxes != registeredBoxes) {
            var spatialIndex = scene.getBoxToShapeMap();
            for (var box : registeredBoxes) {
                if (!boxes.contains(box)) {
                    spatialIndex.computeIfPresent(box, (ignored, shapes) -> {
                        shapes.remove(this);
                        return shapes.isEmpty() ? null : shapes;
                    });
                }
            }
            for (var box : boxes) {
                if (!registeredBoxes.contains(box)) {
                    spatialIndex.computeIfAbsent(box, ignored -> newIdentitySet()).add(this);
                }
            }
            registeredBoxes = boxes;
        }

        var collisionIndex = scene.getShapeCollisionSet();
        Set<AbstractShape> previous = collisionIndex.getOrDefault(this, Set.of());
        if (collisions.equals(previous)) {
            return;
        }
        if (collisions.isEmpty()) {
            collisionIndex.remove(this);
        } else {
            collisionIndex.put(this, collisions);
        }
        for (AbstractShape other : previous) {
            if (!collisions.contains(other)) {
                collisionIndex.computeIfPresent(other, (ignored, overlaps) -> {
                    overlaps.remove(this);
                    return overlaps.isEmpty() ? null : overlaps;
                });
            }
        }
        for (AbstractShape other : collisions) {
            if (!previous.contains(other)) {
                collisionIndex.computeIfAbsent(other, ignored -> newIdentitySet()).add(this);
            }
        }
    }

    private static Set<AbstractShape> newIdentitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    /**
     * Moves the shape and refreshes its active scene registration.
     *
     * @param movementX a float.
     * @param movementY a float.
     */
    public void forceMove(float movementX, float movementY) {
        while (true) {
            AbstractEntityScene scene = registeredScene;
            if (scene == null) {
                move(movementX, movementY);
                return;
            }
            synchronized (scene) {
                if (registeredScene != scene) {
                    continue;
                }
                AbstractShape projected = projectMovement(movementX, movementY);
                Set<ImmutablePair<Integer, Integer>> boxes = projectedBoxes(projected);
                Set<AbstractShape> collisions = findCollisions(scene, projected, boxes);
                move(movementX, movementY);
                if (registeredScene == scene) {
                    updateRegistration(scene, boxes, collisions);
                }
                return;
            }
        }
    }

    /**
     * Tries to move the shape in its owning scene. Returns false if the shape is detached
     * or if ownership changes while waiting for the scene.
     *
     * @param movementX a float.
     * @param movementY a float.
     * @return a boolean.
     */
    @SuppressWarnings("unused")
    public boolean tryMove(float movementX, float movementY) {
        return checkMovement(movementX, movementY, true);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AbstractShape)) {
            return false;
        }
        AbstractShape that = (AbstractShape) o;
        return getEntity() == that.getEntity() &&
                Objects.equals(getCenterPos(), that.getCenterPos()) &&
                Objects.equals(getSize(), that.getSize());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int hashCode() {
        int hash = System.identityHashCode(getEntity());
        hash = 31 * hash + Objects.hashCode(getCenterPos());
        return 31 * hash + Objects.hashCode(getSize());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public float getCenterPosX() {
        return this.getCenterPos().x();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public float getCenterPosY() {
        return this.getCenterPos().y();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setCenterPosX(float centerPosX) {
        this.getCenterPos().x = centerPosX;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setCenterPosY(float centerPosY) {
        this.getCenterPos().y = centerPosY;
    }

    @Override
    public void moveX(float movementX) {
        if (movementX != 0f) {
            setCenterPosX(getCenterPosX() + movementX);
        }
    }

    @Override
    public void moveY(float movementY) {
        if (movementY != 0f) {
            setCenterPosY(getCenterPosY() + movementY);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public float getLeftTopPosX() {
        return this.getCenterPosX() - getWidth() / 2F;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public float getLeftTopPosY() {
        return this.getCenterPosY() - getHeight() / 2F;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setLeftTopPosX(float newLeftTopPosX) {
        this.setCenterPosX(newLeftTopPosX + getWidth() / 2);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setLeftTopPosY(float newLeftTopPosY) {
        this.setCenterPosY(newLeftTopPosY + getHeight() / 2);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public float getWidth() {
        return this.getSize().x();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public float getHeight() {
        return this.getSize().y();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setWidth(float newWidth) {
        this.getSize().x = newWidth;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setHeight(float newHeight) {
        this.getSize().y = newHeight;
    }

}
