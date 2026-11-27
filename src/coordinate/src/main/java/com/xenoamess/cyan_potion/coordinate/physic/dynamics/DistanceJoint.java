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

package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ContactSolver.MassShares;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.PhysicsWorld2D.Body;

/** The fixed center distance of a pair of bodies. Working impulses belong to a single step. */
final class DistanceJoint {
    private static final double SAME_DIRECTION_DOT = 1 - 1e-12;

    final DistanceJointHandle handle;
    private final Body a;
    private final Body b;
    private final double restLength;
    private final MassShares shares;

    DistanceJoint(DistanceJointHandle handle, Body a, Body b, double restLength) {
        this.handle = handle;
        this.a = a;
        this.b = b;
        this.restLength = restLength;
        this.shares = MassShares.of(a, b);
    }

    boolean references(Body body) {
        return a == body || b == body;
    }

    VelocityRow prepareVelocity(Impulse previous) {
        return new VelocityRow(previous);
    }

    private Direction direction(double fallbackX, double fallbackY) {
        double dx = b.nextX - a.nextX;
        double dy = b.nextY - a.nextY;
        double scale = Math.max(Math.abs(dx), Math.abs(dy));
        if (scale == 0) {
            return new Direction(fallbackX, fallbackY, -restLength);
        }
        double nx;
        double ny;
        double error;
        if (dy == 0) {
            nx = Math.copySign(1, dx);
            ny = dy;
            error = axialError(scale, a.nextX, b.nextX);
        } else if (dx == 0) {
            nx = dx;
            ny = Math.copySign(1, dy);
            error = axialError(scale, a.nextY, b.nextY);
        } else {
            double x = dx / scale;
            double y = dy / scale;
            double length = Math.hypot(x, y);
            nx = x / length;
            ny = y / length;
            error = length * scale - restLength;
        }
        if (!Double.isFinite(error)) {
            throw new ArithmeticException("Distance exceeds the supported range for joint " + handle.id());
        }
        return new Direction(nx, ny, error);
    }

    private double axialError(double distance, double start, double end) {
        if (Double.isFinite(distance) || !Double.isFinite(start) || !Double.isFinite(end)) {
            return distance - restLength;
        }
        // Subtracting the rest length can bring an overflowing distance back into range.
        return -CollisionGeometry.axisOverlap(restLength, start, 0, end);
    }

    private record Direction(double x, double y, double positionError) {
        private double project(double normalX, double normalY, double relativeChange) {
            double dot = x * normalX + y * normalY;
            return dot >= SAME_DIRECTION_DOT ? Math.min(1, dot) * relativeChange : 0;
        }
    }

    record Impulse(double normalX, double normalY, double relativeChange) {
    }

    final class VelocityRow {
        private Direction axis;
        private double relativeChange;

        private VelocityRow(Impulse previous) {
            if (previous == null) {
                double sign = a.handle.id() < b.handle.id() ? 1 : -1;
                axis = direction(sign, 0);
            } else {
                axis = direction(previous.normalX, previous.normalY);
                relativeChange = axis.project(previous.normalX, previous.normalY, previous.relativeChange);
            }
        }

        DistanceJointHandle handle() {
            return handle;
        }

        void warmStart() {
            applyVelocity(relativeChange);
        }

        void updateAfterMove() {
            // The pre-move velocity change is already applied. Carry its projection to the new axis.
            Direction current = direction(axis.x, axis.y);
            relativeChange = current.project(axis.x, axis.y, relativeChange);
            axis = current;
        }

        void solveVelocity() {
            double speed = 0;
            if (axis.x != 0) {
                speed += (b.nextVelocityX - a.nextVelocityX) * axis.x;
            }
            if (axis.y != 0) {
                speed += (b.nextVelocityY - a.nextVelocityY) * axis.y;
            }
            double updatedChange = relativeChange - speed;
            if (!Double.isFinite(updatedChange)) {
                speed = recoverSpeed(speed);
                updatedChange = relativeChange - speed;
            }
            applyVelocity(-speed);
            relativeChange = updatedChange;
        }

        private double recoverSpeed(double speed) {
            if (!Double.isFinite(speed) && axis.x != 0 && axis.y != 0
                    && Double.isFinite(a.nextVelocityX) && Double.isFinite(a.nextVelocityY)
                    && Double.isFinite(b.nextVelocityX) && Double.isFinite(b.nextVelocityY)) {
                speed = ContactSolver.exactRelativeSpeed(a, b, axis.x, axis.y);
            }
            if (!Double.isFinite(relativeChange - speed)) {
                throw new ArithmeticException("Velocity exceeds the supported range for joint " + handle.id());
            }
            return speed;
        }

        private void applyVelocity(double change) {
            if (change == 0) {
                return;
            }
            if (shares.a() > 0) {
                double changeA = shares.a() * change;
                a.nextVelocityX -= changeA * axis.x;
                a.nextVelocityY -= changeA * axis.y;
            }
            if (shares.b() > 0) {
                double changeB = shares.b() * change;
                b.nextVelocityX += changeB * axis.x;
                b.nextVelocityY += changeB * axis.y;
            }
        }

        boolean correctPosition(double cap) {
            Direction current = direction(axis.x, axis.y);
            double error = current.positionError;
            if (error == 0) {
                return false;
            }
            double correction = Math.max(-cap, Math.min(cap, error));
            double x = correction * current.x;
            double y = correction * current.y;
            if (shares.a() > 0) {
                a.nextX += shares.a() * x;
                a.nextY += shares.a() * y;
            }
            if (shares.b() > 0) {
                b.nextX -= shares.b() * x;
                b.nextY -= shares.b() * y;
            }
            return true;
        }

        Impulse stageWarmStart() {
            Direction current = direction(axis.x, axis.y);
            a.nextHasWarmStart = true;
            b.nextHasWarmStart = true;
            return new Impulse(current.x, current.y, current.project(axis.x, axis.y, relativeChange));
        }
    }
}
