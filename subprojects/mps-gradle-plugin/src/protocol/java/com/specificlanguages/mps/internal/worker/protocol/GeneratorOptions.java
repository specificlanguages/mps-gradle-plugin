package com.specificlanguages.mps.internal.worker.protocol;

import java.io.Serializable;

/**
 * Generator options of an MPS build project, as the Ant {@code generate} task of Ant build scripts receives them.
 *
 * @param parallelThreads parallel generation is on when above 1 and {@code strict} is on
 */
public record GeneratorOptions(boolean strict, int parallelThreads, boolean inplace, boolean hideWarnings,
                               boolean createStaticRefs) implements Serializable {
    /**
     * The options that MPS's build language writes into Ant build scripts of MPS build projects without
     * {@code BuildMps_GeneratorOptions}.
     */
    public static final GeneratorOptions DEFAULTS = new GeneratorOptions(true, 8, false, false, true);
}
