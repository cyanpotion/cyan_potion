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

/**
 * Coefficients used when resolving contacts between rigid bodies.
 *
 * @param friction finite, nonnegative coefficient of friction
 * @param restitution coefficient of restitution between zero and one, inclusive
 */
public record PhysicsMaterial(double friction, double restitution) {
    /** A frictionless material with zero restitution. */
    public static final PhysicsMaterial DEFAULT = new PhysicsMaterial(0, 0);

    /**
     * Defines a contact material with the given coefficients.
     *
     * @throws IllegalArgumentException if a coefficient is nonfinite or outside its range
     */
    public PhysicsMaterial {
        if (!Double.isFinite(friction) || friction < 0) {
            throw new IllegalArgumentException("Friction must be finite and nonnegative");
        }
        if (!Double.isFinite(restitution) || restitution < 0 || restitution > 1) {
            throw new IllegalArgumentException("Restitution must be between zero and one");
        }
    }
}
