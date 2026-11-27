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

package com.xenoamess.cyan_potion.rpg_module.units;

import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.coordinate.AbstractEntityScene;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderCast2D;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import com.xenoamess.cyan_potion.rpg_module.RpgModuleDataCenter;
import com.xenoamess.cyan_potion.rpg_module.event_unit.EventUnit;
import com.xenoamess.cyan_potion.rpg_module.render.WalkingAnimation4DirsResource;
import com.xenoamess.cyan_potion.rpg_module.world.World;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.joml.Vector3f;

import java.util.Set;

/**
 * <p>Player class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
public class Player extends Unit {
    /**
     * <p>Constructor for Unit.</p>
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
    @SuppressWarnings("unused")
    public Player(
            AbstractEntityScene scene,
            float centerPosX, float centerPosY,
            float width, float height,
            int layer,
            Bindable bindable,
            AbstractShape shape) {
        super(
                scene,
                centerPosX, centerPosY,
                width, height,
                layer,
                bindable, shape
        );
    }

    /**
     * <p>Constructor for Unit.</p>
     *
     * @param scene      a {@link com.xenoamess.cyan_potion.coordinate.AbstractEntityScene} object.
     * @param bindable   a {@link com.xenoamess.cyan_potion.base.render.Bindable} object.
     * @param centerPosX a float.
     * @param centerPosY a float.
     * @param width      a float.
     * @param height     a float.
     * @param layer      a int.
     */
    @SuppressWarnings("unused")
    public Player(
            AbstractEntityScene scene,
            float centerPosX, float centerPosY,
            float width, float height,
            int layer,
            Bindable bindable) {
        super(
                scene,
                centerPosX, centerPosY,
                width, height,
                layer,
                bindable
        );
    }

    /**
     * <p>Constructor for Unit.</p>
     *
     * @param scene                             a {@link com.xenoamess.cyan_potion.coordinate.AbstractEntityScene}
     *                                         object.
     * @param walkingAnimation4DirsResourceInfo walkingAnimation4DirsResourceInfo
     * @param resourceManager                   a {@link com.xenoamess.cyan_potion.base.memory.ResourceManager} object.
     * @param centerPosX                        a float.
     * @param centerPosY                        a float.
     * @param width                             a float.
     * @param height                            a float.
     * @param layer                             a int.
     */
    public Player(
            AbstractEntityScene scene,
            float centerPosX, float centerPosY,
            float width, float height,
            int layer,
            ResourceInfo<WalkingAnimation4DirsResource> walkingAnimation4DirsResourceInfo,
            ResourceManager resourceManager) {
        super(
                scene,
                centerPosX, centerPosY,
                width, height,
                layer,
                walkingAnimation4DirsResourceInfo,
                resourceManager
        );
    }

    @Override
    public boolean canMove(float movementX, float movementY) {
        if (getScene() instanceof World world) {
            synchronized (world) {
                return !violatesRpgMovementRules(world, movementX, movementY) && super.canMove(movementX, movementY);
            }
        }
        return super.canMove(movementX, movementY);
    }

    @Override
    public boolean tryMove(float movementX, float movementY) {
        if (getScene() instanceof World world) {
            synchronized (world) {
                return !violatesRpgMovementRules(world, movementX, movementY) && super.tryMove(movementX, movementY);
            }
        }
        return super.tryMove(movementX, movementY);
    }

    private boolean violatesRpgMovementRules(World world, float movementX, float movementY) {
        var map = world.getGameMap();
        if (world.getPlayer() == this && map != null) {
            int scrollType = map.getGameMapJson().scrollType;
            boolean finiteX = scrollType == 0 || scrollType == 1; // No loop or vertical loop.
            boolean finiteY = scrollType == 0 || scrollType == 2; // No loop or horizontal loop.
            if ((finiteX && movesFartherOutsideMap(getCenterPosX(), movementX, map.getWidth()))
                    || (finiteY && movesFartherOutsideMap(getCenterPosY(), movementY, map.getHeight()))) {
                return true;
            }
        }
        return entersTouchingEvent(world, movementX, movementY)
                || crossesBlockingEvent(world, movementX, movementY);
    }

    private static boolean movesFartherOutsideMap(float position, float movement, int tileCount) {
        float destination = position + movement;
        float lastTileCenter = (tileCount - 1) * (float) RpgModuleDataCenter.TILE_SIZE;
        // A map switch can leave the player outside the new map while they move back in.
        return destination < Math.min(0, position) || destination > Math.max(lastTileCenter, position);
    }

    private boolean crossesBlockingEvent(World world, float movementX, float movementY) {
        int tileSize = RpgModuleDataCenter.TILE_SIZE;
        boolean longStep = Math.abs(movementX) > tileSize || Math.abs(movementY) > tileSize;
        if (!longStep && (movementX == 0 || movementY == 0)) {
            return false;
        }
        AbstractShape playerShape = getShape();
        if (playerShape == null || playerShape.getClass() != HorizontalRectangle.class) {
            return false;
        }
        Vector3f start = playerShape.getCenterPos();
        Vector3f size = playerShape.getSize();
        float endX = start.x + movementX;
        float endY = start.y + movementY;
        if (!Float.isFinite(endX) || !Float.isFinite(endY)
                || !Float.isFinite(size.x) || !Float.isFinite(size.y) || size.x <= 0 || size.y <= 0) {
            return false;
        }
        var playerBox = new ColliderShape.Box(size.x / 2.0, size.y / 2.0);
        var cells = world.getBoxToShapeMap();
        if (!longStep) {
            float halfWidth = size.x / 2f;
            float halfHeight = size.y / 2f;
            int firstX = AbstractShape.boxIndex(Math.min(start.x, endX) - halfWidth);
            int lastX = AbstractShape.boxIndex(Math.max(start.x, endX) + halfWidth);
            int firstY = AbstractShape.boxIndex(Math.min(start.y, endY) - halfHeight);
            int lastY = AbstractShape.boxIndex(Math.max(start.y, endY) + halfHeight);
            long rows = (long) lastY - firstY + 1;
            long columns = (long) lastX - firstX + 1;
            // Choose the smaller of the covered rectangle and the occupied cells.
            if (columns <= cells.size() / rows) {
                for (long y = firstY; y <= lastY; y++) {
                    for (long x = firstX; x <= lastX; x++) {
                        var bucket = cells.get(ImmutablePair.of((int) x, (int) y));
                        if (bucket != null && crossesEventInBucket(bucket, playerBox, start, endX, endY)) {
                            return true;
                        }
                    }
                }
                return false;
            }
        }
        for (Set<AbstractShape> bucket : cells.values()) {
            if (crossesEventInBucket(bucket, playerBox, start, endX, endY)) {
                return true;
            }
        }
        return false;
    }

    private static boolean crossesEventInBucket(Set<AbstractShape> bucket, ColliderShape.Box playerBox,
                                                Vector3f start, float endX, float endY) {
        float minX = Math.min(start.x, endX);
        float minY = Math.min(start.y, endY);
        float maxX = Math.max(start.x, endX);
        float maxY = Math.max(start.y, endY);
        for (AbstractShape candidate : bucket) {
            if (!(candidate.getEntity() instanceof EventUnit) || candidate.getClass() != HorizontalRectangle.class) {
                continue;
            }
            Vector3f target = candidate.getCenterPos();
            Vector3f targetSize = candidate.getSize();
            if (start.z != target.z || !target.isFinite() || !Float.isFinite(targetSize.x)
                    || !Float.isFinite(targetSize.y) || targetSize.x <= 0 || targetSize.y <= 0) {
                continue;
            }
            double halfWidth = targetSize.x / 2.0;
            double halfHeight = targetSize.y / 2.0;
            double rangeX = playerBox.halfWidth() + halfWidth;
            double rangeY = playerBox.halfHeight() + halfHeight;
            if (target.x + rangeX < minX || target.x - rangeX > maxX
                    || target.y + rangeY < minY || target.y - rangeY > maxY) {
                continue;
            }
            var hit = ColliderCast2D.cast(playerBox, start.x, start.y, (double) endX - start.x,
                    (double) endY - start.y, new ColliderShape.Box(halfWidth, halfHeight), target.x, target.y, 0, 0)
                    .orElse(null);
            if (hit != null && !hit.initialOverlap() && hit.fraction() < 1) {
                return true;
            }
        }
        return false;
    }

    private boolean entersTouchingEvent(World world, float movementX, float movementY) {
        AbstractShape playerShape = getShape();
        if (playerShape == null || playerShape.getClass() != HorizontalRectangle.class) {
            return false;
        }
        Set<AbstractShape> neighbors = world.getShapeCollisionSet().get(playerShape);
        if (neighbors == null) {
            return false;
        }
        Vector3f size = playerShape.getSize();
        if (size.x <= 0 || size.y <= 0) {
            return false;
        }
        Vector3f center = playerShape.getCenterPos();
        float nextX = center.x + movementX;
        float nextY = center.y + movementY;
        // The scene counts touching edges as an existing collision, which normally permits movement within it.
        for (AbstractShape neighbor : neighbors) {
            if (!(neighbor.getEntity() instanceof EventUnit) || neighbor.getClass() != HorizontalRectangle.class) {
                continue;
            }
            Vector3f eventSize = neighbor.getSize();
            if (eventSize.x <= 0 || eventSize.y <= 0) {
                continue;
            }
            Vector3f eventCenter = neighbor.getCenterPos();
            double touchingDistanceX = ((double) size.x + eventSize.x) / 2;
            double touchingDistanceY = ((double) size.y + eventSize.y) / 2;
            double currentDistanceX = Math.abs((double) center.x - eventCenter.x);
            double currentDistanceY = Math.abs((double) center.y - eventCenter.y);
            boolean touching = currentDistanceX <= touchingDistanceX && currentDistanceY <= touchingDistanceY
                    && (currentDistanceX == touchingDistanceX || currentDistanceY == touchingDistanceY);
            if (touching && Math.abs((double) nextX - eventCenter.x) < touchingDistanceX
                    && Math.abs((double) nextY - eventCenter.y) < touchingDistanceY) {
                return true;
            }
        }
        return false;
    }
}
