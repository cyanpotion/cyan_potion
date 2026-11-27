package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

/** Category and mask bits that control which bodies may report and resolve contacts. */
public record CollisionFilter(int categoryBits, int maskBits) {
    public static final CollisionFilter DEFAULT = new CollisionFilter(1, -1);

    public CollisionFilter {
        if (categoryBits == 0) {
            throw new IllegalArgumentException("A body must belong to at least one collision category");
        }
    }

    /** Returns whether both filters permit the contact. A zero mask disables every contact. */
    public boolean allows(CollisionFilter other) {
        return (categoryBits & other.maskBits) != 0 && (other.categoryBits & maskBits) != 0;
    }
}
