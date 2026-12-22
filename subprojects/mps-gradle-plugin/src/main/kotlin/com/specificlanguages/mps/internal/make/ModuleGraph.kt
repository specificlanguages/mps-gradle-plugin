package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.Generator
import com.specificlanguages.mps.modelparser.Language
import com.specificlanguages.mps.modelparser.ModelLanguageImports
import com.specificlanguages.mps.modelparser.ModelModule
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleId
import com.specificlanguages.mps.modelparser.Solution
import java.io.File

/**
 * The **own modules** of a **Gradle project** and the dependencies between them. The dependencies of **external
 * modules** are not part of the graph.
 *
 * A generator is a module of its own, as in MPS: a language doesn't need its generators, a generator needs its
 * language. A language and its generators share a descriptor file.
 *
 * Queries are available for:
 * - [runtimeClosure]: the modules that loading modules needs, like MPS's dependencies of kind `EXECUTE` but without
 *   dependencies that MPS leaves off the class path;
 * - [generationClosure]: the modules that generating modules needs in addition;
 * - [exportClosure]: the modules needed by another **Gradle project** that uses or depends on a published module.
 *
 * Make-order scheduling and **module cycle** detection live in [MakeOrder].
 */
internal class ModuleGraph(
    modules: Collection<ModuleDescriptor>,
    /**
     * The languages and devkits that the models of modules use, and the languages that they engage on generation, by
     * module ID. Modules without an entry use and engage none.
     */
    private val modelLanguageImports: Map<ModuleId, ModelLanguageImports> = emptyMap(),
) {
    /** The modules of the graph. */
    val modules: List<ModuleDescriptor> = modules.distinct()

    private val modulesByFile = this.modules.groupBy { key(it.file().toFile()) }

    private val modulesById = this.modules.associateBy { it.id() }

    /** The devkits that the models of each module use, by module ID. */
    private val modelDevKits: Map<ModuleId, Set<ModuleId>> = modelLanguageImports.mapValues { it.value.devKits() }

    /**
     * The IDs of the devkits that each module uses directly or through extended own devkits (including external devkits
     * referenced directly or extended by own devkits), by module ID.
     */
    private val usedDevKits: Map<ModuleId, List<ModuleId>>

    /** The languages that each module uses, by module ID; see [usedLanguagesOf]. */
    private val usedLanguages: Map<ModuleId, List<ModuleId>>

    init {
        val devKits = mutableMapOf<ModuleId, List<ModuleId>>()
        val languages = mutableMapOf<ModuleId, List<ModuleId>>()
        for (id in modulesById.keys) {
            val externalDevKits = linkedSetOf<ModuleId>()
            val ownDevKits = extendedDevKitsClosure(modelDevKits[id].orEmpty(), modulesById, externalDevKits)
            devKits[id] = ownDevKits.map { it.id() } + externalDevKits
            languages[id] = usedLanguagesOf(modelLanguageImports[id], ownDevKits)
        }
        usedDevKits = devKits
        usedLanguages = languages
    }

    /**
     * The languages that each module uses, followed by the languages that its models engage on generation, by module
     * ID. As in MPS, generating a model runs the generators of the languages it engages (`EngagedGeneratorCollector`),
     * and the runtimes of these languages are dependencies of a source module (`RuntimesOfUsedLanguageCalculator`).
     */
    private val usedAndEngagedLanguages: Map<ModuleId, List<ModuleId>> = usedLanguages.mapValues { (id, used) ->
        (used + modelLanguageImports[id]?.engagedLanguages().orEmpty()).distinct()
    }

    /** The module that [file] describes, other than the generators of a language, if the graph has it. */
    fun module(file: File): ModuleDescriptor? = modulesByFile[key(file)]?.firstOrNull { it !is Generator }

    /** The module with the ID [id], if the graph has it. */
    fun module(id: ModuleId): ModuleDescriptor? = modulesById[id]

    /**
     * The IDs of the languages that module [id] uses (directly or via own devkits) or engages on generation, or an
     * empty list if none.
     */
    fun usedAndEngagedLanguagesOf(id: ModuleId): List<ModuleId> = usedAndEngagedLanguages[id].orEmpty()

    /**
     * The IDs of the devkits that module [id]'s models use directly or through extended own devkits (including external
     * devkits referenced directly or extended by own devkits), or an empty list if none.
     */
    fun usedDevKitsOf(id: ModuleId): List<ModuleId> = usedDevKits[id].orEmpty()

    /**
     * The IDs of the modules that [module] needs directly, besides its `<dependencies>` entries: extended languages, a
     * generator's language, language runtimes and external templates, a devkit's exported solutions and extended
     * devkits, and the devkits that its models use.
     */
    fun directNeedsOf(module: ModuleDescriptor): List<ModuleId> = buildList {
        when (module) {
            is Language -> addAll(module.extendedLanguages())
            is Generator -> {
                add(module.sourceLanguage())
                (modulesById[module.sourceLanguage()] as? Language)?.let { addAll(it.runtimes()) }
                addAll(module.externalTemplateGenerators())
            }
            is Solution -> {}
            is DevKit -> {
                addAll(module.exportedSolutions())
                addAll(module.extendedDevKits())
            }
        }
        addAll(modelDevKits[module.id()].orEmpty())
    }

    /** The modules that [files] describe, without duplicates, leaving out files that the graph doesn't have. */
    fun modulesOf(files: Collection<File>): List<ModuleDescriptor> =
        files.flatMap { modulesByFile[key(it)].orEmpty() }.distinct()

    /**
     * The modules that loading [roots] needs, transitively: their dependencies (other than those of scope `design` and
     * `generate-into`), the devkits that their models use, and the runtimes of the languages they use and that their
     * models engage on generation. A devkit needs the solutions it exports and the devkits it extends. The runtimes of
     * a language include those of the languages it extends and generates into. As in MPS, a language depends on the
     * languages it extends but not on its generators, and a generator depends on its language, the runtimes of its
     * language and the generators whose templates it uses. The reexport flag of dependencies doesn't count.
     */
    fun runtimeClosure(roots: Collection<ModuleDescriptor>): ModuleClosure = closure(roots, roots)

    /**
     * The modules that generating [roots] needs besides [roots]: the [runtimeClosure] of [roots], and the languages
     * they use or their models engage on generation, with the languages these extend, their generators, and the
     * [runtimeClosure] of those. The languages that the generators use or engage and the generators whose templates
     * they use are followed the same way. Generating a language doesn't need its generators.
     */
    fun generationClosure(roots: Collection<ModuleDescriptor>): ModuleClosure {
        val external = mutableSetOf<ModuleId>()
        val languagesAndGenerators =
            languagesAndGeneratorsOf(
                roots.flatMap { usedAndEngagedLanguages.getValue(it.id()) },
                modulesById,
                usedAndEngagedLanguages,
                external,
            )
        // The roots are generated, not run, but generating them needs their dependencies: generators resolve
        // references from the models of the roots into the models of those dependencies, and the generated code is
        // compiled against the dependencies and the runtimes of the languages that the roots use. The runtime closure
        // of the roots holds more than that, for example the runtimes needed only to run the dependencies, but it is
        // computed anyway for the languages, so the roots are added to its start for simplicity.
        val closure = closure(roots + languagesAndGenerators, roots)
        return ModuleClosure(closure.modules, closure.external + external)
    }

    /**
     * The modules that another **Gradle project** needs from this **Gradle project** when its modules depend on or use
     * [module], together with [module] itself, and the **module IDs** of **external modules** to forward from upstream
     * **Gradle projects**:
     * - for a [Solution]: `[module]` and its [runtimeClosure];
     * - for a [Language], [Generator], or [DevKit]: extended devkits (when starting from a [DevKit]), active languages
     *   and generators reachable from the module or devkit-exported languages (through `extendedLanguages`, owned
     *   `generators`, `external-templates`, and languages used or engaged by those generators), explicit runtimes of
     *   every language in that set and every generator's `sourceLanguage` (walking `extendedLanguages` and
     *   `generate-into` dependencies), and the runtime closure of all of them.
     *
     * Because per-module variants are keyed solely by **module ID** rather than how a consumer references the module,
     * `exportClosure` for a [Language], [Generator], or [DevKit] is an intentional safe superset that covers any
     * downstream usage (using or engaging a language, importing a devkit, referencing an external template generator,
     * or declaring a runtime dependency) — including transitive runtimes of `external-templates` generators' source
     * languages beyond immediate `sourceLanguage.runtimes()`.
     */
    fun exportClosure(module: ModuleDescriptor): ModuleClosure {
        val external = mutableSetOf<ModuleId>()
        val (devKits, startIds) =
            when (module) {
                is Solution -> return closure(listOf(module), emptyList())
                is DevKit -> {
                    val kits = extendedDevKitsClosure(listOf(module.id()), modulesById, external)
                    kits to kits.flatMap { it.exportedLanguages() }
                }
                is Language,
                is Generator -> emptySet<DevKit>() to listOf(module.id())
            }
        val languagesAndGenerators = languagesAndGeneratorsOf(startIds, modulesById, usedAndEngagedLanguages, external)
        // runtimeNeeds omits L.runtimes() and closure() only follows runtimes of usedAndEngagedLanguages, so
        // runtimes of languages in the set and generators' source languages are collected explicitly.
        val runtimeLanguageIds = buildSet {
            for (entry in languagesAndGenerators) {
                when (entry) {
                    is Language -> add(entry.id())
                    is Generator -> add(entry.sourceLanguage())
                    is Solution,
                    is DevKit -> {}
                }
            }
        }
        val runtimes = runtimeLanguageIds.flatMap { runtimesOf(it, external) }
        val result = closure(devKits + languagesAndGenerators + runtimes, emptyList())
        return ModuleClosure(result.modules, result.external + external)
    }

    /** The modules that [start] need at runtime, and [start], without [excluded]. */
    private fun closure(start: Collection<ModuleDescriptor>, excluded: Collection<ModuleDescriptor>): ModuleClosure {
        val external = mutableSetOf<ModuleId>()
        val reached = linkedSetOf<ModuleDescriptor>()
        val pending = ArrayDeque(start)
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (!reached.add(next)) continue
            for (id in runtimeNeeds(next, this)) {
                val needed = modulesById[id]
                if (needed == null) external.add(id) else pending.add(needed)
            }
            for (language in usedAndEngagedLanguages.getValue(next.id())) {
                pending.addAll(runtimesOf(language, external))
            }
        }
        val excludedSet = excluded.toSet()
        val modules = reached.filter { it !in excludedSet }.sortedWith(compareBy({ it.file() }, { it.id() }))
        return ModuleClosure(modules, external)
    }

    companion object {
        /** Identifies the file, also through symbolic links. */
        private fun key(file: File): File = file.canonicalFile
    }
}

/**
 * The modules in a closure computed by [ModuleGraph]: [modules] are those of the graph, sorted by descriptor file and
 * ID, and [external] are the IDs of the **external modules** and used languages that the graph doesn't have, whose
 * needs are therefore not followed.
 */
internal class ModuleClosure(val modules: List<ModuleDescriptor>, val external: Set<ModuleId>) {
    /** The descriptor files of [modules], without duplicates: a language and its generators share one. */
    val files: List<File>
        get() = modules.map { it.file().toFile() }.distinct()
}

/**
 * The languages that a module uses whose models use [modelLanguageImports] and reach [ownDevKits] through own devkit
 * extension: the directly imported languages and those exported by [ownDevKits]. As in MPS
 * (`AbstractModule.collectLanguagesAndDevkits`), they come from the models only, not from `<languageVersions>` in the
 * descriptor, which MPS writes from the models at design time.
 */
private fun usedLanguagesOf(
    modelLanguageImports: ModelLanguageImports?,
    ownDevKits: Collection<DevKit>,
): List<ModuleId> {
    if (modelLanguageImports == null) return emptyList()
    val languages = linkedSetOf<ModuleId>()
    languages.addAll(modelLanguageImports.languages())
    for (devKit in ownDevKits) {
        languages.addAll(devKit.exportedLanguages())
    }
    return languages.toList()
}

/** The [DevKit]s reachable from [startIds] through `extendedDevKits`. Missing **module IDs** go into [external]. */
private fun extendedDevKitsClosure(
    startIds: Collection<ModuleId>,
    modulesById: Map<ModuleId, ModuleDescriptor>,
    external: MutableSet<ModuleId> = mutableSetOf(),
): Set<DevKit> {
    val devKits = linkedSetOf<DevKit>()
    val seen = mutableSetOf<ModuleId>()
    val pending = ArrayDeque(startIds)
    while (pending.isNotEmpty()) {
        val id = pending.removeFirst()
        if (!seen.add(id)) continue
        when (val module = modulesById[id]) {
            null -> external.add(id)
            is DevKit -> {
                devKits.add(module)
                pending.addAll(module.extendedDevKits())
            }
            is ModelModule -> {}
        }
    }
    return devKits
}

/**
 * The languages and generators reachable from [startIds] through language extension, owned generators, template
 * generators, and languages that generators use or engage. Missing **module IDs** go into [external].
 */
private fun languagesAndGeneratorsOf(
    startIds: Collection<ModuleId>,
    modulesById: Map<ModuleId, ModuleDescriptor>,
    usedAndEngagedLanguages: Map<ModuleId, List<ModuleId>>,
    external: MutableSet<ModuleId>,
): Set<ModuleDescriptor> {
    val result = linkedSetOf<ModuleDescriptor>()
    val pending = ArrayDeque(startIds)
    val seen = mutableSetOf<ModuleId>()
    while (pending.isNotEmpty()) {
        val id = pending.removeFirst()
        if (!seen.add(id)) continue
        when (val module = modulesById[id]) {
            null -> external.add(id)
            is Generator -> {
                result.add(module)
                pending.addAll(usedAndEngagedLanguages.getValue(module.id()) + module.externalTemplateGenerators())
            }
            is Language -> {
                result.add(module)
                pending.addAll(module.extendedLanguages() + module.generators())
            }
            is Solution,
            is DevKit -> result.add(module)
        }
    }
    return result
}

private val NON_RUNTIME_DEPENDENCY_SCOPES = setOf(ModuleDescriptor.SCOPE_DESIGN, ModuleDescriptor.SCOPE_GENERATE_INTO)

/**
 * The IDs of the modules that [module] refers to and needs at runtime, as MPS declares them, and the devkits that its
 * models use. A language needs the languages it extends, not its generators. A generator needs its language, the
 * runtimes of its language and the generators whose templates it uses.
 */
private fun runtimeNeeds(module: ModuleDescriptor, graph: ModuleGraph): List<ModuleId> = buildList {
    addAll(graph.directNeedsOf(module))
    when (module) {
        is DevKit -> {}
        is ModelModule ->
            for ((scope, ids) in module.dependencies()) {
                if (scope !in NON_RUNTIME_DEPENDENCY_SCOPES) {
                    addAll(ids)
                }
            }
    }
}

/**
 * The runtimes of the language [id] in this graph, including those of the languages it extends and generates into.
 * Languages and runtimes that the graph doesn't have go into [external], if given.
 */
internal fun ModuleGraph.runtimesOf(
    id: ModuleId,
    external: MutableSet<ModuleId>? = null,
): List<ModuleDescriptor> {
    val runtimes = mutableListOf<ModuleDescriptor>()
    val seen = mutableSetOf<ModuleId>()
    val pending = ArrayDeque(listOf(id))
    while (pending.isNotEmpty()) {
        val next = pending.removeFirst()
        if (!seen.add(next)) continue
        when (val language = module(next)) {
            null -> external?.add(next)
            is Language -> {
                for (runtime in language.runtimes()) {
                    module(runtime)?.let(runtimes::add) ?: external?.add(runtime)
                }
                pending.addAll(
                    language.extendedLanguages() + language.dependencies(ModuleDescriptor.SCOPE_GENERATE_INTO)
                )
            }
            is Generator,
            is Solution,
            is DevKit -> {}
        }
    }
    return runtimes
}
