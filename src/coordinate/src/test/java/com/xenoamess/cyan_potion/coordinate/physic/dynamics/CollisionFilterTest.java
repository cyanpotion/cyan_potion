package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CollisionFilterTest {
    private static final int PLAYER = 1;
    private static final int WALL = 1 << 1;
    private static final int TRIGGER = 1 << 2;
    private static final PhysicsMaterial MATERIAL = new PhysicsMaterial(0, 0);

    @Test
    void aSolidContactRequiresBothBodiesToAllowIt() {
        checkWall(PLAYER, WALL, true);
        checkWall(0, WALL, false);
        checkWall(PLAYER, 0, false);
    }

    private static void checkWall(int wallMask, int playerMask, boolean blocked) {
        PhysicsWorld2D world = new PhysicsWorld2D(0.1, 0, 0);
        BodyHandle wall = world.createBody(new BodyDefinition(BodyType.STATIC,
                new ColliderShape.Box(0.1, 1), 0.7, 0, 0, 0, 0, MATERIAL, false));
        BodyHandle player = world.createBody(new BodyDefinition(BodyType.DYNAMIC,
                new ColliderShape.Circle(0.5), 0, 0, 4, 0, 1, MATERIAL, false));
        world.setCollisionFilter(wall, new CollisionFilter(WALL, wallMask));
        world.setCollisionFilter(player, new CollisionFilter(PLAYER, playerMask));

        List<ContactEvent> events = world.step();

        if (blocked) {
            assertEquals(0, world.state(player).velocityX(), 1e-9);
            assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, wall, player, false)), events);
        } else {
            assertEquals(4, world.state(player).velocityX(), 1e-9);
            assertEquals(0.4, world.state(player).x(), 1e-9);
            assertTrue(events.isEmpty());
        }
    }

    @Test
    void enablingAndDisablingSensorContactsReportsOneTransitionPerStep() {
        PhysicsWorld2D world = new PhysicsWorld2D(0.1, 0, 0);
        ColliderShape shape = new ColliderShape.Circle(1);
        BodyHandle sensor = world.createBody(new BodyDefinition(BodyType.STATIC, shape, 0, 0, 0, 0, 0, MATERIAL, true));
        BodyHandle body = world.createBody(new BodyDefinition(BodyType.STATIC, shape, 1, 0, 0, 0, 0, MATERIAL, false));
        CollisionFilter disabled = new CollisionFilter(TRIGGER, 0);
        world.setCollisionFilter(sensor, disabled);
        world.setCollisionFilter(body, new CollisionFilter(PLAYER, TRIGGER));
        assertTrue(world.step().isEmpty());

        world.setCollisionFilter(sensor, new CollisionFilter(TRIGGER, PLAYER));
        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.BEGIN, sensor, body, true)), world.step());
        assertTrue(world.step().isEmpty());

        world.setCollisionFilter(sensor, disabled);
        assertEquals(List.of(new ContactEvent(4, ContactEvent.Type.END, sensor, body, true)), world.step());
        assertTrue(world.step().isEmpty());
    }

    @Test
    void newBodiesUseTheDefaultFilterAndHandlesStayWorldLocal() {
        PhysicsWorld2D world = new PhysicsWorld2D(0.1, 0, 0);
        BodyHandle body = world.createBody(new BodyDefinition(BodyType.STATIC,
                new ColliderShape.Circle(1), 0, 0, 0, 0, 0, MATERIAL, false));

        assertEquals(CollisionFilter.DEFAULT, world.collisionFilter(body));
        assertThrows(IllegalArgumentException.class, () -> new CollisionFilter(0, WALL));
        assertThrows(NullPointerException.class, () -> world.setCollisionFilter(body, null));
        PhysicsWorld2D other = new PhysicsWorld2D(0.1, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> other.setCollisionFilter(body, CollisionFilter.DEFAULT));
        assertEquals(CollisionFilter.DEFAULT, world.collisionFilter(body));
    }
}
