package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
