package com.xenoamess.cyan_potion.spine;

import com.esotericsoftware.spine.AnimationState;
import com.esotericsoftware.spine.AnimationStateData;
import com.esotericsoftware.spine.Skeleton;
import com.esotericsoftware.spine.SkeletonData;

/** Animation tracks and pose for one character, updated independently of rendering. */
public final class SpinePlayback {
    private final Skeleton skeleton;
    private final AnimationState animationState;

    /**
     * Creates an instance in its setup pose.
     *
     * @param data shared skeleton data that must outlive this instance
     * @throws IllegalArgumentException if a skeleton with physics has a nonpositive or nonfinite
     *                                  step or reference scale
     */
    public SpinePlayback(SkeletonData data) {
        var constraints = data.getPhysicsConstraints();
        for (int index = 0; index < constraints.size; index++) {
            var constraint = constraints.get(index);
            float step = constraint.getStep();
            if (!Float.isFinite(step) || step <= 0) {
                throw new IllegalArgumentException("Spine physics constraint '" + constraint.getName()
                    + "' must have a positive finite step, found " + step);
            }
        }
        if (constraints.notEmpty()) {
            float referenceScale = data.getReferenceScale();
            if (!Float.isFinite(referenceScale) || referenceScale <= 0) {
                throw new IllegalArgumentException("Spine physics reference scale must be positive and finite, found "
                    + referenceScale);
            }
        }

        skeleton = new Skeleton(data);
        animationState = new AnimationState(new AnimationStateData(data));
        skeleton.updateWorldTransform(Skeleton.Physics.reset);
    }

    /** @return this instance's pose, including skin, position, and scale */
    public Skeleton skeleton() {
        return skeleton;
    }

    /** @return tracks and animation mixing settings for this instance */
    public AnimationState animationState() {
        return animationState;
    }

    /**
     * Plays a named animation on the primary track, using the configured mix times.
     * A zero-duration animation holds its pose and completes once.
     *
     * @param name animation name from the export
     * @param loop whether to repeat the animation when it has a duration
     * @throws IllegalArgumentException if the animation is missing
     */
    public void play(String name, boolean loop) {
        var animation = skeleton.getData().findAnimation(name);
        if (animation == null) {
            throw new IllegalArgumentException("Unknown Spine animation: " + name);
        }
        animationState.setAnimation(0, animation, loop && animation.getDuration() != 0);
        update(0);
    }

    /**
     * Advances animation tracks and updates constraints and world transforms.
     *
     * @param seconds nonnegative elapsed time in seconds
     * @throws IllegalArgumentException if elapsed time is negative or nonfinite
     */
    public void update(float seconds) {
        if (!Float.isFinite(seconds) || seconds < 0) {
            throw new IllegalArgumentException("Spine elapsed time must be nonnegative and finite");
        }
        animationState.update(seconds);
        animationState.apply(skeleton);
        skeleton.update(seconds);
        skeleton.updateWorldTransform(Skeleton.Physics.update);
    }
}
