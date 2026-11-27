package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderSlide2D.Motion;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderSlide2D.Obstacle;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderSlide2D.Status;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderSlide2D.Touch;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColliderSlide2DTest {
    @Test
    void slidesAlongAWallEvenWhenTheFirstImpactFractionIsAlmostZero() {
        var circle = new ColliderShape.Circle(0.25);
        var wall = new ColliderSlide2D.Obstacle(1, new ColliderShape.Box(0.05, 10), 0, 0);
        double startX = -0.30000000000000027;

        var motion = ColliderSlide2D.moveAndSlide(circle, startX, 0, 3 - startX, 2, List.of(wall));

        assertEquals(ColliderSlide2D.Status.RESOLVED, motion.status());
        assertEquals(-0.30, motion.x(), 1e-12);
        assertEquals(2, motion.y(), 1e-12);
        assertEquals(1, motion.touches().size());
        assertEquals(-1, motion.touches().get(0).normalX());
    }

    private static final double EPSILON = 1e-12;
    private static final ColliderShape.Box BOX = new ColliderShape.Box(0.5, 0.5);
    private static final ColliderShape.Circle CIRCLE = new ColliderShape.Circle(0.5);

    @Test
    void stopsAtThinWallWithAClearEndpointAndSlidesAlongIt() {
        Obstacle wall = new Obstacle(1, new ColliderShape.Box(0.1, 10), 0, 0);

        Motion motion = ColliderSlide2D.moveAndSlide(BOX, -5, 0, 10, 4, List.of(wall));

        assertMotion(motion, -0.6, 4, 4.4, 4, Status.RESOLVED);
        assertEquals(List.of(new Touch(1, -1, 0)), motion.touches());
    }

    @Test
    void stopsAtTheEntryFaceWhenAParallelSlabRoundsToTangency() {
        var moving = new ColliderShape.Box(0.25, 0.1);
        var target = new ColliderShape.Box(0.25, 0.4);
        List<Obstacle> obstacles = List.of(new Obstacle(1, target, 0, 0));

        Motion motion = ColliderSlide2D.moveAndSlide(moving, -2, 0.5, 4, 0, obstacles);

        assertMotion(motion, -0.5, 0.5, 1.5, 0, Status.RESOLVED);
        assertEquals(List.of(new Touch(1, -1, 0)), motion.touches());
    }

    @Test
    void movesFreelyPastAnExactCornerGraze() {
        var moving = new ColliderShape.Box(0.25, 0.1);
        var target = new ColliderShape.Box(0.25, 0.2);
        List<Obstacle> obstacles = List.of(new Obstacle(1, target, 0, 0));

        Motion motion = ColliderSlide2D.moveAndSlide(moving, -1, 0.2, 1, 0.2, obstacles);

        assertMotion(motion, 0, 0.4, 1, 0.2, Status.RESOLVED);
        assertTrue(motion.touches().isEmpty());
    }

    @Test
    void recordsTheNarrowCornerOverlapWhileSliding() {
        var box = new ColliderShape.Box(0.25, 0.25);
        List<Obstacle> obstacles = List.of(new Obstacle(1, box, 0, 0x1p-56));

        Motion motion = ColliderSlide2D.moveAndSlide(box, -1, 0.25, 1, 0.5, obstacles);

        assertMotion(motion, -0.5, 0.75, 0.5, 0.5, Status.RESOLVED);
        assertEquals(List.of(new Touch(1, -1, 0)), motion.touches());
    }

    @Test
    void slidesAlongTheTrueEntryFaceWhenRoundedSlabTimesTie() {
        var moving = new ColliderShape.Box(0.1, 0.25);
        var target = new ColliderShape.Box(0.4, 0.25);
        List<Obstacle> obstacles = List.of(new Obstacle(1, target, 0, 0));

        Motion motion = ColliderSlide2D.moveAndSlide(moving, -1, -1, 1, 1, obstacles);

        assertMotion(motion, 0, -0.5, 1, 0.5, Status.RESOLVED);
        assertEquals(List.of(new Touch(1, 0, -1)), motion.touches());
    }

    @Test
    void keepsTheFullSlideWhenTheOtherAxisExitsBeforeTheStartingGapCloses() {
        var moving = new ColliderShape.Box(0.1, 0.25);
        var target = new ColliderShape.Box(0.2, 0.25);
        double startX = -(moving.halfWidth() + target.halfWidth());
        double travel = 0x1p-54;

        Motion motion = ColliderSlide2D.moveAndSlide(moving, startX, 0.25, travel, 1,
                List.of(new Obstacle(7, target, 0, 0)));

        assertEquals(startX + travel, motion.x());
        assertEquals(travel, motion.appliedX());
        assertEquals(1.25, motion.y());
        assertEquals(Status.RESOLVED, motion.status());
        assertTrue(motion.touches().isEmpty());
    }

    @Test
    void recordsTheLaterContactAfterClosingTheStartingGap() {
        var moving = new ColliderShape.Box(0.1, 0.25);
        var target = new ColliderShape.Box(0.2, 0.25);
        double startX = -(moving.halfWidth() + target.halfWidth());

        Motion motion = ColliderSlide2D.moveAndSlide(moving, startX, -0.75, 0x1p-54, 1,
                List.of(new Obstacle(7, target, 0, 0)));

        assertEquals(Status.RESOLVED, motion.status());
        assertEquals(List.of(new Touch(7, -1, 0)), motion.touches());
    }

    @Test
    void earlierImpactTakesPrecedenceOverALowerObstacleId() {
        var wall = new ColliderShape.Box(0.25, 10);
        Obstacle firstInTime = new Obstacle(37, wall, 2.5, 0);
        Obstacle firstById = new Obstacle(3, wall, 4.5, 0);

        Motion motion = ColliderSlide2D.moveAndSlide(BOX, 0, 0, 5, 1, List.of(firstInTime, firstById));

        assertMotion(motion, 1.75, 1, 1.75, 1, Status.RESOLVED);
        assertEquals(List.of(new Touch(37, -1, 0)), motion.touches());
    }

    @Test
    void perpendicularWallsStopBothAxesAndTieOrderIsStable() {
        Obstacle right = new Obstacle(41, new ColliderShape.Box(0.5, 10), 2.5, 0);
        Obstacle top = new Obstacle(3, new ColliderShape.Box(10, 0.5), 0, 2.5);

        Motion motion = ColliderSlide2D.moveAndSlide(BOX, 0, 0, 3, 3, List.of(right, top));

        assertMotion(motion, 1.5, 1.5, 1.5, 1.5, Status.RESOLVED);
        assertEquals(List.of(new Touch(3, 0, -1), new Touch(41, -1, 0)), motion.touches());
        assertEquals(motion, ColliderSlide2D.moveAndSlide(BOX, 0, 0, 3, 3, List.of(top, right)));
    }

    @Test
    void successiveContactsAndFreeMotionReturnIndependentSnapshots() {
        Obstacle right = new Obstacle(41, new ColliderShape.Box(0.5, 10), 2.5, 0);
        Obstacle top = new Obstacle(3, new ColliderShape.Box(10, 0.5), 0, 3.5);
        List<Obstacle> obstacles = List.of(top, right);

        Motion contacted = ColliderSlide2D.moveAndSlide(BOX, 0, 0, 4, 4, obstacles);
        Motion free = ColliderSlide2D.moveAndSlide(BOX, 0, 0, -1, -1, obstacles);

        assertMotion(contacted, 1.5, 2.5, 1.5, 2.5, Status.RESOLVED);
        assertMotion(free, -1, -1, -1, -1, Status.RESOLVED);
        assertEquals(List.of(new Touch(41, -1, 0), new Touch(3, 0, -1)), contacted.touches());
        assertTrue(free.touches().isEmpty());
        assertThrows(UnsupportedOperationException.class, contacted.touches()::clear);
        assertThrows(UnsupportedOperationException.class, () -> free.touches().add(new Touch(1, 1, 0)));
    }

    @Test
    void singleBoxCornerCanSlideAlongTheAlternateAxis() {
        Obstacle corner = new Obstacle(1, BOX, 2.5, 2.5);

        Motion motion = ColliderSlide2D.moveAndSlide(BOX, 0, 0.75, 4, 2, List.of(corner));

        assertMotion(motion, 4, 1.5, 4, 0.75, Status.RESOLVED);
        assertEquals(List.of(new Touch(1, -1, 0)), motion.touches());
    }

    @Test
    void strictStartingPenetrationHoldsAndTouchOnlyBlocksInwardMovement() {
        Obstacle circle = new Obstacle(2, CIRCLE, 0, 0);
        List<Obstacle> obstacles = List.of(circle);

        Motion initial = ColliderSlide2D.moveAndSlide(CIRCLE, -0.75, 0, -3, 0, obstacles);
        assertMotion(initial, -0.75, 0, 0, 0, Status.INITIAL_OVERLAP);
        assertEquals(List.of(new Touch(2, -1, 0)), initial.touches());

        Motion tangent = ColliderSlide2D.moveAndSlide(CIRCLE, -1, 0, 0, 1, obstacles);
        assertMotion(tangent, -1, 1, 0, 1, Status.RESOLVED);
        assertTrue(tangent.touches().isEmpty());

        Motion away = ColliderSlide2D.moveAndSlide(CIRCLE, -1, 0, -1, 0, obstacles);
        assertMotion(away, -2, 0, -1, 0, Status.RESOLVED);
        assertTrue(away.touches().isEmpty());

        Motion inward = ColliderSlide2D.moveAndSlide(CIRCLE, -1, 0, 1, 0, obstacles);
        assertMotion(inward, -1, 0, 0, 0, Status.RESOLVED);
        assertEquals(List.of(new Touch(2, -1, 0)), inward.touches());
    }

    @Test
    void appliesTheWholeCircleSlideWhenTheActualStepEndIsSeparated() {
        var moving = new ColliderShape.Circle(0.1);
        var target = new ColliderShape.Circle(0.2);
        Motion motion = ColliderSlide2D.moveAndSlide(moving, -1, 0, 0.7, 0,
                List.of(new Obstacle(8, target, 0, 0)));

        assertEquals(-1 + 0.7, motion.x());
        assertEquals(0.7, motion.appliedX());
        assertEquals(Status.RESOLVED, motion.status());
        assertTrue(motion.touches().isEmpty());
    }

    @Test
    void reportsTheNearTangentialCircleContactAndSlidesClear() {
        var moving = new ColliderShape.Circle(0.1);
        var target = new ColliderShape.Circle(0.4);
        Motion motion = ColliderSlide2D.moveAndSlide(moving, -1, 0.5, 2, 0,
                List.of(new Obstacle(7, target, 0, 0)));

        assertEquals(Status.RESOLVED, motion.status());
        assertEquals(1, motion.x(), EPSILON);
        assertTrue(motion.y() > 0.5);
        assertEquals(1, motion.touches().size());
        assertEquals(7, motion.touches().get(0).obstacleId());
        assertTrue(motion.touches().get(0).normalX() < 0);
        assertTrue(motion.touches().get(0).normalY() > 0);
        assertNull(CollisionGeometry.between(moving, motion.x(), motion.y(), target, 0, 0));
    }

    @Test
    void recordsTheObliqueCircleContactWhenTheRadiusSumRoundsToTangency() {
        var moving = new ColliderShape.Circle(0.1);
        var target = new ColliderShape.Circle(0.4);
        Motion motion = ColliderSlide2D.moveAndSlide(moving, -1, -0.5, 3, 4,
                List.of(new Obstacle(8, target, 0, 0)));

        assertEquals(Status.RESOLVED, motion.status());
        assertEquals(1, motion.touches().size());
        Touch contact = motion.touches().get(0);
        assertEquals(8, contact.obstacleId());
        assertEquals(-0.8, contact.normalX(), 1e-7);
        assertEquals(0.6, contact.normalY(), 1e-7);
        assertNull(CollisionGeometry.between(moving, motion.x(), motion.y(), target, 0, 0));
    }

    @Test
    void curvedProjectionSearchesASecondObstacleOutsideTheOriginalSweep() {
        Obstacle curve = new Obstacle(9, CIRCLE, 2, -0.6);
        Obstacle ceiling = new Obstacle(2, new ColliderShape.Box(2, 0.1), 2, 1.5);

        Motion motion = ColliderSlide2D.moveAndSlide(CIRCLE, 0, 0, 4, 0, List.of(ceiling, curve));

        assertMotion(motion, 2.208, 0.9, 2.208, 0.9, Status.RESOLVED);
        assertEquals(List.of(9L, 2L), motion.touches().stream().map(Touch::obstacleId).toList());
        assertEquals(-0.8, motion.touches().get(0).normalX(), EPSILON);
        assertEquals(0.6, motion.touches().get(0).normalY(), EPSILON);
        assertEquals(new Touch(2, 0, -1), motion.touches().get(1));
    }

    @Test
    void reportsAContactAtTheTerminalPosition() {
        Obstacle target = new Obstacle(5, BOX, 2, 0);

        Motion motion = ColliderSlide2D.moveAndSlide(BOX, 0, 0, 1, 0, List.of(target));

        assertMotion(motion, 1, 0, 1, 0, Status.RESOLVED);
        assertEquals(List.of(new Touch(5, -1, 0)), motion.touches());
    }

    @Test
    void keepsTheFullDisplacementWhenAReportedEndpointWasStillSeparated() {
        var moving = new ColliderShape.Box(0.1, 0.25);
        var target = new ColliderShape.Box(0.2, 0.25);
        List<Obstacle> obstacles = List.of(new Obstacle(1, target, 0, 0));

        Motion motion = ColliderSlide2D.moveAndSlide(moving, -1, 0, 0.7, 0, obstacles);

        assertEquals(-1 + 0.7, motion.x());
        assertEquals(0.7, motion.appliedX());
        assertEquals(Status.RESOLVED, motion.status());
        assertTrue(motion.touches().isEmpty());
    }

    @Test
    void reportsATerminalContactAfterRecoveringTheRoundedEntryTime() {
        var box = new ColliderShape.Box(0.25, 0.25);
        double targetX = -0x1p-54;
        double travel = Math.nextDown(0.5);
        List<Obstacle> obstacles = List.of(new Obstacle(1, box, targetX, 0));

        Motion motion = ColliderSlide2D.moveAndSlide(box, -1, 0, travel, 0, obstacles);

        assertEquals(Status.RESOLVED, motion.status());
        assertEquals(List.of(new Touch(1, -1, 0)), motion.touches());
        assertTrue(motion.x() >= Math.nextDown(Math.nextDown(-0.5)));
        assertTrue(motion.x() < -0.5);
        assertNull(CollisionGeometry.between(box, motion.x(), motion.y(), box, targetX, 0));
    }

    @Test
    void roundedImpactCannotPassToTheFarSideOfATinyObstacle() {
        var small = new ColliderShape.Box(0.125, 0.125);
        Obstacle target = new Obstacle(4, small, -0.5, 0);
        double start = -0x1p60;

        Motion motion = ColliderSlide2D.moveAndSlide(small, start, 0, 0x1p61, 0, List.of(target));

        assertTrue(motion.x() > start);
        assertTrue(motion.x() <= -0.75);
        assertEquals(motion.x() - start, motion.appliedX());
        assertEquals(Status.RESOLVED, motion.status());
        assertEquals(List.of(new Touch(4, -1, 0)), motion.touches());
    }

    @Test
    void shortImpactStepRetreatsEnoughToSlidePastRoundedContact() {
        var moving = new ColliderShape.Box(1.034218473381504, 0.8888178958281441);
        var blocker = new ColliderShape.Box(0.2731555391347754, 0.7219304849423859);
        Obstacle target = new Obstacle(7, blocker, 0.48734693768383686, 1.6624326870358885);
        double dx = 11.33485422083713;
        double dy = 1.7443756580428307;
        double contactY = target.y() - moving.halfHeight() - blocker.halfHeight();

        Motion motion = ColliderSlide2D.moveAndSlide(moving, 0, 0, dx, dy, List.of(target));

        assertMotion(motion, dx, contactY, dx, contactY, Status.RESOLVED);
        assertEquals(List.of(new Touch(7, 0, -1)), motion.touches());
    }

    @Test
    void usesTheRoundedFreeEndpointAndRejectsAnUnrepresentableEndpoint() {
        var obstacle = new Obstacle(7, BOX, 0, 0);
        double startX = 0x1p53;
        Motion rounded = ColliderSlide2D.moveAndSlide(BOX, startX, -0.0, 0.5, -0.0, List.of(obstacle));
        assertEquals(new Motion(startX, -0.0, 0, 0, Status.RESOLVED, List.of()), rounded);

        var failure = assertThrows(ArithmeticException.class,
                () -> ColliderSlide2D.moveAndSlide(BOX, Double.MAX_VALUE, 0, Double.MAX_VALUE, 0, List.of()));
        assertEquals("Motion endpoint exceeds the available numeric range", failure.getMessage());
    }

    @Test
    void retreatsWhenTheRoundedAppliedDisplacementWouldOverflow() {
        // The full endpoint is finite, but subtracting the start rounds the applied move to infinity.
        double startX = -0x1.8p971;
        Motion motion = ColliderSlide2D.moveAndSlide(BOX, startX, 0, Double.MAX_VALUE, 0, List.of());

        assertEquals(new Motion(0x1.ffffffffffffcp1023, 0, 0x1.ffffffffffffep1023, 0,
                Status.ITERATION_LIMIT, List.of()), motion);
    }

    @Test
    void rejectsDuplicateObstacleIdsAndMakesTouchesImmutable() {
        Obstacle target = new Obstacle(4, BOX, 2, 0);
        assertThrows(IllegalArgumentException.class,
                () -> ColliderSlide2D.moveAndSlide(BOX, 0, 0, 4, 0,
                        List.of(target, new Obstacle(4, BOX, 4, 0))));

        Motion motion = ColliderSlide2D.moveAndSlide(BOX, 0, 0, 2, 0, List.of(target));
        assertThrows(UnsupportedOperationException.class, () -> motion.touches().clear());
    }

    private static void assertMotion(Motion motion, double x, double y, double dx, double dy, Status status) {
        assertEquals(x, motion.x(), EPSILON);
        assertEquals(y, motion.y(), EPSILON);
        assertEquals(dx, motion.appliedX(), EPSILON);
        assertEquals(dy, motion.appliedY(), EPSILON);
        assertEquals(status, motion.status());
    }
}
