package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MutableExtraOutputRules
import org.gradle.api.GradleException

/**
 * Accumulates `mps.caching` rules before `mps.makeModulesSeparately()` and freezes them into a [CachingConfig]
 * snapshot.
 */
internal class MutableCachingState {
    private val extraOutputRules = MutableExtraOutputRules()
    private val ignoredConcepts = linkedSetOf<String>()
    private var frozen = false

    fun mutableExtraOutputRules(): MutableExtraOutputRules {
        extraOutputRules.checkMutable()
        return extraOutputRules
    }

    fun ignoreBuildConcepts(concepts: Array<out String>) {
        if (frozen) {
            throw GradleException(
                "Ignored build concepts cannot be configured after mps.makeModulesSeparately() was called."
            )
        }
        for (concept in concepts) {
            val trimmed = concept.trim()
            if (trimmed.isEmpty()) {
                throw GradleException("Ignored build concept name must not be blank.")
            }
            ignoredConcepts.add(trimmed)
        }
    }

    fun snapshot(): CachingConfig {
        frozen = true
        return CachingConfig(extraOutputRules.snapshot(), ignoredConcepts.toSet())
    }
}
