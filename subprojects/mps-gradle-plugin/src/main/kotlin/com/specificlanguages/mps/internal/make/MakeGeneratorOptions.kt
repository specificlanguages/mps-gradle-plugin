package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input

/**
 * Generator options of an MPS build project, as set in `BuildMps_GeneratorOptions` or the defaults of MPS's build
 * language, tracked as a nested task input on [DefaultMakeModuleCycle].
 */
internal abstract class MakeGeneratorOptions {
    /** Whether the generator runs in strict mode. */
    @get:Input abstract val strict: Property<Boolean>

    /** The number of generator threads; parallel generation is on when it is above 1 and [strict] is on. */
    @get:Input abstract val parallelThreads: Property<Int>

    /** Whether the generator applies transformations in place. */
    @get:Input abstract val inplace: Property<Boolean>

    /** Whether the generator hides warnings about children in a wrong role. */
    @get:Input abstract val hideWarnings: Property<Boolean>

    /** Whether the generator creates static references rather than dynamic ones. */
    @get:Input abstract val createStaticRefs: Property<Boolean>

    internal fun set(options: GeneratorOptions) {
        strict.set(options.strict())
        parallelThreads.set(options.parallelThreads())
        inplace.set(options.inplace())
        hideWarnings.set(options.hideWarnings())
        createStaticRefs.set(options.createStaticRefs())
    }

    internal fun toProtocol() =
        GeneratorOptions(
            strict.get(),
            parallelThreads.get(),
            inplace.get(),
            hideWarnings.get(),
            createStaticRefs.get(),
        )
}
