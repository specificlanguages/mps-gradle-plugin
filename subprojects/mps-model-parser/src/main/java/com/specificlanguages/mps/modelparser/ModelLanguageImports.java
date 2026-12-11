package com.specificlanguages.mps.modelparser;

import java.io.Serializable;
import java.util.Collections;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * The languages and devkits that models use, and the languages that they engage on generation, from their headers
 * ({@code <use id="..."/>}, {@code <devkit ref="..."/>} and {@code <engage id="..."/>} in {@code <languages>}), by ID.
 *
 * @param languages the module IDs of the used languages, sorted
 * @param devKits the module IDs of the used devkits, sorted
 * @param engagedLanguages the IDs of the languages engaged on generation, sorted
 */
public record ModelLanguageImports(
        SortedSet<ModuleId> languages, SortedSet<ModuleId> devKits, SortedSet<ModuleId> engagedLanguages)
        implements Serializable {
    /** No used language, no devkit and no engaged language. */
    public static final ModelLanguageImports NONE =
            new ModelLanguageImports(
                    Collections.emptySortedSet(), Collections.emptySortedSet(), Collections.emptySortedSet());

    public ModelLanguageImports {
        languages = Collections.unmodifiableSortedSet(new TreeSet<>(languages));
        devKits = Collections.unmodifiableSortedSet(new TreeSet<>(devKits));
        engagedLanguages = Collections.unmodifiableSortedSet(new TreeSet<>(engagedLanguages));
    }
}
