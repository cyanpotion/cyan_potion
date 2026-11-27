package com.xenoamess.cyan_potion.base.memory;

/** Indicates that a backend still references a resource and cannot release it yet. */
public final class ResourceInUseException extends IllegalStateException {
    public ResourceInUseException(String message) {
        super(message);
    }
}
