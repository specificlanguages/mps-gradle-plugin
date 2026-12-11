package com.specificlanguages.mps.modelparser;

import java.io.Serializable;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * The languages and devkits that models use, and the languages that they engage on generation, from their headers
 * ({@code <use id="..."/>}, {@code <devkit ref="..."/>} and {@code <engage id="..."/>} in {@code <languages>}), by ID.
 *
 * @param languages the IDs of the used languages, sorted
 * @param devKits the module IDs of the used devkits, sorted
 * @param engagedLanguages the IDs of the languages engaged on generation, sorted
 */
public record ModelLanguages(SortedSet<String> languages, SortedSet<String> devKits, SortedSet<String> engagedLanguages)
        implements Serializable {
    /** No language and no devkit. */
    public static final ModelLanguages NONE = of(List.of(), List.of(), List.of());

    public ModelLanguages {
        languages = Collections.unmodifiableSortedSet(new TreeSet<>(languages));
        devKits = Collections.unmodifiableSortedSet(new TreeSet<>(devKits));
        engagedLanguages = Collections.unmodifiableSortedSet(new TreeSet<>(engagedLanguages));
    }

    /** The languages {@code languages} and the devkits {@code devKits}, engaging no language on generation. */
    public static ModelLanguages of(Collection<String> languages, Collection<String> devKits) {
        return of(languages, devKits, List.of());
    }

    /**
     * The languages {@code languages} and the devkits {@code devKits}, engaging the languages {@code engagedLanguages}
     * on generation.
     */
    public static ModelLanguages of(
            Collection<String> languages, Collection<String> devKits, Collection<String> engagedLanguages) {
        return new ModelLanguages(new TreeSet<>(languages), new TreeSet<>(devKits), new TreeSet<>(engagedLanguages));
    }
}
