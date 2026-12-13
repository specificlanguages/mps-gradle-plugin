package com.specificlanguages.mps.modelparser;

import java.io.Serializable;
import java.util.Collections;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * The languages and devkits that models use, from their headers ({@code <use id="..."/>} and
 * {@code <devkit ref="..."/>} in {@code <languages>}), by ID. Languages engaged on generation are not part of it.
 *
 * @param languages the module IDs of the used languages, sorted
 * @param devKits the module IDs of the used devkits, sorted
 */
public record ModelLanguageImports(SortedSet<ModuleId> languages, SortedSet<ModuleId> devKits) implements Serializable {
    /** No language and no devkit. */
    public static final ModelLanguageImports NONE =
            new ModelLanguageImports(Collections.emptySortedSet(), Collections.emptySortedSet());

    public ModelLanguageImports {
        languages = Collections.unmodifiableSortedSet(new TreeSet<>(languages));
        devKits = Collections.unmodifiableSortedSet(new TreeSet<>(devKits));
    }
}
