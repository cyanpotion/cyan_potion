package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColliderCast2DTest {
    private static final double EPSILON = 1e-10;
    private static final ColliderShape.Box UNIT_BOX = new ColliderShape.Box(0.5, 0.5);
    private static final ColliderShape.Box LARGE_BOX = new ColliderShape.Box(5, 5);
    private static final ColliderShape.Circle CIRCLE = new ColliderShape.Circle(1);

    @Test
    void boxCastUsesRelativeDisplacementAndIgnoresEqualCoMotion() {
        var hit = ColliderCast2D.cast(UNIT_BOX, -4, 0, 6, 0, UNIT_BOX, 1, 0, -2, 0).orElseThrow();

        assertHit(hit, 0.5, -1, 0, false);
        assertFalse(ColliderCast2D.cast(UNIT_BOX, -4, 0, 6, 0, UNIT_BOX, 1, 0, 6, 0).isPresent());
    }

    @Test
    void boxCastChoosesXForSimultaneousEntryAndRejectsPureGrazing() {
        var corner = ColliderCast2D.cast(UNIT_BOX, -3, -3, 4, 4, UNIT_BOX, 0, 0, 0, 0).orElseThrow();

        assertHit(corner, 0.5, -1, 0, false);
        assertFalse(ColliderCast2D.cast(UNIT_BOX, -2, 0, 2, 2, UNIT_BOX, 0, 0, 0, 0).isPresent());
        assertFalse(ColliderCast2D.cast(UNIT_BOX, -2, 1, 4, 0, UNIT_BOX, 0, 0, 0, 0).isPresent());
    }

    @Test
    void boxCastUsesUnroundedExtentAtAParallelSlabBoundary() {
        var moving = new ColliderShape.Box(0.25, 0.1);
        var target = new ColliderShape.Box(0.25, 0.4);
        // Both binary inputs round upward and their exact sum exceeds 0.5.
        BigDecimal height = new BigDecimal(moving.halfHeight()).add(new BigDecimal(target.halfHeight()));
        assertTrue(height.compareTo(new BigDecimal(0.5)) > 0);

        var hit = ColliderCast2D.cast(moving, -2, 0.5, 4, 0, target, 0, 0, 0, 0).orElseThrow();
        assertHit(hit, 0.375, -1, 0, false);
    }

    @Test
    void boxCastUsesUnroundedCentersWithParallelCoMotion() {
        var box = new ColliderShape.Box(0.25, 0.25);
        double offset = 0x1p-55;
        // The three separations all round to 0.5, but only the first is strictly inside.
        var hit = ColliderCast2D.cast(box, -0.5, 2, 0.125, -3, box, -offset, 0, 0.125, 1).orElseThrow();
        assertHit(hit, 0.375, 0, 1, false);
        assertTrue(ColliderCast2D.cast(box, -0.5, 2, 0.125, -3, box, 0, 0, 0.125, 1).isEmpty());
        assertTrue(ColliderCast2D.cast(box, -0.5, 2, 0.125, -3, box, offset, 0, 0.125, 1).isEmpty());
    }

    @Test
    void boxCastRejectsACornerGrazeHiddenByTheRoundedExtent() {
        var moving = new ColliderShape.Box(0.25, 0.1);
        var target = new ColliderShape.Box(0.25, 0.2);
        BigDecimal yAtEntry = new BigDecimal(0.2).add(new BigDecimal(0.2).multiply(new BigDecimal(0.5)));
        BigDecimal extent = new BigDecimal(moving.halfHeight()).add(new BigDecimal(target.halfHeight()));
        assertEquals(0, yAtEntry.compareTo(extent));

        assertTrue(ColliderCast2D.cast(moving, -1, 0.2, 1, 0.2,
                target, 0, 0, 0, 0).isEmpty());
        assertTrue(ColliderCast2D.cast(moving, -1, 0.2, 0.625, 0.1,
                target, 0, 0, 0.125, 0).isEmpty());
    }

    @Test
    void boxCastKeepsACornerOverlapHiddenByTheRoundedCenters() {
        var box = new ColliderShape.Box(0.25, 0.25);
        double targetY = 0x1p-56;
        BigDecimal yAtEntry = new BigDecimal(0.5).subtract(new BigDecimal(targetY));
        assertTrue(yAtEntry.compareTo(new BigDecimal(0.5)) < 0);

        var duringStep = ColliderCast2D.cast(box, -1, 0.25, 1, 0.5,
                box, 0, targetY, 0, 0).orElseThrow();
        assertHit(duringStep, 0.5, -1, 0, false);

        var terminal = ColliderCast2D.cast(box, -1, 0.25, 0.625, 0.25,
                box, 0, targetY, 0.125, 0).orElseThrow();
        assertHit(terminal, 1, -1, 0, false);
    }

    @Test
    void boxCastUsesTheLaterAxisWhenTheRoundedExtentsTie() {
        var moving = new ColliderShape.Box(0.1, 0.25);
        var target = new ColliderShape.Box(0.4, 0.25);
        BigDecimal xEntry = BigDecimal.ONE.subtract(new BigDecimal(moving.halfWidth()))
                .subtract(new BigDecimal(target.halfWidth()));
        assertTrue(xEntry.compareTo(new BigDecimal(0.5)) < 0);
        assertEquals(0.5, xEntry.doubleValue());

        var hit = ColliderCast2D.cast(moving, -1, -1, 1, 1,
                target, 0, 0, 0, 0).orElseThrow();
        assertHit(hit, 0.5, 0, -1, false);

        var near = new ColliderShape.Box(0.1, 0.1);
        var far = new ColliderShape.Box(0.4, 0.4);
        var tied = ColliderCast2D.cast(near, -1, -1, 1, 1, far, 0, 0, 0, 0).orElseThrow();
        assertHit(tied, 0.5, -1, 0, false);
    }

    @Test
    void boxCastUsesTheLaterAxisWhenRelativeCentersRoundToATie() {
        var box = new ColliderShape.Box(0.25, 0.25);
        double targetY = 0x1p-55;
        BigDecimal yEntry = new BigDecimal(0.5).add(new BigDecimal(targetY));
        assertTrue(yEntry.compareTo(new BigDecimal(0.5)) > 0);
        assertEquals(0.5, yEntry.doubleValue());

        var hit = ColliderCast2D.cast(box, -1, -1, 1.125, 1.125,
                box, 0, targetY, 0.125, 0.125).orElseThrow();
        assertHit(hit, 0.5, 0, -1, false);
    }

    @Test
    void boxCastUsesExactEntryOrderForVerySmallDisplacements() {
        double scale = 0x1p-1000;
        var moving = new ColliderShape.Box(0.1 * scale, 0.25 * scale);
        var target = new ColliderShape.Box(0.4 * scale, 0.25 * scale);

        var hit = ColliderCast2D.cast(moving, -scale, -scale, scale, scale,
                target, 0, 0, 0, 0).orElseThrow();

        assertHit(hit, 0.5, 0, -1, false);
    }

    @Test
    void boxCastRetainsPositiveOverlapWhenEntryAndExitRoundToTheSameFraction() {
        var hit = ColliderCast2D.cast(UNIT_BOX, -0x1p60, 0, 0x1p61, 0, UNIT_BOX, 0, 0, 0, 0).orElseThrow();

        assertHit(hit, 0.5, -1, 0, false);
    }

    @Test
    void boxCastRejectsAnExactCornerGrazeWhenRoundedSlabTimesAppearDistinct() {
        double ulp = 0x1p-52;
        ColliderShape.Box box = new ColliderShape.Box(0x1p-54, 0x1p-54);

        assertFalse(ColliderCast2D.cast(box, -(1.3125 + 11 * ulp), -(1.3125 + 3 * ulp),
                1.5 + 12 * ulp, 1.5 + 4 * ulp, box, 0, 0, 0, 0).isPresent());
    }

    @Test
    void boxCastKeepsNarrowOverlapAndTheExactEntryAxis() {
        double ulp = 0x1p-52;
        ColliderShape.Box box = new ColliderShape.Box(3 * ulp / 16, 7 * ulp / 32);

        var hit = ColliderCast2D.cast(box, -(1.09375 + 3 * ulp), -(1.09375 + 4 * ulp),
                1.25 + 3 * ulp, 1.25 + 5 * ulp, box, 0, 0, 0, 0).orElseThrow();

        assertEquals(0.875, hit.fraction(), 1e-15);
        assertEquals(-1, hit.normalX(), EPSILON);
        assertEquals(0, hit.normalY(), EPSILON);
        assertFalse(hit.initialOverlap());
    }

    @Test
    void boxCastRejectsRoundedEndpointForStationaryAndMovingTargets() {
        ColliderShape.Box moving = new ColliderShape.Box(0.625, 0.625);
        double travel = Math.nextDown(1e16);
        // The relative endpoints stop at -2 and 2 while the entry planes are at +/-1.125.
        assertFalse(ColliderCast2D.cast(moving, -1e16, 0, travel, 0,
                UNIT_BOX, 0, 0, 0, 0).isPresent());
        assertFalse(ColliderCast2D.cast(moving, 0, 1e16, 0, -travel * 0.5,
                UNIT_BOX, 0, 0, 0, travel * 0.5).isPresent());
    }

    @Test
    void boxCastRejectsATerminalContactOnTheRoundedExtentOnly() {
        var moving = new ColliderShape.Box(0.1, 0.25);
        var target = new ColliderShape.Box(0.2, 0.25);
        BigDecimal end = new BigDecimal(-1.0).add(new BigDecimal(0.7));
        BigDecimal extent = new BigDecimal(moving.halfWidth()).add(new BigDecimal(target.halfWidth()));
        assertTrue(end.negate().compareTo(extent) > 0);

        assertTrue(ColliderCast2D.cast(moving, -1, 0, 0.7, 0, target, 0, 0, 0, 0).isEmpty());
    }

    @Test
    void boxCastChecksBothBodiesAtATerminalContact() {
        var moving = new ColliderShape.Box(0.25, 0.1);
        var target = new ColliderShape.Box(0.25, 0.2);
        BigDecimal extent = new BigDecimal(moving.halfHeight()).add(new BigDecimal(target.halfHeight()));
        BigDecimal movingEnd = BigDecimal.ONE.add(new BigDecimal(-0.5));

        double separatedStart = -0x1p-54;
        BigDecimal separatedEnd = new BigDecimal(separatedStart).add(new BigDecimal(0.4));
        // Forming the relative center and displacement loses precision.
        BigDecimal unroundedMovingEnd = BigDecimal.ONE.add(new BigDecimal(-0.3));
        assertTrue(unroundedMovingEnd.subtract(separatedEnd).compareTo(extent) > 0);
        assertTrue(ColliderCast2D.cast(moving, 0, 1, 0, -0.3,
                target, 0, separatedStart, 0, 0.4).isEmpty());

        double fartherStart = -0x1p-53;
        double slightlyGreaterTravel = Math.nextUp(0.2);
        BigDecimal fartherEnd = new BigDecimal(fartherStart).add(new BigDecimal(slightlyGreaterTravel));
        assertTrue(movingEnd.subtract(fartherEnd).compareTo(extent) > 0);
        assertTrue(ColliderCast2D.cast(moving, 0, 1, 0, -0.5,
                target, 0, fartherStart, 0, slightlyGreaterTravel).isEmpty());

        double touchingStart = -0x1p-55;
        BigDecimal touchingEnd = new BigDecimal(touchingStart).add(new BigDecimal(0.2));
        assertEquals(0, movingEnd.subtract(touchingEnd).compareTo(extent));
        var touch = ColliderCast2D.cast(moving, 0, 1, 0, -0.5,
                target, 0, touchingStart, 0, 0.2).orElseThrow();
        assertHit(touch, 1, 0, 1, false);
    }

    @Test
    void boxCastRetainsExactEndTouchWhenTheResidualsRoundAgain() {
        double smallOffset = 0x1p-120;
        var moving = new ColliderShape.Box(0.25, 0.3);
        var target = new ColliderShape.Box(0.25, smallOffset);
        BigDecimal extent = new BigDecimal(moving.halfHeight()).add(new BigDecimal(target.halfHeight()));
        BigDecimal movingEnd = BigDecimal.ONE.subtract(new BigDecimal(0.3));
        BigDecimal targetEnd = new BigDecimal(-smallOffset).add(new BigDecimal(0.4));
        assertEquals(0, movingEnd.subtract(targetEnd).compareTo(extent));

        var touch = ColliderCast2D.cast(moving, 0, 1, 0, -0.3,
                target, 0, -smallOffset, 0, 0.4).orElseThrow();
        assertHit(touch, 1, 0, 1, false);
    }

    @Test
    void boxCastChecksEveryMovingAxisForACornerAtTheEndpoint() {
        var moving = new ColliderShape.Box(0.25, 0.1);
        var target = new ColliderShape.Box(0.25, 0.2);

        assertTrue(ColliderCast2D.cast(moving, -1, -1, 0.5, 0.7,
                target, 0, 0, 0, 0).isEmpty());
        var touch = ColliderCast2D.cast(moving, -1, -1, 0.5, Math.nextUp(0.7),
                target, 0, 0, 0, 0).orElseThrow();
        assertHit(touch, 1, -1, 0, false);
    }

    @Test
    void boxCastRecoversAnEntryThatRoundedPastTheStep() {
        var box = new ColliderShape.Box(0.25, 0.25);
        double targetX = -0x1p-54;
        double travel = Math.nextDown(0.5);
        BigDecimal exactOffset = BigDecimal.ONE.add(new BigDecimal(targetX));
        assertEquals(0, exactOffset.subtract(new BigDecimal(0.5)).compareTo(new BigDecimal(travel)));
        assertTrue(0.5 / travel > 1);

        var touch = ColliderCast2D.cast(box, -1, 0, travel, 0, box, targetX, 0, 0, 0).orElseThrow();
        assertHit(touch, 1, -1, 0, false);
        assertTrue(ColliderCast2D.cast(box, -1, 0, travel, 0, box, 0, 0, 0, 0).isEmpty());

        var narrower = new ColliderShape.Box(0.1, 0.25);
        var wider = new ColliderShape.Box(0.4, 0.25);
        BigDecimal extent = new BigDecimal(narrower.halfWidth()).add(new BigDecimal(wider.halfWidth()));
        double expected = exactOffset.subtract(extent).divide(new BigDecimal(travel), MathContext.DECIMAL128)
                .doubleValue();
        assertEquals(Math.nextDown(1.0), expected);
        var entry = ColliderCast2D.cast(narrower, -1, 0, travel, 0, wider, targetX, 0, 0, 0).orElseThrow();
        assertEquals(expected, entry.fraction());
        assertHit(entry, expected, -1, 0, false);
    }

    @Test
    void boxCastRecoversAnEntryPastRoundedStepForAMovingTarget() {
        var box = new ColliderShape.Box(0.25, 0.25);
        double targetStart = 0x1p-54;
        double travel = Math.nextDown(Math.nextDown(0.25));
        BigDecimal targetEnd = new BigDecimal(targetStart).add(new BigDecimal(travel));
        assertEquals(0, new BigDecimal(0.75).subtract(targetEnd).compareTo(new BigDecimal(0.5)));

        var touch = ColliderCast2D.cast(box, 0, 1, 0.125, -0.25,
                box, 0, targetStart, 0.125, travel).orElseThrow();
        assertHit(touch, 1, 0, 1, false);
    }

    @Test
    void recoveredTerminalEntryRequiresTheOtherAxisToRemainInsideItsSlab() {
        var box = new ColliderShape.Box(0.25, 0.25);
        double targetX = -0x1p-54;
        double travel = Math.nextDown(0.5);

        var touch = ColliderCast2D.cast(box, -1, 0, travel, Math.nextDown(0.5),
                box, targetX, 0, 0, 0).orElseThrow();
        assertHit(touch, 1, -1, 0, false);
        assertTrue(ColliderCast2D.cast(box, -1, 0, travel, 0.5, box, targetX, 0, 0, 0).isEmpty());
        assertTrue(ColliderCast2D.cast(box, -1, 0, travel, Math.nextUp(0.5),
                box, targetX, 0, 0, 0).isEmpty());

        var rotated = ColliderCast2D.cast(box, 0, -1, travel, travel,
                box, 0, targetX, 0, 0).orElseThrow();
        assertHit(rotated, 1, 0, -1, false);

        var narrower = new ColliderShape.Box(0.1, 0.25);
        var wider = new ColliderShape.Box(0.4, 0.25);
        var beforeExit = ColliderCast2D.cast(narrower, -1, 0, travel, 0.5,
                wider, targetX, 0, 0, 0).orElseThrow();
        assertEquals(Math.nextDown(1.0), beforeExit.fraction());
        assertHit(beforeExit, Math.nextDown(1.0), -1, 0, false);

        var corner = ColliderCast2D.cast(box, -1, -1, travel, travel,
                box, targetX, targetX, 0, 0).orElseThrow();
        assertHit(corner, 1, -1, 0, false);
    }

    @Test
    void boxCastKeepsTheGapWhenTheStartRoundsToTheIncomingFace() {
        var moving = new ColliderShape.Box(0.1, 0.25);
        var target = new ColliderShape.Box(0.2, 0.25);
        double startX = -(moving.halfWidth() + target.halfWidth());
        BigDecimal gap = new BigDecimal(-startX).subtract(new BigDecimal(moving.halfWidth()))
                .subtract(new BigDecimal(target.halfWidth()));
        assertEquals(0, gap.compareTo(new BigDecimal(0x1p-55)));

        assertTrue(ColliderCast2D.cast(moving, startX, 0, 0x1p-56, 0,
                target, 0, 0, 0, 0).isEmpty());
        var hit = ColliderCast2D.cast(moving, startX, 0, 0x1p-54, 0,
                target, 0, 0, 0, 0).orElseThrow();
        assertHit(hit, 0.5, -1, 0, false);

        var endpoint = ColliderCast2D.cast(moving, startX, 0, 0x1p-55, 0,
                target, 0, 0, 0, 0).orElseThrow();
        assertHit(endpoint, 1, -1, 0, false);

        var box = new ColliderShape.Box(0.25, 0.25);
        var roundedCenter = ColliderCast2D.cast(box, -0.5, 0, 0x1p-55, 0,
                box, 0x1p-56, 0, 0, 0).orElseThrow();
        assertHit(roundedCenter, 0.5, -1, 0, false);
    }

    @Test
    void boxCastUsesTheTrueSlabTimesWhenAStartingGapRoundsToZero() {
        var moving = new ColliderShape.Box(0.1, 0.25);
        var target = new ColliderShape.Box(0.2, 0.25);
        double startX = -(moving.halfWidth() + target.halfWidth());

        assertTrue(ColliderCast2D.cast(moving, startX, 0.25, 0x1p-54, 1,
                target, 0, 0, 0, 0).isEmpty());
        assertTrue(ColliderCast2D.cast(moving, startX, 0, 0x1p-54, 1,
                target, 0, 0, 0, 0).isEmpty());
        var hit = ColliderCast2D.cast(moving, startX, -0.75, 0x1p-54, 1,
                target, 0, 0, 0, 0).orElseThrow();
        assertHit(hit, 0.5, -1, 0, false);
    }

    @Test
    void boxCastKeepsTheStartingGapForAMovingTargetOnTheVerticalAxis() {
        var moving = new ColliderShape.Box(0.25, 0.1);
        var target = new ColliderShape.Box(0.25, 0.2);
        double startY = moving.halfHeight() + target.halfHeight();

        var hit = ColliderCast2D.cast(moving, 0.75, startY, -0.875, -0x1p-55,
                target, 0, 0, 0.125, 0x1p-55).orElseThrow();

        assertHit(hit, 0.5, 0, 1, false);
    }

    @Test
    void boxCastAtInitialTouchOnlyHitsWhenEntering() {
        var box = new ColliderShape.Box(0.25, 0.25);

        var touch = ColliderCast2D.cast(box, -0.5, 0, 0.125, 0, box, 0, 0, 0, 0).orElseThrow();
        assertHit(touch, 0, -1, 0, false);
        assertTrue(ColliderCast2D.cast(box, -0.5, 0, -0.125, 0, box, 0, 0, 0, 0).isEmpty());
        assertTrue(ColliderCast2D.cast(box, -0.5, 0, 0, 0.125, box, 0, 0, 0, 0).isEmpty());
    }

    @Test
    void circleCastRejectsRoundedFlatFaceEndpointButKeepsExactTouch() {
        ColliderShape.Box face = new ColliderShape.Box(0.5, 4);
        double travel = Math.nextDown(1e16);
        assertFalse(ColliderCast2D.cast(new ColliderShape.Circle(0.625), -1e16, 0, travel, 0,
                face, 0, 0, 0, 0).isPresent());

        var exact = ColliderCast2D.cast(new ColliderShape.Circle(1.5), -1e16, 0, travel, 0,
                face, 0, 0, 0, 0).orElseThrow();
        assertHit(exact, 1, -1, 0, false);
    }

    @Test
    void boxCastKeepsAnExactEndpointAgainstAMovingTarget() {
        ColliderShape.Box box = new ColliderShape.Box(1, 1);
        double halfTravel = Math.nextDown(1e16) * 0.5;
        var exact = ColliderCast2D.cast(box, 0, 1e16, 0, -halfTravel,
                box, 0, 0, 0, halfTravel).orElseThrow();

        assertHit(exact, 1, 0, 1, false);
    }

    @Test
    void circleCastFindsImpactAndRejectsTangentPath() {
        var impact = ColliderCast2D.cast(CIRCLE, -4, 0, 5, 0, CIRCLE, 0, 0, 0, 0).orElseThrow();

        assertHit(impact, 0.4, -1, 0, false);
        assertFalse(ColliderCast2D.cast(CIRCLE, -4, 2, 5, 0, CIRCLE, 0, 0, 0, 0).isPresent());
    }

    @Test
    void obliqueCircleCastKeepsTheChordWhenTheRadiusSumRoundsToTangency() {
        for (double scale : new double[] {0x1p-800, 1, 0x1p800}) {
            var moving = new ColliderShape.Circle(0.1 * scale);
            var target = new ColliderShape.Circle(0.4 * scale);
            BigDecimal radius = new BigDecimal(moving.radius()).add(new BigDecimal(target.radius()));
            BigDecimal across = new BigDecimal(0.5 * scale);
            BigDecimal chord = radius.multiply(radius).subtract(across.multiply(across))
                    .sqrt(MathContext.DECIMAL128);
            BigDecimal fiveRadii = radius.multiply(new BigDecimal(5));
            double expected = new BigDecimal(scale).subtract(chord)
                    .divide(new BigDecimal(5 * scale), MathContext.DECIMAL128).doubleValue();
            double normalX = chord.multiply(new BigDecimal(-3)).subtract(across.multiply(new BigDecimal(4)))
                    .divide(fiveRadii, MathContext.DECIMAL128).doubleValue();
            double normalY = across.multiply(new BigDecimal(3)).subtract(chord.multiply(new BigDecimal(4)))
                    .divide(fiveRadii, MathContext.DECIMAL128).doubleValue();

            var hit = ColliderCast2D.cast(moving, -scale, -0.5 * scale, 3 * scale, 4 * scale,
                    target, 0, 0, 0, 0).orElseThrow();
            assertEquals(expected, hit.fraction(), Math.ulp(expected));
            assertHit(hit, expected, normalX, normalY, false);
        }

        var moving = new ColliderShape.Circle(0.1);
        var target = new ColliderShape.Circle(0.4);
        assertTrue(ColliderCast2D.cast(moving, -1, -0.5, 3, 4,
                target, 0x1p-54, 0x1p-55, 0, 0).isEmpty());
        assertTrue(ColliderCast2D.cast(moving, -1, -0.5, 3, 4,
                target, 3 * 0x1p-55, 0x1p-55, 0, 0).isEmpty());
    }

    @Test
    void obliqueCircleCastUsesBothMovingCentersToRecoverANarrowChord() {
        var circle = new ColliderShape.Circle(0.25);
        double targetX = -0x1p-56;

        var hit = ColliderCast2D.cast(circle, -1, -0.5, 3.125, 3.75,
                circle, targetX, 0, 0.125, -0.25).orElseThrow();

        assertTrue(hit.fraction() > 0.19 && hit.fraction() < 0.2);
        assertEquals(-0.8, hit.normalX(), 1e-7);
        assertEquals(0.6, hit.normalY(), 1e-7);
        assertTrue(ColliderCast2D.cast(circle, -1, -0.5, 3.125, 3.75,
                circle, 0, 0, 0.125, -0.25).isEmpty());
    }

    @Test
    void distantObliqueCastsAccountForTheTargetsDisplacement() {
        var circle = new ColliderShape.Circle(0.25);
        for (ColliderShape target : new ColliderShape[]{circle, new ColliderShape.Box(0.25, 0.25)}) {
            var hit = ColliderCast2D.cast(circle, -256, 0, 128, 4, target, 0, 6.25, -192, -4).orElseThrow();
            assertTrue(hit.fraction() >= 0.79 && hit.fraction() < 0.8);
            assertTrue(ColliderCast2D.cast(circle, -256, 0, 128, 4,
                    target, 0, 64, -192, -4).isEmpty());
        }
    }

    @Test
    void obliqueCircleCastRechecksANominalMissWithinTheTangencyBand() {
        var circle = new ColliderShape.Circle(0.25);
        double x = Math.nextDown(-1.0);
        double y = Math.nextDown(-0.5);
        double targetX = -Math.nextDown(0x1p-53);
        double targetY = Math.nextDown(0x1p-54);
        double roundedX = x - targetX;
        double roundedY = y - targetY;
        assertTrue(Math.abs(Math.fma(3, roundedY, -4 * roundedX)) / 5 > 0.5);
        BigDecimal exactCross = new BigDecimal(y).subtract(new BigDecimal(targetY)).multiply(BigDecimal.valueOf(3))
                .subtract(new BigDecimal(x).subtract(new BigDecimal(targetX)).multiply(BigDecimal.valueOf(4)));
        assertTrue(exactCross.compareTo(new BigDecimal(2.5)) < 0);

        var hit = ColliderCast2D.cast(circle, x, y, 3, 4, circle, targetX, targetY, 0, 0).orElseThrow();

        assertTrue(hit.fraction() < 0.2);
        assertEquals(-0.8, hit.normalX(), 1e-7);
        assertEquals(0.6, hit.normalY(), 1e-7);
    }

    @Test
    void obliqueCircleCastChecksTheExactEndOfANearTangentStep() {
        var moving = new ColliderShape.Circle(0.25);
        var target = new ColliderShape.Circle(0.375);
        double startY = Math.nextUp(-0.125);
        double drift = 0x1p-56;

        assertTrue(ColliderCast2D.cast(moving, -0.875, startY, 0.375, 0.5,
                target, 0, 0, 0, 0).isEmpty());
        var touch = ColliderCast2D.cast(moving, -0.875, startY, 0.375, 0.5,
                target, 0, 0, 0, drift).orElseThrow();
        assertEquals(1, touch.fraction());
        assertHit(touch, 1, -0.8, 0.6, false);
        var earlier = ColliderCast2D.cast(moving, -0.875, startY, 0.375, 0.5,
                target, 0, 0, 0, 2 * drift).orElseThrow();
        assertTrue(earlier.fraction() < 1);
    }

    @Test
    void axialCircleCastKeepsTheChordWhenTheRadiusSumRoundsToTangency() {
        for (double scale : new double[] {0x1p-1010, 0x1p-800, 1, 0x1p800}) {
            var moving = new ColliderShape.Circle(0.1 * scale);
            var target = new ColliderShape.Circle(0.4 * scale);
            BigDecimal radius = new BigDecimal(moving.radius()).add(new BigDecimal(target.radius()));
            BigDecimal across = new BigDecimal(0.5 * scale);
            BigDecimal chord = radius.multiply(radius).subtract(across.multiply(across))
                    .sqrt(MathContext.DECIMAL128);
            double fraction = new BigDecimal(scale).subtract(chord)
                    .divide(new BigDecimal(2 * scale), MathContext.DECIMAL128).doubleValue();
            double normalX = chord.negate().divide(radius, MathContext.DECIMAL128).doubleValue();

            var hit = ColliderCast2D.cast(moving, -scale, 0.5 * scale, 2 * scale, 0,
                    target, 0, 0, 0, 0).orElseThrow();

            assertEquals(fraction, hit.fraction(), Math.ulp(fraction));
            assertEquals(normalX, hit.normalX(), Math.ulp(normalX));
            assertHit(hit, fraction, normalX, across.divide(radius, MathContext.DECIMAL128).doubleValue(), false);
        }
    }

    @Test
    void axialCircleCastKeepsTheChordWhenRelativeCentersRoundToTangency() {
        var circle = new ColliderShape.Circle(0.25);
        double targetX = 0x1p-55;
        BigDecimal radius = new BigDecimal(0.5);
        BigDecimal across = radius.subtract(new BigDecimal(targetX));
        BigDecimal chord = radius.multiply(radius).subtract(across.multiply(across))
                .sqrt(MathContext.DECIMAL128);
        double fraction = BigDecimal.ONE.subtract(chord).multiply(new BigDecimal(0.5)).doubleValue();
        double normalY = chord.negate().multiply(new BigDecimal(2)).doubleValue();

        var hit = ColliderCast2D.cast(circle, 0.5, -1, 0.125, 1.75,
                circle, targetX, 0, 0.125, -0.25).orElseThrow();

        assertEquals(fraction, hit.fraction(), Math.ulp(fraction));
        assertEquals(normalY, hit.normalY(), Math.ulp(normalY));
        assertHit(hit, fraction, across.doubleValue() * 2, normalY, false);
        assertTrue(ColliderCast2D.cast(circle, 0.5, -1, 0.125, 1.75,
                circle, 0, 0, 0.125, -0.25).isEmpty());
        assertTrue(ColliderCast2D.cast(circle, 0.5, -1, 0.125, 1.75,
                circle, -targetX, 0, 0.125, -0.25).isEmpty());
    }

    @Test
    void axialCircleCastChecksTheActualEndWhenTheChordWasRoundedAway() {
        var moving = new ColliderShape.Circle(0.1);
        var target = new ColliderShape.Circle(0.4);
        BigDecimal radius = new BigDecimal(moving.radius()).add(new BigDecimal(target.radius()));
        BigDecimal chord = radius.multiply(radius).subtract(new BigDecimal(0.25)).sqrt(MathContext.DECIMAL128);
        double travel = BigDecimal.ONE.subtract(chord).doubleValue();

        assertTrue(ColliderCast2D.cast(moving, -1, 0.5, Math.nextDown(travel), 0,
                target, 0, 0, 0, 0).isEmpty());
        var hit = ColliderCast2D.cast(moving, -1, 0.5, Math.nextUp(travel), 0,
                target, 0, 0, 0, 0).orElseThrow();
        assertHit(hit, 1, chord.negate().divide(radius, MathContext.DECIMAL128).doubleValue(), 1, false);

        var overlap = ColliderCast2D.cast(moving, 0, 0.5, 1, 0, target, 0, 0, 0, 0).orElseThrow();
        assertHit(overlap, 0, 0, 1, true);

        MathContext precision = new MathContext(80);
        BigDecimal preciseChord = radius.multiply(radius).subtract(new BigDecimal(0.25)).sqrt(precision);
        double shortTravel = preciseChord.doubleValue();
        double nearStart = Math.nextUp(shortTravel);
        double time = new BigDecimal(nearStart).subtract(preciseChord)
                .divide(new BigDecimal(shortTravel), precision).doubleValue();
        var nearEntry = ColliderCast2D.cast(moving, -nearStart, 0.5, shortTravel, 0,
                target, 0, 0, 0, 0).orElseThrow();
        assertEquals(time, nearEntry.fraction(), Math.ulp(time));
    }

    @Test
    void axialCircleCastRejectsTheEndingContactOnTheRoundedRadiusOnly() {
        var moving = new ColliderShape.Circle(0.1);
        var target = new ColliderShape.Circle(0.2);
        BigDecimal radius = new BigDecimal(moving.radius()).add(new BigDecimal(target.radius()));
        BigDecimal endGap = BigDecimal.ONE.subtract(new BigDecimal(0.7)).subtract(radius);
        assertEquals(0, endGap.compareTo(new BigDecimal(0x1p-55)));

        assertTrue(ColliderCast2D.cast(moving, -1, 0, 0.7, 0,
                target, 0, 0, 0, 0).isEmpty());
    }

    @Test
    void axialCircleCastChecksTheOriginalStepEndWithAMovingTarget() {
        var moving = new ColliderShape.Circle(0.1);
        var target = new ColliderShape.Circle(0.2);

        assertTrue(ColliderCast2D.cast(moving, 0, 1, 0.125, -0.3,
                target, 0, -0x1p-54, 0.125, 0.4).isEmpty());
        var touch = ColliderCast2D.cast(moving, 0, 1, 0.125, -0.3,
                target, 0, -0x1p-55, 0.125, 0.4).orElseThrow();
        assertEquals(1, touch.fraction());
        assertHit(touch, 1, 0, 1, false);
    }

    @Test
    void axialCircleCastRecoversATerminalTouchFromARoundedTimeOverOne() {
        var circle = new ColliderShape.Circle(0.25);
        double travel = Math.nextDown(0.5);

        var touch = ColliderCast2D.cast(circle, -1, 0, travel, 0,
                circle, -0x1p-54, 0, 0, 0).orElseThrow();
        assertEquals(1, touch.fraction());
        assertHit(touch, 1, -1, 0, false);
        assertTrue(ColliderCast2D.cast(circle, -1, 0, travel, 0,
                circle, 0, 0, 0, 0).isEmpty());
    }

    @Test
    void axialCircleCastRecoversTheOriginalOffCenterChordAtStepEnd() {
        var moving = new ColliderShape.Circle(0.1);
        var target = new ColliderShape.Circle(0.4);
        BigDecimal radius = new BigDecimal(moving.radius()).add(new BigDecimal(target.radius()));
        BigDecimal across = new BigDecimal(0.3);
        BigDecimal chordSquared = radius.multiply(radius).subtract(across.multiply(across));
        BigDecimal end = BigDecimal.ONE.subtract(new BigDecimal(0.6));
        assertTrue(end.multiply(end).compareTo(chordSquared) < 0);

        var contact = ColliderCast2D.cast(moving, -1, 0.3, 0.6, 0,
                target, 0, 0, 0, 0).orElseThrow();
        assertHit(contact, 1, -0.8, 0.6, false);
        assertTrue(ColliderCast2D.cast(moving, -1, 0.3, Math.nextDown(0.6), 0,
                target, 0, 0, 0, 0).isEmpty());
    }

    @Test
    void axialCircleCastRejectsRoundedEndAgainstStationaryTarget() {
        ColliderShape.Circle moving = new ColliderShape.Circle(0.625);
        ColliderShape.Circle target = new ColliderShape.Circle(0.5);
        double travel = Math.nextDown(1e16);

        assertFalse(ColliderCast2D.cast(moving, -1e16, 0, travel, 0,
                target, 0, 0, 0, 0).isPresent());
    }

    @Test
    void axialCircleCastChecksTheRelativeEndpointOfBothMovingBodies() {
        ColliderShape.Circle moving = new ColliderShape.Circle(0.625);
        ColliderShape.Circle target = new ColliderShape.Circle(0.5);
        double halfTravel = Math.nextDown(1e16) * 0.5;
        assertFalse(ColliderCast2D.cast(moving, 0, 1e16, 0, -halfTravel,
                target, 0, 0, 0, halfTravel).isPresent());

        var exact = ColliderCast2D.cast(CIRCLE, 0, 1e16, 0, -halfTravel,
                CIRCLE, 0, 0, 0, halfTravel).orElseThrow();
        assertHit(exact, 1, 0, 1, false);
    }

    @Test
    void axialCircleCastChecksTransverseOffsetAtEndpoint() {
        ColliderShape.Circle moving = new ColliderShape.Circle(2);
        ColliderShape.Circle target = new ColliderShape.Circle(3);
        double travel = Math.nextDown(Math.nextDown(1e16));
        assertFalse(ColliderCast2D.cast(moving, -1e16, Math.nextUp(3.0), travel, 0,
                target, 0, 0, 0, 0).isPresent());

        var exact = ColliderCast2D.cast(moving, -1e16, 3, travel, 0,
                target, 0, 0, 0, 0).orElseThrow();
        assertHit(exact, 1, -0.8, 0.6, false);
    }

    @Test
    void axialCircleCastNearTangencyDoesNotClaimContactBeforeReachingTheChord() {
        double radius = 1.125;
        double across = Math.nextDown(radius);
        double along = -1e-7;
        double travel = 7.7e-8;
        BigDecimal endpoint = new BigDecimal(along).add(new BigDecimal(travel));
        assertTrue(endpoint.multiply(endpoint).compareTo(exactHalfChordSquared(radius, across)) > 0);

        assertFalse(ColliderCast2D.cast(new ColliderShape.Circle(0.625), along, across, travel, 0,
                new ColliderShape.Circle(0.5), 0, 0, 0, 0).isPresent());
    }

    @Test
    void axialCircleCastNearTangencyMatchesTheExactChordAcrossScales() {
        for (int exponent : new int[] {-900, 0, 900}) {
            ColliderShape.Circle moving = new ColliderShape.Circle(Math.scalb(0.625, exponent));
            ColliderShape.Circle target = new ColliderShape.Circle(Math.scalb(0.5, exponent));
            double radius = moving.radius() + target.radius();
            double across = Math.nextDown(radius);
            double along = Math.scalb(-1e-7, exponent);
            double travel = Math.scalb(8e-8, exponent);
            BigDecimal halfChord = exactHalfChordSquared(radius, across).sqrt(MathContext.DECIMAL128);
            double expectedFraction = new BigDecimal(-along).subtract(halfChord)
                    .divide(new BigDecimal(travel), MathContext.DECIMAL128).doubleValue();
            double expectedAxialNormal = halfChord.divide(new BigDecimal(radius), MathContext.DECIMAL128)
                    .doubleValue();

            var hit = ColliderCast2D.cast(moving, -across, along, 0, travel, target, 0, 0, 0, 0).orElseThrow();
            assertEquals(expectedFraction, hit.fraction(), 4 * Math.ulp(expectedFraction));
            assertEquals(-expectedAxialNormal, hit.normalY(), 4 * Math.ulp(expectedAxialNormal));
            assertEquals(-across / radius, hit.normalX(), EPSILON);
            assertFalse(hit.initialOverlap());
        }
    }

    @Test
    void axialCircleCastKeepsSubnormalEndpointTouch() {
        double radius = Double.MIN_VALUE;
        ColliderShape.Circle circle = new ColliderShape.Circle(radius);

        var exact = ColliderCast2D.cast(circle, -3 * radius, 0, radius, 0,
                circle, 0, 0, 0, 0).orElseThrow();
        assertHit(exact, 1, -1, 0, false);
    }

    @Test
    void touchingCircleOnlyHitsWhenEnteringAndCanHitAtEitherEndpoint() {
        var start = ColliderCast2D.cast(CIRCLE, -2, 0, 1, 0, CIRCLE, 0, 0, 0, 0).orElseThrow();
        var end = ColliderCast2D.cast(CIRCLE, -3, 0, 1, 0, CIRCLE, 0, 0, 0, 0).orElseThrow();

        assertHit(start, 0, -1, 0, false);
        assertHit(end, 1, -1, 0, false);
        assertFalse(ColliderCast2D.cast(CIRCLE, -2, 0, -1, 0, CIRCLE, 0, 0, 0, 0).isPresent());
        assertFalse(ColliderCast2D.cast(CIRCLE, -2, 0, 0, 1, CIRCLE, 0, 0, 0, 0).isPresent());
    }

    @Test
    void boxCastRejectsUnderflowedEntryWhileMovingAwayFromTangency() {
        double halfExtent = Double.MIN_VALUE;
        double travel = Double.MAX_VALUE;
        ColliderShape.Box box = new ColliderShape.Box(halfExtent, halfExtent);

        assertFalse(ColliderCast2D.cast(box, 2 * halfExtent, 0, travel, 0,
                box, 0, 0, 0, 0).isPresent());

        var touching = ColliderCast2D.cast(box, 2 * halfExtent, 0, -travel, 0,
                box, 0, 0, 0, 0).orElseThrow();
        assertHit(touching, 0, 1, 0, false);

        var gap = ColliderCast2D.cast(box, 3 * halfExtent, 0, -travel, 0,
                box, 0, 0, 0, 0).orElseThrow();
        assertHit(gap, 0, 1, 0, false);
    }

    @Test
    void boxCastPreservesUnderflowedEntrySignForMovingTargets() {
        double halfExtent = Double.MIN_VALUE;
        double halfTravel = Double.MAX_VALUE * 0.5;
        ColliderShape.Box box = new ColliderShape.Box(halfExtent, halfExtent);

        assertFalse(ColliderCast2D.cast(box, 0, -2 * halfExtent, 0, -halfTravel,
                box, 0, 0, 0, halfTravel).isPresent());

        var approaching = ColliderCast2D.cast(box, 0, -2 * halfExtent, 0, halfTravel,
                box, 0, 0, 0, -halfTravel).orElseThrow();
        assertHit(approaching, 0, 0, -1, false);
    }

    @Test
    void axialCircleAndFlatBoxFaceRejectUnderflowedOutwardEntry() {
        double radius = Double.MIN_VALUE;
        double travel = Double.MAX_VALUE;
        ColliderShape.Circle circle = new ColliderShape.Circle(radius);
        ColliderShape.Box face = new ColliderShape.Box(radius, 4 * radius);

        assertFalse(ColliderCast2D.cast(circle, 2 * radius, 0, travel, 0,
                circle, 0, 0, 0, 0).isPresent());
        assertFalse(ColliderCast2D.cast(circle, 2 * radius, 0, travel, 0,
                face, 0, 0, 0, 0).isPresent());

        var touching = ColliderCast2D.cast(circle, 2 * radius, 0, -travel, 0,
                face, 0, 0, 0, 0).orElseThrow();
        assertHit(touching, 0, 1, 0, false);
    }

    @Test
    void positiveInitialOverlapTakesPrecedenceOverSeparatingMotion() {
        var initial = ColliderCast2D.cast(CIRCLE, -1.5, 0, -3, 0, CIRCLE, 0, 0, 0, 0).orElseThrow();

        assertHit(initial, 0, -1, 0, true);
    }

    @Test
    void circleAgainstBoxRejectsEmptySpaceInsideExpandedCornerBounds() {
        assertFalse(ColliderCast2D.cast(CIRCLE, -2, -0.99, 1.49, 0, LARGE_BOX, 5, 5, 0, 0).isPresent());
        assertFalse(ColliderCast2D.cast(CIRCLE, -2, -1, 4, 0, LARGE_BOX, 5, 5, 0, 0).isPresent());
    }

    @Test
    void roundedCornerUsesRadialNormalAndReversesItForOppositeShapeOrder() {
        var circleMoves = ColliderCast2D.cast(CIRCLE, -2, -0.6, 2, 0, LARGE_BOX, 5, 5, 0, 0).orElseThrow();
        var boxMoves = ColliderCast2D.cast(LARGE_BOX, 5, 5, -2, 0, CIRCLE, -2, -0.6, 0, 0).orElseThrow();

        assertHit(circleMoves, 0.6, -0.8, -0.6, false);
        assertHit(boxMoves, 0.6, 0.8, 0.6, false);
    }

    @Test
    void circleAndBoxReportAxisAlignedFaceImpactWithBothBodiesMoving() {
        var hit = ColliderCast2D.cast(CIRCLE, -3, 4, 5, 2, LARGE_BOX, 5, 5, 1, 2).orElseThrow();

        assertHit(hit, 0.5, -1, 0, false);
    }

    @Test
    void shortAxialCastsPreserveContactFractionsAcrossShapes() {
        double small = 0x1p-54;
        double start = Math.nextUp(0.5);
        var largeShapes = List.of(new ColliderShape.Box(0.5, 0.5), new ColliderShape.Circle(0.5));
        var smallShapes = List.of(new ColliderShape.Box(small, small), new ColliderShape.Circle(small));

        for (ColliderShape large : largeShapes) {
            for (ColliderShape tiny : smallShapes) {
                var end = ColliderCast2D.cast(large, -start, 0, small, 0, tiny, 0, 0, 0, 0)
                        .orElseThrow();
                assertHit(end, 1, -1, 0, false);
                var earlier = ColliderCast2D.cast(large, 0, start, 0, -small, tiny, 0, 0, 0, small * 0.5)
                        .orElseThrow();
                assertHit(earlier, 2.0 / 3, 0, 1, false);
                var insideStep = ColliderCast2D.cast(large, -start, 0, 4 * small, 0, tiny, 0, 0, 0, 0)
                        .orElseThrow();
                assertHit(insideStep, 0.25, -1, 0, false);
                assertTrue(ColliderCast2D.cast(large, -Math.nextUp(start), 0, small, 0,
                        tiny, 0, 0, 0, 0).isEmpty());
            }
        }
    }

    @Test
    void shortAxialCastsAtARoundedCornerRespectTheOriginalCrossAxisOffset() {
        double unit = 0x1p-56;
        var box = new ColliderShape.Box(0.5, 0.25);
        var circle = new ColliderShape.Circle(5 * unit);
        double x = -Math.nextUp(0.5);
        double y = Math.nextUp(0.25);
        // The exact cross-axis gap is 3 units, so the corner's chord extends 4 units along X.
        var hit = ColliderCast2D.cast(circle, x, y, 6 * unit, 8, box, 0, unit, 2 * unit, 8).orElseThrow();
        assertHit(hit, 1, -0.8, 0.6, false);
        var reversed = ColliderCast2D.cast(box, 0, unit, 2 * unit, 8, circle, x, y, 6 * unit, 8).orElseThrow();
        assertHit(reversed, 1, 0.8, -0.6, false);
        assertTrue(ColliderCast2D.cast(circle, x, y, Math.nextDown(4 * unit), 0,
                box, 0, unit, 0, 0).isEmpty());
        assertTrue(ColliderCast2D.cast(circle, x, y, 8 * unit, 0, box, 0, -unit, 0, 0).isEmpty());
    }

    @Test
    void shortObliqueCastsPreserveFirstContactAcrossShapes() {
        double small = 0x1p-54;
        double start = Math.nextUp(0.5);
        var largeShapes = List.of(new ColliderShape.Box(0.5, 0.5), new ColliderShape.Circle(0.5));
        var smallShapes = List.of(new ColliderShape.Box(small, small), new ColliderShape.Circle(small));
        for (ColliderShape large : largeShapes) {
            for (ColliderShape tiny : smallShapes) {
                var hit = ColliderCast2D.cast(large, -start, 0, 3 * small, 2 * small,
                        tiny, 0, 0, -small, small).orElseThrow();
                assertEquals(0.25, hit.fraction(), 2 * Math.ulp(0.25));
                assertEquals(-1, hit.normalX(), EPSILON);
                double expectedNormalY = large instanceof ColliderShape.Circle && tiny instanceof ColliderShape.Circle
                        ? small * 0.5 : 0;
                assertEquals(expectedNormalY, hit.normalY(), 2 * Math.ulp(expectedNormalY));
                assertFalse(hit.initialOverlap());
            }
        }
    }

    @Test
    void obliqueCastWithLargeLateralTravelKeepsTheSmallDistanceToTheFace() {
        double small = 0x1p-54;
        double start = -Math.nextUp(0.5);
        var moving = new ColliderShape.Circle(0.5);
        var target = new ColliderShape.Box(small, 1);
        var hit = ColliderCast2D.cast(moving, start, 0, 4 * small, 0.25,
                target, 0, 0, 0, 0).orElseThrow();
        assertHit(hit, 0.25, -1, 0, false);
    }

    @Test
    void shortObliqueCastsFindTheOuterCornerAtTheEndpointButRejectGrazing() {
        double unit = 0x1p-56;
        var box = new ColliderShape.Box(0.5, 0.25);
        var circle = new ColliderShape.Circle(5 * unit);
        double x = -Math.nextUp(0.5);
        double y = Math.nextUp(0.25);
        // Relative to the corner, (-8, 4) advances to (-4, 3) in units of 2^-56.
        var hit = ColliderCast2D.cast(circle, x, y, 6 * unit, 0, box, 0, 0, 2 * unit, unit).orElseThrow();
        assertHit(hit, 1, -0.8, 0.6, false);
        var reversed = ColliderCast2D.cast(box, 0, 0, 2 * unit, unit, circle, x, y, 6 * unit, 0).orElseThrow();
        assertHit(reversed, 1, 0.8, -0.6, false);
        assertTrue(ColliderCast2D.cast(circle, x, y, Math.nextDown(4 * unit), -unit,
                box, 0, 0, 0, 0).isEmpty());
        // The travel direction (6, 8) is tangent at (-4, 3) and never enters the expanded box.
        assertTrue(ColliderCast2D.cast(circle, x, 0.25 - 4 * unit, 6 * unit, 8 * unit,
                box, 2 * unit, unit, 0, 0).isEmpty());
        var face = ColliderCast2D.cast(circle, x, 0.25 - 4 * unit, 4 * unit, unit,
                box, 0, 0, 0, 0).orElseThrow();
        assertHit(face, 0.75, -1, 0, false);
    }

    @Test
    void boxCastOrdersEntryAndExitNearTheStartingCorner() {
        double unit = 0x1p-54;
        var moving = new ColliderShape.Box(0.5, 0.5);
        var thin = new ColliderShape.Box(unit, unit);
        // The exact gaps are one unit on each axis. X enters at 2 units of time and Y exits at 4.
        var hit = ColliderCast2D.cast(moving, -Math.nextUp(0.5), 0.5, 0.5, 0.25,
                thin, 0, 0, 0, 0).orElseThrow();
        assertEquals(2 * unit, hit.fraction());
        assertHit(hit, 2 * unit, -1, 0, false);

        var thicker = new ColliderShape.Box(3 * unit, 3 * unit);
        double x = -0.5 - 6 * unit;
        double y = Math.nextUp(0.5);
        // This time X is three units outside. It reaches the face after Y exits, or exactly as it exits.
        assertTrue(ColliderCast2D.cast(moving, x, y, 0.5, 0.25, thicker, 0, 0, 0, 0).isEmpty());
        assertTrue(ColliderCast2D.cast(moving, x, y, 0.75, 0.25, thicker, 0, 0, 0, 0).isEmpty());
    }

    @Test
    void castNearAnExpandedCornerKeepsTheOriginalDistanceFromTangency() {
        double unit = 0x1p-56;
        var box = new ColliderShape.Box(0.5, 0.25);
        var circle = new ColliderShape.Circle(4 * unit);
        double x = -Math.nextUp(0.5);
        double y = Math.nextUp(0.25);
        double drift = 0x1p-12;
        // In units of 2^-56, the local ray starts at (-8, 3.5) and reaches the radius-four cap.
        double speedSquared = 0.25 + drift * drift;
        double projection = 4 - 3.5 * drift;
        double excess = 64 + 3.5 * 3.5 - 16;
        double localTime = excess / (projection + Math.sqrt(projection * projection - speedSquared * excess));
        double expected = localTime * unit;
        double normalX = (-8 + 0.5 * localTime) / 4;
        double normalY = (3.5 + drift * localTime) / 4;

        var hit = ColliderCast2D.cast(circle, x, y, 0.5, drift,
                box, 0, unit / 2, 0, 0).orElseThrow();
        assertEquals(expected, hit.fraction(), 4 * Math.ulp(expected));
        assertHit(hit, expected, normalX, normalY, false);
        var reversed = ColliderCast2D.cast(box, 0, unit / 2, 0, 0,
                circle, x, y, 0.5, drift).orElseThrow();
        assertEquals(hit.fraction(), reversed.fraction());
        assertHit(reversed, expected, -normalX, -normalY, false);
        assertTrue(ColliderCast2D.cast(circle, x, y, 0.5, drift, box, 0, 0, 0, 0).isEmpty());
    }

    @Test
    void rejectsNonFiniteCentersAndDisplacementsForEitherBody() {
        assertThrows(IllegalArgumentException.class,
                () -> ColliderCast2D.cast(CIRCLE, Double.NaN, 0, 1, 0, UNIT_BOX, 2, 0, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> ColliderCast2D.cast(CIRCLE, 0, 0, 1, Double.POSITIVE_INFINITY, UNIT_BOX, 2, 0, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> ColliderCast2D.cast(CIRCLE, 0, 0, 1, 0, UNIT_BOX, 2, Double.NEGATIVE_INFINITY, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> ColliderCast2D.cast(CIRCLE, 0, 0, 1, 0, UNIT_BOX, 2, 0, Double.NaN, 0));
    }

    private static BigDecimal exactHalfChordSquared(double radius, double across) {
        BigDecimal exactRadius = new BigDecimal(radius);
        BigDecimal exactAcross = new BigDecimal(Math.abs(across));
        return exactRadius.subtract(exactAcross).multiply(exactRadius.add(exactAcross));
    }

    private static void assertHit(ColliderCast2D.Hit hit, double fraction, double normalX, double normalY,
                                  boolean initialOverlap) {
        assertEquals(fraction, hit.fraction(), EPSILON);
        assertEquals(normalX, hit.normalX(), EPSILON);
        assertEquals(normalY, hit.normalY(), EPSILON);
        assertEquals(initialOverlap, hit.initialOverlap());
    }
}
