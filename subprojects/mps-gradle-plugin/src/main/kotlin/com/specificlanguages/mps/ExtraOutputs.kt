package com.specificlanguages.mps

import com.specificlanguages.mps.deps.ModuleId
import org.gradle.api.Action
import org.gradle.api.Incubating

/**
 * Configures extra output directories written by MPS make facets or generators that are not declared in module
 * descriptors, such as `doc_gen` written by mbeddr's documentation languages.
 *
 * Configured inside [CachingOptions.extraOutputs]. This type is experimental, like
 * [MpsExtension.makeModulesSeparately]: its methods may change in minor releases.
 */
@Incubating
interface ExtraOutputs {
    /**
     * Adds extra output directories for every own module whose models use or engage the language identified by
     * [moduleReference] (a module reference such as `2374bc90-7e37-41f1-a9c4-c2e35194c36a(com.mbeddr.doc)` or a bare
     * module ID).
     *
     * Models match when they import the language directly, import an own devkit that exports it (directly or through
     * extended own devkits), or engage it on generation. External devkits are not expanded at configuration time; use
     * [devkit] to match modules that import an external devkit. Unmatched rules are ignored.
     */
    fun language(moduleReference: String, configure: Action<in ExtraOutputDirectories>)

    /**
     * Adds extra output directories for every own module whose models import the devkit identified by [moduleReference]
     * (a module reference such as `a2eb3a43-fcc2-4200-80dc-c60110c4862d(jetbrains.mps.devkit.templates)` or a bare
     * module ID).
     *
     * Models match when they import the devkit directly or import an own devkit that extends it (directly or through
     * extended own devkits). External devkits are not expanded at configuration time. Unmatched rules are ignored.
     */
    fun devkit(moduleReference: String, configure: Action<in ExtraOutputDirectories>)

    /**
     * Adds extra output directories for the own module identified by [moduleReference] (a module reference or a bare
     * module ID). Unmatched rules are ignored.
     */
    fun module(moduleReference: String, configure: Action<in ExtraOutputDirectories>)
}

/**
 * Lists extra output directories relative to the parent of a module's output root (by default the module directory for
 * languages and solutions, and `<module>/generator` for nested generators).
 *
 * This type is experimental, like [MpsExtension.makeModulesSeparately]: its methods may change in minor releases.
 */
@Incubating
interface ExtraOutputDirectories {
    /**
     * Declares a directory at [path] relative to the parent of the module's output root as an output directory of
     * matching make tasks. Must be a non-empty relative path without `${...}` path variables that stays inside the base
     * directory (not `.` and not escaping via `..`).
     */
    fun directory(path: String)
}

/** Extra output directory rules by language ID, devkit ID, and module ID, snapshotted when planning make tasks. */
internal class ExtraOutputRules(
    val byLanguage: Map<ModuleId, List<String>> = emptyMap(),
    val byDevKit: Map<ModuleId, List<String>> = emptyMap(),
    val byModule: Map<ModuleId, List<String>> = emptyMap(),
) {
    /**
     * Distinct sorted relative output paths declared for [moduleId] with [usedAndEngagedLanguages] and [usedDevKits].
     */
    fun directoriesFor(
        moduleId: ModuleId,
        usedAndEngagedLanguages: Collection<ModuleId>,
        usedDevKits: Collection<ModuleId>,
    ): List<String> = buildSet {
        byModule[moduleId]?.let(::addAll)
        for (language in usedAndEngagedLanguages) {
            byLanguage[language]?.let(::addAll)
        }
        for (devKit in usedDevKits) {
            byDevKit[devKit]?.let(::addAll)
        }
    }
        .sorted()

    companion object {
        val EMPTY = ExtraOutputRules()
    }
}
