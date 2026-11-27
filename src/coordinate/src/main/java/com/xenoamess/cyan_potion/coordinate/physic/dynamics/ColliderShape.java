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

/** Geometry centered on a rigid body's position. */
public sealed interface ColliderShape permits ColliderShape.Box, ColliderShape.Circle {
    /**
     * An axis-aligned box.
     *
     * @param halfWidth finite positive distance from the center to a vertical edge
     * @param halfHeight finite positive distance from the center to a horizontal edge
     */
    record Box(double halfWidth, double halfHeight) implements ColliderShape {
        /**
         * Defines a box using its half extents.
         *
         * @throws IllegalArgumentException if either half extent is nonfinite or nonpositive
         */
        public Box {
            if (!Double.isFinite(halfWidth) || halfWidth <= 0
                    || !Double.isFinite(halfHeight) || halfHeight <= 0) {
                throw new IllegalArgumentException("Box half extents must be finite and positive");
            }
        }
    }

    /**
     * A circle.
     *
     * @param radius finite positive distance from the center to the boundary
     */
    record Circle(double radius) implements ColliderShape {
        /**
         * Defines a circle using its radius.
         *
         * @throws IllegalArgumentException if the radius is nonfinite or nonpositive
         */
        public Circle {
            if (!Double.isFinite(radius) || radius <= 0) {
                throw new IllegalArgumentException("Circle radius must be finite and positive");
            }
        }
    }
}
