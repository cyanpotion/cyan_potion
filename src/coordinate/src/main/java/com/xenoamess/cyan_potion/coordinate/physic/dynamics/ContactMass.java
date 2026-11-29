package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

/** Inverse-mass shares for applying a relative speed change or position correction at a contact. */
public record ContactMass(double a, double b) {
    public static ContactMass ofInverseMasses(double inverseA, double inverseB) {
        double scale = Math.max(inverseA, inverseB);
        if (!(scale > 0) || !Double.isFinite(scale) || inverseA < 0 || inverseB < 0) {
            throw new IllegalArgumentException("Contact needs at least one finite positive inverse mass");
        }
        // Scaling first prevents a pair of valid inverse masses from overflowing their sum.
        double scaledA = inverseA / scale, scaledB = inverseB / scale;
        double sum = scaledA + scaledB;
        return new ContactMass(scaledA / sum, scaledB / sum);
    }

    public static double bounceSpeed(double relativeNormalSpeed, double restitution) {
        return -relativeNormalSpeed * restitution;
    }
}
