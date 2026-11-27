package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyBroadPhaseTest {
    private static final PhysicsMaterial MATERIAL = new PhysicsMaterial(0, 0);

    @Test
    void preservesMixedShapeEventsInBodyOrderAcrossSteps() {
        PhysicsWorld2D world = new PhysicsWorld2D(0.1, 0, 0);
        Random random = new Random(42);
        for (int i = 0; i < 96; i++) {
            ColliderShape shape = i % 2 == 0 ? new ColliderShape.Circle(0.6) : new ColliderShape.Box(0.5, 0.8);
            BodyType type = i % 3 == 0 ? BodyType.STATIC : BodyType.KINEMATIC;
            world.createBody(new BodyDefinition(type, shape, random.nextDouble(-10, 10), random.nextDouble(-7, 7),
                    type == BodyType.STATIC ? 0 : random.nextDouble(-3, 3), 0, 0, MATERIAL, i % 5 == 0));
        }
        boolean[][] contacts = new boolean[96][96];
        int began = 0;
        int ended = 0;
        for (int tick = 1; tick <= 18; tick++) {
            List<ContactEvent> actual = world.step();
            assertEquals(bruteForceEvents(world.bodies(), contacts, tick), actual);
            for (ContactEvent event : actual) {
                if (event.type() == ContactEvent.Type.BEGIN) {
                    began++;
                } else {
                    ended++;
                }
            }
        }
        assertTrue(began > 0);
        assertTrue(ended > 0);
    }

    @Test
    void retainsTangencyBetweenSparseBodies() {
        PhysicsWorld2D world = new PhysicsWorld2D(0.1, 0, 0);
        ColliderShape box = new ColliderShape.Box(1, 1);
        for (int i = 0; i < 500; i++) {
            world.createBody(new BodyDefinition(BodyType.STATIC, box, i * 10.0, 0, 0, 0, 0, MATERIAL, false));
        }
        BodyHandle a = world.createBody(new BodyDefinition(BodyType.STATIC, box, -10, 0, 0, 0, 0, MATERIAL, false));
        BodyHandle b = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Circle(1),
                -12, 0, 0, 0, 0, MATERIAL, false));

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, a, b, false)), world.step());
        assertTrue(world.step().isEmpty());
    }

    @Test
    void retainsVerticalTangenciesAndReportsChangesInBodyOrder() {
        PhysicsWorld2D world = new PhysicsWorld2D(0.1, 0, 0);
        ColliderShape box = new ColliderShape.Box(1, 1);
        ColliderShape circle = new ColliderShape.Circle(1);
        for (int i = 0; i < 500; i++) {
            world.createBody(new BodyDefinition(BodyType.STATIC, box, 0, 50 + i * 10.0, 0, 0, 0, MATERIAL, false));
        }
        // The higher contacts have lower IDs, opposite to the vertical sweep order.
        BodyHandle a = world.createBody(new BodyDefinition(BodyType.KINEMATIC, box, 0, -2, 0, 0, 0, MATERIAL, false));
        BodyHandle b = world.createBody(new BodyDefinition(BodyType.STATIC, circle, 0, -4, 0, 0, 0, MATERIAL, false));
        BodyHandle c = world.createBody(new BodyDefinition(BodyType.KINEMATIC, circle, 0, -10, 0, 0, 0, MATERIAL, true));
        BodyHandle d = world.createBody(new BodyDefinition(BodyType.STATIC, box, 0, -12, 0, 0, 0, MATERIAL, false));

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, a, b, false),
                new ContactEvent(1, ContactEvent.Type.BEGIN, c, d, true)), world.step());

        world.setVelocity(a, 0, 30);
        world.setVelocity(c, 0, 30);
        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.END, a, b, false),
                new ContactEvent(2, ContactEvent.Type.END, c, d, true)), world.step());
    }

    @Test
    void denseFallbackStillVisitsPairsInBodyOrder() {
        PhysicsWorld2D world = new PhysicsWorld2D(0.1, 0, 0);
        ColliderShape circle = new ColliderShape.Circle(1);
        int count = 64;
        for (int i = 0; i < count; i++) {
            world.createBody(new BodyDefinition(BodyType.STATIC, circle, i % 2, 0, 0, 0, 0, MATERIAL, true));
        }
        List<ContactEvent> actual = world.step();

        assertEquals(count * (count - 1) / 2, actual.size());
        assertEquals(bruteForceEvents(world.bodies(), new boolean[count][count], 1), actual);
        assertTrue(world.step().isEmpty());
    }

    @Test
    void keepsPairOrderAtTheFallbackThresholdAfterRemovingABody() {
        var box = new ColliderShape.Box(0.5, 0.5);
        for (boolean extraPair : new boolean[]{false, true}) {
            var world = new PhysicsWorld2D(1, 0, 0);
            var removed = world.createBody(new BodyDefinition(BodyType.STATIC, box, 100, 0, 0, 0, 0,
                    MATERIAL, true));
            for (int i = 0; i < 32; i++) {
                world.createBody(new BodyDefinition(BodyType.STATIC, box, 0, 0, 0, 0, 0, MATERIAL, true));
            }
            for (int group = 15; group >= 0; group--) {
                double center = group == 1 && extraPair ? 11.25 : 10 + 4 * group;
                world.createBody(new BodyDefinition(BodyType.STATIC, box, center + 0.5, 0, 0, 0, 0, MATERIAL, true));
                world.createBody(new BodyDefinition(BodyType.STATIC, box, center, 0, 0, 0, 0, MATERIAL, true));
            }
            assertTrue(world.removeBody(removed).isEmpty());

            List<ContactEvent> actual = world.step();

            assertEquals(extraPair ? 513 : 512, actual.size());
            assertEquals(bruteForceEvents(world.bodies(), new boolean[64][64], 1), actual);
        }
    }

    @Test
    void preservesPairOrderWhenAlternatingDenseAndSparseScans() {
        var world = new PhysicsWorld2D(1, 0, 0);
        var box = new ColliderShape.Box(0.5, 0.5);
        var definition = new BodyDefinition(BodyType.KINEMATIC, box, 0, 0, 0, 0, 0, MATERIAL, true);
        int count = 64;
        List<BodyHandle> handles = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            handles.add(world.createBody(definition));
        }
        boolean[][] contacts = new boolean[count][count];
        List<ContactEvent> initial = world.step();
        assertEquals(2016, initial.size());
        assertEquals(bruteForceEvents(world.bodies(), contacts, 1), initial);

        for (int i = 3; i < count; i++) {
            world.setVelocity(handles.get(i), 4 * i, 0);
        }
        List<ContactEvent> spread = world.step();
        assertEquals(2013, spread.size());
        assertEquals(bruteForceEvents(world.bodies(), contacts, 2), spread);

        for (int i = 3; i < count; i++) {
            world.setVelocity(handles.get(i), -4 * i, 0);
        }
        List<ContactEvent> gathered = world.step();
        assertEquals(2013, gathered.size());
        assertEquals(bruteForceEvents(world.bodies(), contacts, 3), gathered);

        for (int i = count - 1; i >= 8; i--) {
            assertEquals(i, world.removeBody(handles.get(i)).size());
        }
        for (int i = 0; i < 8; i++) {
            world.setVelocity(handles.get(i), 0, 0);
        }
        assertTrue(world.step().isEmpty());

        var added = world.createBody(definition);
        List<ContactEvent> expected = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            expected.add(new ContactEvent(5, ContactEvent.Type.BEGIN, handles.get(i), added, true));
        }
        assertEquals(expected, world.step());
    }

    @Test
    void findsNewContactsAfterGrowingFailingAndShrinkingTheBroadPhase() {
        var world = new PhysicsWorld2D(1, 0, 0);
        var small = new ColliderShape.Circle(0.25);
        var moving = world.createBody(new BodyDefinition(BodyType.DYNAMIC, small, 0, 0, 0, 0, 1, MATERIAL, false));
        var wall = world.createBody(new BodyDefinition(BodyType.STATIC, small, 0, 4, 0, 0, 0, MATERIAL, false));
        List<BodyHandle> sensors = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            sensors.add(world.createBody(new BodyDefinition(BodyType.STATIC, small, 4 * i, 0, 0, 0, 0,
                    MATERIAL, true)));
        }
        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, moving, sensors.get(0), true)), world.step());

        var huge = new ColliderShape.Circle(Double.MAX_VALUE);
        var first = world.createBody(new BodyDefinition(BodyType.STATIC, huge, 1000, 1000, 0, 0, 0,
                MATERIAL, false));
        var second = world.createBody(new BodyDefinition(BodyType.DYNAMIC, huge, 1000, 1000, 0, 0, 1,
                MATERIAL, false));
        var before = world.bodies();
        assertThrows(ArithmeticException.class, world::step);
        assertEquals(1, world.tick());
        assertEquals(before, world.bodies());

        assertTrue(world.removeBody(first).isEmpty());
        assertTrue(world.removeBody(second).isEmpty());
        for (BodyHandle sensor : sensors) {
            world.removeBody(sensor);
        }
        world.setVelocity(moving, 0, 3.5);

        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.BEGIN, moving, wall, false)), world.step());
        assertEquals(3.5, world.state(moving).y());
        assertEquals(0, world.state(moving).velocityY());
    }

    private static List<ContactEvent> bruteForceEvents(List<BodyState> states, boolean[][] previous, long tick) {
        List<ContactEvent> events = new ArrayList<>();
        for (int first = 0; first < states.size(); first++) {
            BodyState a = states.get(first);
            for (int second = first + 1; second < states.size(); second++) {
                BodyState b = states.get(second);
                boolean intersects = CollisionGeometry.intersects(a.shape(), a.x(), a.y(), b.shape(), b.x(), b.y());
                if (intersects != previous[first][second]) {
                    ContactEvent.Type type = intersects ? ContactEvent.Type.BEGIN : ContactEvent.Type.END;
                    events.add(new ContactEvent(tick, type, a.handle(), b.handle(), a.sensor() || b.sensor()));
                    previous[first][second] = intersects;
                }
            }
        }
        return events;
    }
}
