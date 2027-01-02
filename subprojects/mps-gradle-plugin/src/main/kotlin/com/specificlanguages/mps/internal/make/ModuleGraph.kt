package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.GeneratorDeps
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ModelModuleDeps
import com.specificlanguages.mps.deps.ModuleDeps
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.deps.SolutionDeps
import java.io.File

private val NON_RUNTIME_DEPENDENCY_SCOPES = setOf(ModuleDeps.SCOPE_DESIGN, ModuleDeps.SCOPE_GENERATE_INTO)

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
 * - [exportClosure]: the modules needed by another **Gradle project** that uses or depends on a published module;
 * - [makeOrder]: the make-order scheduling graph (reachability and **module cycle** detection live in [MakeOrder]).
 */
internal class ModuleGraph(modules: Collection<LoadedModule>) {
    /** Information collected from the module's models, rather than from the module descriptor itself. */
    private class IndexedModule(
        /** Devkits imported directly by the module's models. */
        val directDevKits: List<ModuleId>,
        /** Devkits used directly or through extended own devkits (including external devkits). */
        val usedDevKits: List<ModuleId>,
        /** Languages used (directly or via own devkits), engaged on generation, or required by direct devkit plans. */
        val usedAndEngagedLanguages: List<ModuleId>,
        /** Plan-owning modules required by generation plans of directly imported own devkits. */
        val generationPlanModules: List<ModuleId>,
        /** Generators required by generation plans of directly imported own devkits. */
        val generationPlanGenerators: List<ModuleId>,
    )

    /** The modules of the graph. */
    val modules: List<LoadedModule> = modules.distinct()

    private val modulesByFile = this.modules.groupBy { key(it.file.toFile()) }
    private val modulesById = this.modules.associateBy { it.id }
    private val indexedById: Map<ModuleId, IndexedModule> = this.modules.associate { it.id to index(it) }

    /** The module that [file] describes, other than the generators of a language, if the graph has it. */
    fun module(file: File): LoadedModule? = modulesByFile[key(file)]?.firstOrNull { it.deps !is GeneratorDeps }

    /** The module with the ID [id], if the graph has it. */
    fun module(id: ModuleId): LoadedModule? = modulesById[id]

    /** The modules that [files] describe, without duplicates, leaving out files that the graph doesn't have. */
    fun modulesOf(files: Collection<File>): List<LoadedModule> =
        files.flatMap { modulesByFile[key(it)].orEmpty() }.distinct()

    /**
     * The IDs of the languages that module [id] uses (directly or via own devkits), engages on generation, or requires
     * via generation plans of directly imported own devkits, or an empty list if none.
     */
    fun usedAndEngagedLanguagesOf(id: ModuleId): List<ModuleId> = indexedById[id]?.usedAndEngagedLanguages.orEmpty()

    /**
     * The IDs of the devkits that module [id]'s models use directly or through extended own devkits (including external
     * devkits referenced directly or extended by own devkits), or an empty list if none.
     */
    fun usedDevKitsOf(id: ModuleId): List<ModuleId> = indexedById[id]?.usedDevKits.orEmpty()

    /**
     * The modules that loading [roots] needs, transitively: their dependencies (other than those of scope `design` and
     * `generate-into`), the devkits that their models use, and the runtimes of the languages they use and that their
     * models engage on generation. A devkit needs the solutions it exports and the devkits it extends. The runtimes of
     * a language include those of the languages it extends and generates into. As in MPS, a language depends on the
     * languages it extends but not on its generators, and a generator depends on its language, the runtimes of its
     * language and the generators whose templates it uses. The reexport flag of dependencies doesn't count.
     */
    fun runtimeClosure(roots: Collection<LoadedModule>): ModuleClosure = closure(roots, excluded = roots)

    /**
     * The modules that generating [roots] needs besides [roots]: the [runtimeClosure] of [roots], and the languages
     * they use, engage on generation, or require via devkit generation plans (with extended languages, generators, and
     * runtimes), plus any generators directly required by devkit generation plans.
     */
    fun generationClosure(roots: Collection<LoadedModule>): ModuleClosure {
        val external = mutableSetOf<ModuleId>()
        val startIds = roots.flatMap { usedAndEngagedLanguagesOf(it.id) + generationPlanGeneratorsOf(it.id) }
        val languagesAndGenerators = languagesAndGenerators(startIds, external)
        val closure = closure(roots + languagesAndGenerators, excluded = roots)
        return ModuleClosure(closure.modules, closure.external + external)
    }

    /**
     * The modules that another **Gradle project** needs from this **Gradle project** when its modules depend on or use
     * [module], together with [module] itself, and the **module IDs** of **external modules** to forward from upstream
     * **Gradle projects**.
     */
    fun exportClosure(module: LoadedModule): ModuleClosure =
        when (val deps = module.deps) {
            is SolutionDeps -> closure(listOf(module), excluded = emptyList())
            is DevKitDeps -> exportDevKit(module, deps)
            is LanguageDeps,
            is GeneratorDeps -> exportLanguagesAndGenerators(listOf(module.id))
        }

    /**
     * The make-order scheduling graph of the **own modules** in this graph, as MPS orders the modules that it makes
     * (`ModulesCluster.fillEdges`), plus devkit generation plan dependencies:
     * - the languages a module extends;
     * - the languages it uses, engages on generation, or requires via generation plans of directly imported own
     *   devkits, with the languages that these extend, and their generators;
     * - the generators directly required by generation plans of directly imported own devkits;
     * - its dependencies of every scope, the generators whose templates it uses, the devkits that its models use, and
     *   the plan-owning modules of generation plans on directly imported own devkits;
     * - for a generator, its language and the runtimes of its language, which MPS counts as dependencies of a
     *   generator;
     * - the runtimes of the languages it uses, engages, or requires via generation plans, including those of the
     *   languages they extend and generate into;
     * - for a devkit, the solutions it exports and the devkits it extends.
     */
    fun makeOrder(): MakeOrder = MakeOrder(modules.associate { module -> module.id to makeOrderEdgesOf(module) })

    private fun index(module: LoadedModule): IndexedModule {
        val deps = module.deps
        val directDevKits = (deps as? ModelModuleDeps)?.importedDevKits().orEmpty()
        val externalDevKits = linkedSetOf<ModuleId>()
        val ownDevKits = extendedDevKits(directDevKits, externalDevKits)
        val usedDevKits = ownDevKits.map { it.id } + externalDevKits

        // As in MPS (GenPlanExtractor.planFromDevKitImpl), only directly imported devkits contribute a generation
        // plan — devkits extended by an imported devkit do not.
        val directPlans = directDevKits.mapNotNull { (modulesById[it]?.deps as? DevKitDeps)?.generationPlan() }
        val planModules = directPlans.flatMap { it.planModules() }.distinct()
        val planLanguages = directPlans.flatMap { it.requiredLanguages() }.distinct()
        val planGenerators = directPlans.flatMap { it.requiredGenerators() }.distinct()

        val usedAndEngagedLanguages = buildList {
            if (deps is ModelModuleDeps) {
                addAll(deps.usedLanguages())
                for (devKit in ownDevKits) addAll((devKit.deps as DevKitDeps).exportedLanguages())
                addAll(deps.engagedLanguages())
            }
            addAll(planLanguages)
        }
            .distinct()

        return IndexedModule(directDevKits, usedDevKits, usedAndEngagedLanguages, planModules, planGenerators)
    }

    private fun exportDevKit(module: LoadedModule, deps: DevKitDeps): ModuleClosure {
        val external = mutableSetOf<ModuleId>()
        val devKits = extendedDevKits(listOf(module.id), external)
        val planModules = mutableListOf<LoadedModule>()
        val planLanguageAndGeneratorIds = buildList {
            val plan = deps.generationPlan() ?: return@buildList
            for (planModId in plan.planModules()) {
                val own = modulesById[planModId]
                if (own != null) planModules.add(own) else external.add(planModId)
            }
            addAll(plan.requiredLanguages())
            addAll(plan.requiredGenerators())
        }
        val exportedIds = devKits.flatMap { (it.deps as DevKitDeps).exportedLanguages() } + planLanguageAndGeneratorIds
        return exportLanguagesAndGenerators(
            exportedIds,
            extraModules = devKits + planModules,
            extraExternal = external,
        )
    }

    private fun exportLanguagesAndGenerators(
        languageOrGeneratorIds: Collection<ModuleId>,
        extraModules: Collection<LoadedModule> = emptyList(),
        extraExternal: Set<ModuleId> = emptySet(),
    ): ModuleClosure {
        val external = extraExternal.toMutableSet()
        val languagesAndGenerators = languagesAndGenerators(languageOrGeneratorIds, external)
        val runtimeLanguageIds =
            languagesAndGenerators
                .mapNotNull { entry ->
                    when (val entryDeps = entry.deps) {
                        is LanguageDeps -> entryDeps.id()
                        is GeneratorDeps -> entryDeps.sourceLanguage()
                        is SolutionDeps,
                        is DevKitDeps -> null
                    }
                }
                .distinct()
        val runtimes = runtimeLanguageIds.flatMap { runtimesOf(it, external) }
        val result =
            closure(
                buildList {
                    addAll(extraModules)
                    addAll(languagesAndGenerators)
                    addAll(runtimes)
                },
                excluded = emptyList(),
            )
        return ModuleClosure(result.modules, result.external + external)
    }

    /** The modules that [start] need at runtime, and [start], without [excluded]. */
    private fun closure(start: Iterable<LoadedModule>, excluded: Collection<LoadedModule>): ModuleClosure {
        val external = mutableSetOf<ModuleId>()
        val reached =
            traverse(start.map { it.id }, external) { module ->
                buildList {
                    addAll(runtimeNeeds(module))
                    for (language in usedAndEngagedLanguagesOf(module.id)) {
                        for (runtime in runtimesOf(language, external)) add(runtime.id)
                    }
                }
            }
        val excludedSet = excluded.toSet()
        val modules = reached.filter { it !in excludedSet }.sortedWith(compareBy({ it.file }, { it.id }))
        return ModuleClosure(modules, external)
    }

    private fun extendedDevKits(startIds: Collection<ModuleId>, external: MutableSet<ModuleId>): Set<LoadedModule> =
        traverse(startIds, external, include = { it.deps is DevKitDeps }) { module ->
            (module.deps as? DevKitDeps)?.extendedDevKits().orEmpty()
        }

    private fun languagesAndGenerators(
        startIds: Collection<ModuleId>,
        external: MutableSet<ModuleId>,
    ): Set<LoadedModule> =
        traverse(startIds, external) { module ->
            when (val deps = module.deps) {
                is GeneratorDeps ->
                    buildList {
                        addAll(this@ModuleGraph.usedAndEngagedLanguagesOf(module.id))
                        addAll(this@ModuleGraph.generationPlanGeneratorsOf(module.id))
                        addAll(deps.externalTemplateGenerators())
                    }
                is LanguageDeps -> deps.extendedLanguages() + deps.generators()
                is SolutionDeps,
                is DevKitDeps -> emptyList()
            }
        }

    private fun generationPlanGeneratorsOf(id: ModuleId): List<ModuleId> =
        indexedById[id]?.generationPlanGenerators.orEmpty()

    private fun directNeedsOf(module: LoadedModule): List<ModuleId> = buildList {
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
        indexedById[module.id]?.let { indexed ->
            addAll(indexed.directDevKits)
            addAll(indexed.generationPlanModules)
        }
    }

    private fun runtimesOf(id: ModuleId, external: MutableSet<ModuleId>? = null): List<LoadedModule> {
        val languages =
            traverse(listOf(id), external, include = { it.deps is LanguageDeps }) { module ->
                val deps = module.deps as? LanguageDeps ?: return@traverse emptyList()
                deps.extendedLanguages() + deps.dependencies(ModuleDeps.SCOPE_GENERATE_INTO)
            }
        return languages.flatMap { language ->
            (language.deps as LanguageDeps).runtimes().mapNotNull { runtimeId ->
                modulesById[runtimeId].also { if (it == null) external?.add(runtimeId) }
            }
        }
    }

    private fun makeOrderEdgesOf(module: LoadedModule): Set<ModuleId> {
        val languages =
            traverse(usedAndEngagedLanguagesOf(module.id)) { lang ->
                (lang.deps as? LanguageDeps)?.extendedLanguages().orEmpty()
            }

        val referenced = buildList {
            addAll(directNeedsOf(module))
            addAll(generationPlanGeneratorsOf(module.id))
            when (val deps = module.deps) {
                is DevKitDeps -> {}
                is ModelModuleDeps -> addAll(deps.allDependencies())
            }
            for (language in languages) {
                add(language.id)
                (language.deps as? LanguageDeps)?.let { addAll(it.generators()) }
                runtimesOf(language.id).mapTo(this) { it.id }
            }
        }
        return referenced.filter { it in modulesById && it != module.id }.toSet()
    }

    private fun runtimeNeeds(module: LoadedModule): List<ModuleId> = buildList {
        addAll(directNeedsOf(module))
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
     * Breadth-first traversal over own modules starting from [startIds], recording missing module IDs in [external] if
     * given. Calls [neighbors] on each reached module to discover further module IDs to visit.
     */
    private fun traverse(
        startIds: Collection<ModuleId>,
        external: MutableSet<ModuleId>? = null,
        include: (LoadedModule) -> Boolean = { true },
        neighbors: (LoadedModule) -> Iterable<ModuleId>,
    ): Set<LoadedModule> {
        val visited = linkedSetOf<LoadedModule>()
        val seen = mutableSetOf<ModuleId>()
        val pending = ArrayDeque(startIds)
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!seen.add(id)) continue
            val module = modulesById[id]
            if (module == null) {
                external?.add(id)
            } else {
                if (include(module)) visited.add(module)
                pending.addAll(neighbors(module))
            }
        }
        return visited
    }

    companion object {
        /** Identifies the file, also through symbolic links. */
        private fun key(file: File): File = file.canonicalFile
    }
}
