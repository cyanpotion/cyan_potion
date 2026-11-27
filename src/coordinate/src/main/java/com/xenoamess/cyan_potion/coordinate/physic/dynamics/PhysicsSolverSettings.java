package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

/** Solver limits in the units of a fixed-step rigid-body world. */
public record PhysicsSolverSettings(int velocityIterations, int positionIterations, double positionTolerance,
                                    double positionCorrectionLimit, double restitutionSpeedThreshold,
                                    double warmStartSeparationSpeed) {
    public static final PhysicsSolverSettings DEFAULT = new PhysicsSolverSettings(8, 8, 0.001, 0.25, 0.5, 0.05);

    /**
     * Position values are in world units and speed values are in world units per second.
     * The correction limit bounds each contact or joint correction before applying solver relaxation.
     */
    public PhysicsSolverSettings {
        if (velocityIterations <= 0 || positionIterations <= 0) {
            throw new IllegalArgumentException("Solver iteration counts must be positive");
        }
        requireNonnegative(positionTolerance, "Position tolerance");
        if (!Double.isFinite(positionCorrectionLimit) || positionCorrectionLimit <= 0) {
            throw new IllegalArgumentException("Position correction limit must be finite and positive");
        }
        requireNonnegative(restitutionSpeedThreshold, "Restitution speed threshold");
        requireNonnegative(warmStartSeparationSpeed, "Warm-start separation speed");
    }

    private static void requireNonnegative(double value, String name) {
        if (!Double.isFinite(value) || value < 0) {
            throw new IllegalArgumentException(name + " must be finite and nonnegative");
        }
    }
}
