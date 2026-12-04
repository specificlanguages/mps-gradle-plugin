package com.specificlanguages.mps.modelparser.build;

/**
 * The generator options of a build project ({@code BuildMps_GeneratorOptions}). Properties that the model doesn't set
 * are {@code false}.
 *
 * @param parallelThreads the number of generator threads: 1 unless parallel generation is on, and at least 1
 */
public record BuildGeneratorOptions(
        boolean strict, int parallelThreads, boolean inplace, boolean hideWarnings, boolean createStaticRefs) {
}
