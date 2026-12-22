package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.GeneratorDeps
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ModelModuleDeps
import com.specificlanguages.mps.deps.ModuleDeps
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.deps.SolutionDeps
import java.io.File

/**
 * The **own modules** of a **Gradle project** and the dependencies between them, built from checked-in
 * `<descriptor>.deps.json` files. The dependencies of **external modules** are not part of the graph.
 *
 * A generator is a module of its own, as in MPS: a language doesn't need its generators, a generator needs its
 * language. A language and its generators share a descriptor file.
 *
 * Queries are available for:
 * - [runtimeClosure]: the modules that loading modules needs, like MPS's dependencies of kind `EXECUTE` but without
 *   dependencies that MPS leaves off the class path;
 * - [generationClosure]: the modules that generating modules needs in addition, including devkit generation plan
 *   modules, required languages, and required generators for directly imported devkits;
 * - [exportClosure]: the modules needed by another **Gradle project** that uses or depends on a published module.
 *
 * Make-order scheduling and **module cycle** detection live in [MakeOrder].
 */
internal class ModuleGraph(modules: Collection<LoadedModule>) {
    /** The modules of the graph. */
    val modules: List<LoadedModule> = modules.distinct()

    private val modulesByFile = this.modules.groupBy { key(it.file.toFile()) }

    private val modulesById = this.modules.associateBy { it.id }

    /** The devkits that the models of each module import directly, by module ID. */
    private val directDevKits: Map<ModuleId, List<ModuleId>> =
        this.modules.associate { module ->
            val devKits = (module.deps as? ModelModuleDeps)?.importedDevKits().orEmpty()
            module.id to devKits
        }

    /**
     * The IDs of the devkits that each module uses directly or through extended own devkits (including external devkits
     * referenced directly or extended by own devkits), by module ID.
     */
    private val usedDevKits: Map<ModuleId, List<ModuleId>>

    /** The languages that each module uses directly or via own devkits, by module ID. */
    private val usedLanguages: Map<ModuleId, List<ModuleId>>

    /** Plan-owning modules required by generation plans of directly imported own devkits, by module ID. */
    private val generationPlanModules: Map<ModuleId, List<ModuleId>>

    /** Languages required by generation plans of directly imported own devkits, by module ID. */
    private val generationPlanLanguages: Map<ModuleId, List<ModuleId>>

    /** Generators required by generation plans of directly imported own devkits, by module ID. */
    private val generationPlanGenerators: Map<ModuleId, List<ModuleId>>

    init {
        val devKits = mutableMapOf<ModuleId, List<ModuleId>>()
        val languages = mutableMapOf<ModuleId, List<ModuleId>>()
        val planModules = mutableMapOf<ModuleId, List<ModuleId>>()
        val planLanguages = mutableMapOf<ModuleId, List<ModuleId>>()
        val planGenerators = mutableMapOf<ModuleId, List<ModuleId>>()
        for (module in this.modules) {
            val id = module.id
            val direct = directDevKits[id].orEmpty()
            val externalDevKits = linkedSetOf<ModuleId>()
            val ownDevKits = extendedDevKitsClosure(direct, modulesById, externalDevKits)
            devKits[id] = ownDevKits.map { it.id } + externalDevKits
            languages[id] = usedLanguagesOf(module.deps, ownDevKits)

            // As in MPS (GenPlanExtractor.planFromDevKitImpl), only directly imported devkits contribute a generation
            // plan — devkits extended by an imported devkit do not.
            val pModules = linkedSetOf<ModuleId>()
            val pLanguages = linkedSetOf<ModuleId>()
            val pGenerators = linkedSetOf<ModuleId>()
            for (dkId in direct) {
                val plan = (modulesById[dkId]?.deps as? DevKitDeps)?.generationPlan() ?: continue
                pModules.addAll(plan.planModules())
                pLanguages.addAll(plan.requiredLanguages())
                pGenerators.addAll(plan.requiredGenerators())
            }
            planModules[id] = pModules.toList()
            planLanguages[id] = pLanguages.toList()
            planGenerators[id] = pGenerators.toList()
        }
        usedDevKits = devKits
        usedLanguages = languages
        generationPlanModules = planModules
        generationPlanLanguages = planLanguages
        generationPlanGenerators = planGenerators
    }

    /**
     * The languages that each module uses, engages on generation, or requires via generation plans of directly imported
     * own devkits, by module ID.
     */
    private val usedAndEngagedLanguages: Map<ModuleId, List<ModuleId>> =
        this.modules.associate { module ->
            val id = module.id
            val engaged = (module.deps as? ModelModuleDeps)?.engagedLanguages().orEmpty()
            id to (usedLanguages.getValue(id) + engaged + generationPlanLanguages.getValue(id)).distinct()
        }

    /** The module that [file] describes, other than the generators of a language, if the graph has it. */
    fun module(file: File): LoadedModule? = modulesByFile[key(file)]?.firstOrNull { it.deps !is GeneratorDeps }

    /** The module with the ID [id], if the graph has it. */
    fun module(id: ModuleId): LoadedModule? = modulesById[id]

    /**
     * The IDs of the languages that module [id] uses (directly or via own devkits), engages on generation, or requires
     * via generation plans of directly imported own devkits, or an empty list if none.
     */
    fun usedAndEngagedLanguagesOf(id: ModuleId): List<ModuleId> = usedAndEngagedLanguages[id].orEmpty()

    /**
     * The IDs of the devkits that module [id]'s models use directly or through extended own devkits (including external
     * devkits referenced directly or extended by own devkits), or an empty list if none.
     */
    fun usedDevKitsOf(id: ModuleId): List<ModuleId> = usedDevKits[id].orEmpty()

    /** The IDs of the generators required by generation plans of directly imported own devkits of module [id]. */
    fun generationPlanGeneratorsOf(id: ModuleId): List<ModuleId> = generationPlanGenerators[id].orEmpty()

    /**
     * The IDs of the modules that [module] needs directly, besides its declared `<dependencies>` entries: extended
     * languages, a generator's language, language runtimes and external templates, a devkit's exported solutions and
     * extended devkits, the devkits that its models import directly, and the plan-owning modules of any generation
     * plans on those directly imported own devkits.
     */
    fun directNeedsOf(module: LoadedModule): List<ModuleId> = buildList {
        when (val deps = module.deps) {
            is LanguageDeps -> addAll(deps.extendedLanguages())
            is GeneratorDeps -> {
                add(deps.sourceLanguage())
                (modulesById[deps.sourceLanguage()]?.deps as? LanguageDeps)?.let { addAll(it.runtimes()) }
                addAll(deps.externalTemplateGenerators())
            }
            is SolutionDeps -> {}
            is DevKitDeps -> {
                addAll(deps.exportedSolutions())
                addAll(deps.extendedDevKits())
            }
        }
        addAll(directDevKits[module.id].orEmpty())
        addAll(generationPlanModules[module.id].orEmpty())
    }

    /** The modules that [files] describe, without duplicates, leaving out files that the graph doesn't have. */
    fun modulesOf(files: Collection<File>): List<LoadedModule> =
        files.flatMap { modulesByFile[key(it)].orEmpty() }.distinct()

    /**
     * The modules that loading [roots] needs, transitively: their dependencies (other than those of scope `design` and
     * `generate-into`), the devkits that their models use, and the runtimes of the languages they use and that their
     * models engage on generation. A devkit needs the solutions it exports and the devkits it extends. The runtimes of
     * a language include those of the languages it extends and generates into. As in MPS, a language depends on the
     * languages it extends but not on its generators, and a generator depends on its language, the runtimes of its
     * language and the generators whose templates it uses. The reexport flag of dependencies doesn't count.
     */
    fun runtimeClosure(roots: Collection<LoadedModule>): ModuleClosure = closure(roots, roots)

    /**
     * The modules that generating [roots] needs besides [roots]: the [runtimeClosure] of [roots], and the languages
     * they use, engage on generation, or require via devkit generation plans (with extended languages, generators, and
     * runtimes), plus any generators directly required by devkit generation plans.
     */
    fun generationClosure(roots: Collection<LoadedModule>): ModuleClosure {
        val external = mutableSetOf<ModuleId>()
        val startIds = roots.flatMap {
            usedAndEngagedLanguages.getValue(it.id) + generationPlanGenerators.getValue(it.id)
        }
        val languagesAndGenerators =
            languagesAndGeneratorsOf(
                startIds,
                modulesById,
                usedAndEngagedLanguages,
                generationPlanGenerators,
                external,
            )
        val closure = closure(roots + languagesAndGenerators, roots)
        return ModuleClosure(closure.modules, closure.external + external)
    }

    /**
     * The modules that another **Gradle project** needs from this **Gradle project** when its modules depend on or use
     * [module], together with [module] itself, and the **module IDs** of **external modules** to forward from upstream
     * **Gradle projects**.
     */
    fun exportClosure(module: LoadedModule): ModuleClosure {
        val external = mutableSetOf<ModuleId>()
        val extraRoots = mutableListOf<LoadedModule>()
        val (devKits, startIds) =
            when (val deps = module.deps) {
                is SolutionDeps -> return closure(listOf(module), emptyList())
                is DevKitDeps -> {
                    val kits = extendedDevKitsClosure(listOf(module.id), modulesById, external)
                    val plan = deps.generationPlan()
                    val planLangAndGenIds = buildList {
                        if (plan != null) {
                            for (planModId in plan.planModules()) {
                                val own = modulesById[planModId]
                                if (own != null) extraRoots.add(own) else external.add(planModId)
                            }
                            addAll(plan.requiredLanguages())
                            addAll(plan.requiredGenerators())
                        }
                    }
                    kits to (kits.flatMap { (it.deps as DevKitDeps).exportedLanguages() } + planLangAndGenIds)
                }
                is LanguageDeps,
                is GeneratorDeps -> emptySet<LoadedModule>() to listOf(module.id)
            }
        val languagesAndGenerators =
            languagesAndGeneratorsOf(
                startIds,
                modulesById,
                usedAndEngagedLanguages,
                generationPlanGenerators,
                external,
            )
        val runtimeLanguageIds = buildSet {
            for (entry in languagesAndGenerators) {
                when (val entryDeps = entry.deps) {
                    is LanguageDeps -> add(entryDeps.id())
                    is GeneratorDeps -> add(entryDeps.sourceLanguage())
                    is SolutionDeps,
                    is DevKitDeps -> {}
                }
            }
        }
        val runtimes = runtimeLanguageIds.flatMap { runtimesOf(it, external) }
        val result = closure(devKits + extraRoots + languagesAndGenerators + runtimes, emptyList())
        return ModuleClosure(result.modules, result.external + external)
    }

    /** The modules that [start] need at runtime, and [start], without [excluded]. */
    private fun closure(start: Collection<LoadedModule>, excluded: Collection<LoadedModule>): ModuleClosure {
        val external = mutableSetOf<ModuleId>()
        val reached = linkedSetOf<LoadedModule>()
        val pending = ArrayDeque(start)
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (!reached.add(next)) continue
            for (id in runtimeNeeds(next, this)) {
                val needed = modulesById[id]
                if (needed == null) external.add(id) else pending.add(needed)
            }
            for (language in usedAndEngagedLanguages.getValue(next.id)) {
                pending.addAll(runtimesOf(language, external))
            }
        }
        val excludedSet = excluded.toSet()
        val modules = reached.filter { it !in excludedSet }.sortedWith(compareBy({ it.file }, { it.id }))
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
internal class ModuleClosure(val modules: List<LoadedModule>, val external: Set<ModuleId>) {
    /** The descriptor files of [modules], without duplicates: a language and its generators share one. */
    val files: List<File>
        get() = modules.map { it.file.toFile() }.distinct()
}

private fun usedLanguagesOf(deps: ModuleDeps, ownDevKits: Collection<LoadedModule>): List<ModuleId> {
    if (deps !is ModelModuleDeps) return emptyList()
    val languages = linkedSetOf<ModuleId>()
    languages.addAll(deps.usedLanguages())
    for (devKit in ownDevKits) {
        languages.addAll((devKit.deps as DevKitDeps).exportedLanguages())
    }
    return languages.toList()
}

private fun extendedDevKitsClosure(
    startIds: Collection<ModuleId>,
    modulesById: Map<ModuleId, LoadedModule>,
    external: MutableSet<ModuleId> = mutableSetOf(),
): Set<LoadedModule> {
    val devKits = linkedSetOf<LoadedModule>()
    val seen = mutableSetOf<ModuleId>()
    val pending = ArrayDeque(startIds)
    while (pending.isNotEmpty()) {
        val id = pending.removeFirst()
        if (!seen.add(id)) continue
        val module = modulesById[id]
        when (val deps = module?.deps) {
            null -> external.add(id)
            is DevKitDeps -> {
                devKits.add(module)
                pending.addAll(deps.extendedDevKits())
            }
            is ModelModuleDeps -> {}
        }
    }
    return devKits
}

private fun languagesAndGeneratorsOf(
    startIds: Collection<ModuleId>,
    modulesById: Map<ModuleId, LoadedModule>,
    usedAndEngagedLanguages: Map<ModuleId, List<ModuleId>>,
    generationPlanGenerators: Map<ModuleId, List<ModuleId>>,
    external: MutableSet<ModuleId>,
): Set<LoadedModule> {
    val result = linkedSetOf<LoadedModule>()
    val pending = ArrayDeque(startIds)
    val seen = mutableSetOf<ModuleId>()
    while (pending.isNotEmpty()) {
        val id = pending.removeFirst()
        if (!seen.add(id)) continue
        val module = modulesById[id]
        when (val deps = module?.deps) {
            null -> external.add(id)
            is GeneratorDeps -> {
                result.add(module)
                pending.addAll(
                    usedAndEngagedLanguages.getValue(module.id) +
                        generationPlanGenerators.getValue(module.id) +
                        deps.externalTemplateGenerators()
                )
            }
            is LanguageDeps -> {
                result.add(module)
                pending.addAll(deps.extendedLanguages() + deps.generators())
            }
            is SolutionDeps,
            is DevKitDeps -> result.add(module)
        }
    }
    return result
}

private val NON_RUNTIME_DEPENDENCY_SCOPES = setOf(ModuleDeps.SCOPE_DESIGN, ModuleDeps.SCOPE_GENERATE_INTO)

private fun runtimeNeeds(module: LoadedModule, graph: ModuleGraph): List<ModuleId> = buildList {
    addAll(graph.directNeedsOf(module))
    when (val deps = module.deps) {
        is DevKitDeps -> {}
        is ModelModuleDeps ->
            for ((scope, ids) in deps.dependencies()) {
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
): List<LoadedModule> {
    val runtimes = mutableListOf<LoadedModule>()
    val seen = mutableSetOf<ModuleId>()
    val pending = ArrayDeque(listOf(id))
    while (pending.isNotEmpty()) {
        val next = pending.removeFirst()
        if (!seen.add(next)) continue
        val module = module(next)
        when (val deps = module?.deps) {
            null -> external?.add(next)
            is LanguageDeps -> {
                for (runtime in deps.runtimes()) {
                    module(runtime)?.let(runtimes::add) ?: external?.add(runtime)
                }
                pending.addAll(deps.extendedLanguages() + deps.dependencies(ModuleDeps.SCOPE_GENERATE_INTO))
            }
            is GeneratorDeps,
            is SolutionDeps,
            is DevKitDeps -> {}
        }
    }
    return runtimes
}
