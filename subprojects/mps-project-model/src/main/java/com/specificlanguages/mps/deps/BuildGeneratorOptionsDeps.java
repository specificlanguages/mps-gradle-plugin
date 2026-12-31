package com.specificlanguages.mps.deps;

/**
 * Generator options of an MPS build project ({@code BuildMps_GeneratorOptions}).
 *
 * @param strict whether the generator runs in strict mode
 * @param parallelThreads number of parallel generator threads (parallel mode is active when strict and &gt; 1)
 * @param inplace whether in-place transformations are enabled
 * @param hideWarnings whether warnings about children in a wrong role are hidden
 * @param createStaticRefs whether static references are created instead of dynamic ones
 */
public record BuildGeneratorOptionsDeps(
        boolean strict, int parallelThreads, boolean inplace, boolean hideWarnings, boolean createStaticRefs) {}
