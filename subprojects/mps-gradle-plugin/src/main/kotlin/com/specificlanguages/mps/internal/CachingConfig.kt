package com.specificlanguages.mps.internal

import com.specificlanguages.mps.ExtraOutputRules

/** Immutable snapshot of `mps.caching` rules captured when `mps.makeModulesSeparately()` is called. */
internal class CachingConfig(val extraOutputRules: ExtraOutputRules, val ignoredBuildConcepts: Set<String>)
