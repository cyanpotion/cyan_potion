package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhysicsSolverSettingsTest {
    private static final PhysicsMaterial ELASTIC = new PhysicsMaterial(0, 1);

    @Test
    void separatesSmallShapesUsingAWorldSpecificPositionTolerance() {
        assertEquals(0, separation(PhysicsSolverSettings.DEFAULT));
        double separation = separation(new PhysicsSolverSettings(8, 8, 1e-9, 0.001, 0.5, 0.05));
        assertTrue(separation > 0.0001999 && separation <= 0.0002);
    }

    @Test
    void allowsLowSpeedContactsToRebound() {
        assertEquals(0, rebound(PhysicsSolverSettings.DEFAULT), 1e-10);
        assertEquals(-0.25, rebound(new PhysicsSolverSettings(8, 8, 0.001, 0.25, 0.01, 0.005)), 1e-10);
    }

    @Test
    void rejectsInvalidSettingsBeforeAWorldCanUseThem() {
        assertThrows(IllegalArgumentException.class, () -> new PhysicsSolverSettings(0, 8, 0, 1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new PhysicsSolverSettings(8, 0, 0, 1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new PhysicsSolverSettings(8, 8, -1, 1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new PhysicsSolverSettings(8, 8, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new PhysicsSolverSettings(8, 8, 0, 1, Double.NaN, 0));
        assertThrows(IllegalArgumentException.class, () -> new PhysicsSolverSettings(8, 8, 0, 1, 0, Double.POSITIVE_INFINITY));
        assertThrows(NullPointerException.class, () -> new PhysicsWorld2D(1, 0, 0, null));
    }

    private static double separation(PhysicsSolverSettings settings) {
        PhysicsWorld2D world = new PhysicsWorld2D(1, 0, 0, settings);
        ColliderShape circle = new ColliderShape.Circle(0.0001);
        world.createBody(new BodyDefinition(BodyType.STATIC, circle, 0, 0, 0, 0, 0, ELASTIC, false));
        BodyHandle body = world.createBody(new BodyDefinition(BodyType.DYNAMIC, circle, 0, 0, 0, 0, 1, ELASTIC, false));
        world.step();
        BodyState state = world.state(body);
        return Math.hypot(state.x(), state.y());
    }

    private static double rebound(PhysicsSolverSettings settings) {
        PhysicsWorld2D world = new PhysicsWorld2D(1, 0, 0, settings);
        world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(0.1, 1),
                0.35, 0, 0, 0, 0, ELASTIC, false));
        BodyHandle body = world.createBody(new BodyDefinition(BodyType.DYNAMIC, new ColliderShape.Circle(0.1),
                0, 0, 0.25, 0, 1, ELASTIC, false));
        world.step();
        return world.state(body).velocityX();
    }
}
