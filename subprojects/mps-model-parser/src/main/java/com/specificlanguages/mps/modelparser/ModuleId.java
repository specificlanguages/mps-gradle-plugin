package com.specificlanguages.mps.modelparser;

import java.io.Serializable;
import java.util.Objects;

/**
 * The module ID of an MPS module: the ID that identifies the module in the repository, usually a UUID, or, for a
 * foreign module ID, {@code ~} followed by a name.
 *
 * @param value the module ID as MPS writes it
 */
public record ModuleId(String value) implements Comparable<ModuleId>, Serializable {
    public ModuleId {
        Objects.requireNonNull(value, "value");
    }

    /**
     * The module ID of a module reference written as {@code id(name)}. Whitespace around the reference is ignored.
     */
    public static ModuleId ofReference(String reference) {
        Objects.requireNonNull(reference, "reference");
        String trimmed = reference.trim();
        int parenthesis = trimmed.indexOf('(');
        return new ModuleId(parenthesis < 0 ? trimmed : trimmed.substring(0, parenthesis));
    }

    /** Orders module IDs by {@link #value}. */
    @Override
    public int compareTo(ModuleId other) {
        return value.compareTo(other.value);
    }

    /** The module ID as MPS writes it. */
    @Override
    public String toString() {
        return value;
    }
}
