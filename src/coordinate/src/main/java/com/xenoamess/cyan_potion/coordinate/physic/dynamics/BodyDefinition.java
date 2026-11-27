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

import java.util.Objects;

/**
 * Initial state of a rigid body. Positions refer to the center of the collider.
 *
 * @param type how the body participates in the simulation
 * @param shape collider geometry
 * @param x initial horizontal position
 * @param y initial vertical position
 * @param velocityX initial horizontal velocity
 * @param velocityY initial vertical velocity
 * @param mass positive mass for a dynamic body, zero otherwise
 * @param material contact friction and restitution
 * @param sensor whether contacts are reported without applying a collision response
 */
public record BodyDefinition(BodyType type, ColliderShape shape, double x, double y, double velocityX,
                             double velocityY, double mass, PhysicsMaterial material, boolean sensor) {
    /**
     * Defines a body with positions, velocities and mass compatible with its type.
     *
     * @throws NullPointerException if the type, shape or material is null
     * @throws IllegalArgumentException if any numeric value violates the body's constraints
     */
    public BodyDefinition {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(shape, "shape");
        Objects.requireNonNull(material, "material");
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException("Body position must be finite");
        }
        if (!Double.isFinite(velocityX) || !Double.isFinite(velocityY)) {
            throw new IllegalArgumentException("Body velocity must be finite");
        }
        if (type == BodyType.DYNAMIC) {
            double inverseMass = 1.0 / mass;
            if (!Double.isFinite(mass) || mass <= 0 || !Double.isFinite(inverseMass) || inverseMass == 0) {
                throw new IllegalArgumentException("Dynamic body mass and inverse mass must be finite and positive");
            }
        } else if (mass != 0) {
            throw new IllegalArgumentException("Static and kinematic body mass must be zero");
        }
        if (type == BodyType.STATIC && (velocityX != 0 || velocityY != 0)) {
            throw new IllegalArgumentException("Static body velocity must be zero");
        }
    }
}
