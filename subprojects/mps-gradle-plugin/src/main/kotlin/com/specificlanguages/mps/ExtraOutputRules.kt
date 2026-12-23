package com.specificlanguages.mps

import com.specificlanguages.mps.deps.ModuleId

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
