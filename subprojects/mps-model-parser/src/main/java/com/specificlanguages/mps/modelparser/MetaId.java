package com.specificlanguages.mps.modelparser;

import java.util.Objects;

/**
 * A concept, property, child link or reference link of an MPS model, identified by its stable ids: the UUID of its
 * language and the id of the concept, plus the id of the feature for properties and links.
 *
 * @param language the UUID of the language
 * @param concept the id of the concept within the language
 * @param feature the id of the property or link within the concept, or 0 for the concept itself
 */
public record MetaId(String language, long concept, long feature) {
    public MetaId {
        Objects.requireNonNull(language, "language");
    }

    /** The id of a concept. */
    public MetaId(String language, long concept) {
        this(language, concept, 0);
    }
}
