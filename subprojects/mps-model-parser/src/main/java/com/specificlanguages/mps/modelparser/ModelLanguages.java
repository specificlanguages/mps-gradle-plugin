package com.specificlanguages.mps.modelparser;

import java.io.Serializable;
import java.util.Collection;
import java.util.Collections;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * The languages and devkits that models use, from their headers ({@code <use id="..."/>} and
 * {@code <devkit ref="..."/>} in {@code <languages>}), by ID. Languages engaged on generation are not part of it.
 *
 * @param languages the IDs of the used languages, sorted
 * @param devKits the module IDs of the used devkits, sorted
 */
public record ModelLanguages(SortedSet<String> languages, SortedSet<String> devKits) implements Serializable {
    /** No language and no devkit. */
    public static final ModelLanguages NONE = of(Collections.emptySet(), Collections.emptySet());

    public ModelLanguages {
        languages = Collections.unmodifiableSortedSet(new TreeSet<>(languages));
        devKits = Collections.unmodifiableSortedSet(new TreeSet<>(devKits));
    }

    /** The languages {@code languages} and the devkits {@code devKits}. */
    public static ModelLanguages of(Collection<String> languages, Collection<String> devKits) {
        return new ModelLanguages(new TreeSet<>(languages), new TreeSet<>(devKits));
    }
}
