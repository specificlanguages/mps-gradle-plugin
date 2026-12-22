package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.GenerationPlanDeps
import com.specificlanguages.mps.deps.GeneratorDeps
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ModelModuleDeps
import com.specificlanguages.mps.deps.ModuleDeps
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.deps.SolutionDeps
import io.kotest.property.Arb
import io.kotest.property.Shrinker
import io.kotest.property.arbitrary.arbitrary
import java.nio.file.Path
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

private const val MAX_SOLUTIONS = 5
private const val MAX_LANGUAGES = 5
private const val MAX_GENERATORS_PER_LANGUAGE = 2
private const val MAX_DEVKITS = 3
private const val TWO_PROJECT_MAX_SOLUTIONS = 3
private const val TWO_PROJECT_MAX_LANGUAGES = 3
private const val TWO_PROJECT_MAX_DEVKITS = 2
private const val THREE_PROJECT_MAX_SOLUTIONS = 2
private const val THREE_PROJECT_MAX_LANGUAGES = 2
private const val THREE_PROJECT_MAX_DEVKITS = 2
private const val EXTERNAL_SOLUTIONS = 2
private const val EXTERNAL_LANGUAGES = 2
private const val EXTERNAL_GENERATORS = 2
private const val EXTERNAL_DEVKITS = 2
private const val MAX_EDGE_COUNT = 3
private const val DENSE_GRAPH_CHANCE = 0.35
private const val SPARSE_EDGE_CHANCE = 0.25
private const val DENSE_EDGE_CHANCE = 0.55
private const val GENPLAN_CHANCE = 0.25
private const val EXTENDS_SCOPE_FACTOR = 0.6
private const val CUSTOM_SCOPE_FACTOR = 0.35
private const val OVERLAP_TARGET_CHANCE = 0.35
private const val STRICT_LAYER_CHANCE = 0.5
private const val THREE_TIERS = 3

private val TWO_TIER_PREFIXES = listOf("a-", "b-")
private val THREE_TIER_PREFIXES = listOf("a-", "b-", "c-")

private val CUSTOM_SCOPES = listOf("custom", "extra-scope")
private val NON_RUNTIME_SCOPES = setOf(ModuleDeps.SCOPE_DESIGN, ModuleDeps.SCOPE_GENERATE_INTO)

private val SYNTHETIC_ROOT: Path = Path.of("/synthetic-mps").toAbsolutePath().normalize()

/**
 * Generated inputs for a [ModuleGraph]: a valid set of **own modules** ([LoadedModule]s carrying their model imports
 * and optional devkit generation plans), together with a helper to build the graph and a compact representation for
 * Kotest counterexample reports.
 *
 * Every instance respects real MPS descriptor invariants:
 * - Each module has a unique **module ID**; external IDs are disjoint from own module IDs.
 * - A [LanguageDeps] and its nested [GeneratorDeps] share the same `.mpl` descriptor file, and `language.generators()`
 *   matches the generators whose `sourceLanguage()` is that language.
 * - Every [ModelModuleDeps]'s `dependencies` is keyed by non-blank scope strings (`default`, `design`, `generate-into`,
 *   `extends`, and occasional unknown custom scopes), and the same target **module ID** may appear under multiple
 *   scopes.
 * - [DevKitDeps] have no declared dependencies and no models, and may optionally carry a [GenerationPlanDeps].
 */
internal data class GeneratedModuleGraph(
    val modules: List<LoadedModule>,
    val externalIds: ExternalIdPool,
) {
    fun toGraph(moduleOrder: List<LoadedModule> = modules): ModuleGraph = ModuleGraph(moduleOrder)

    fun moduleById(id: ModuleId): LoadedModule = modules.first { it.id == id }

    override fun toString(): String = buildString {
        append("GeneratedModuleGraph(modules=${modules.size}) {\n")
        for (module in modules) {
            val deps = module.deps
            val label = deps.kind()
            append("  $label ${module.id}")
            if (deps is GeneratorDeps) {
                append(" [of ${deps.sourceLanguage()}]")
            }
            val details = moduleDetails(deps)
            if (details.isNotEmpty()) {
                append(": ")
                append(details.joinToString(", "))
            }
            append('\n')
        }
        append('}')
    }

    private fun moduleDetails(deps: ModuleDeps): List<String> = buildList {
        when (deps) {
            is ModelModuleDeps -> {
                for ((scope, targets) in deps.dependencies()) {
                    addIfNotEmpty("deps[$scope]", targets)
                }
                when (deps) {
                    is LanguageDeps -> {
                        addIfNotEmpty("extends", deps.extendedLanguages())
                        addIfNotEmpty("runtimes", deps.runtimes())
                        addIfNotEmpty("generators", deps.generators())
                    }
                    is GeneratorDeps -> addIfNotEmpty("extTemplates", deps.externalTemplateGenerators())
                    is SolutionDeps -> {}
                }
                addIfNotEmpty("uses", deps.usedLanguages())
                addIfNotEmpty("devKits", deps.importedDevKits())
                addIfNotEmpty("engages", deps.engagedLanguages())
            }
            is DevKitDeps -> {
                addIfNotEmpty("expLangs", deps.exportedLanguages())
                addIfNotEmpty("expSols", deps.exportedSolutions())
                addIfNotEmpty("extKits", deps.extendedDevKits())
                deps.generationPlan()?.let { plan ->
                    addIfNotEmpty("planMods", plan.planModules())
                    addIfNotEmpty("planLangs", plan.requiredLanguages())
                    addIfNotEmpty("planGens", plan.requiredGenerators())
                }
            }
        }
    }

    private fun MutableList<String>.addIfNotEmpty(label: String, items: Collection<*>) {
        if (items.isNotEmpty()) add("$label=$items")
    }
}

/** Pool of **external module** IDs that are guaranteed not to be own modules of the generated graph. */
internal data class ExternalIdPool(
    val solutions: List<ModuleId>,
    val languages: List<ModuleId>,
    val generators: List<ModuleId>,
    val devKits: List<ModuleId>,
) {
    val all: List<ModuleId>
        get() = solutions + languages + generators + devKits
}

/** A generated [ModuleGraph] paired with a selection of root own modules. */
internal data class GraphWithRoots(
    val graphData: GeneratedModuleGraph,
    val roots: List<LoadedModule>,
) {
    override fun toString(): String = "GraphWithRoots(roots=${roots.map { it.id }})\n$graphData"
}

/** A generated [ModuleGraph] paired with two independent root selections, for monotonicity and additivity checks. */
internal data class GraphWithTwoRootSets(
    val graphData: GeneratedModuleGraph,
    val firstRoots: List<LoadedModule>,
    val secondRoots: List<LoadedModule>,
) {
    override fun toString(): String =
        "GraphWithTwoRootSets(first=${firstRoots.map { it.id }}, second=${secondRoots.map { it.id }})\n$graphData"
}

/**
 * A generated combined [ModuleGraph] whose **own modules** are partitioned into ordered **Gradle projects** (`tier 0` =
 * most upstream, `tierCount - 1` = most downstream) with no references from upstream tiers into downstream tiers,
 * paired with root modules in the downstream tier (`tierCount - 1`).
 *
 * Each [LanguageDeps] and its nested [GeneratorDeps] share a `.mpl` descriptor file and therefore always belong to the
 * same tier.
 */
internal data class PartitionedModuleGraph(
    val graphData: GeneratedModuleGraph,
    val tiers: Map<ModuleId, Int>,
    val tierCount: Int,
    val roots: List<LoadedModule>,
) {
    fun combinedGraph(): ModuleGraph = graphData.toGraph()

    fun tierIds(tier: Int): Set<ModuleId> = tiers.filterValues { it == tier }.keys

    fun tierModules(tier: Int): List<LoadedModule> = graphData.modules.filter { tiers.getValue(it.id) == tier }

    fun tierGraph(tier: Int): ModuleGraph = ModuleGraph(tierModules(tier))

    fun subGraphUpTo(maxTier: Int): ModuleGraph {
        val ids = tiers.filterValues { it <= maxTier }.keys
        return ModuleGraph(graphData.modules.filter { it.id in ids })
    }

    override fun toString(): String = buildString {
        append("PartitionedModuleGraph(tierCount=$tierCount, roots=${roots.map { it.id }}) {\n")
        for (tier in 0 until tierCount) {
            append("  tier[$tier]=${tierModules(tier).map { it.id }}\n")
        }
        append("}\n")
        append(graphData)
    }
}

/**
 * Kotest [Arb] generating random valid [GeneratedModuleGraph] instances covering solutions, languages (with 0–2 nested
 * generators sharing the `.mpl` file), devkits (including optional generation plans), external module IDs, scoped
 * dependencies (`default`, `design`, `generate-into`, `extends`, and occasional unknown custom scopes, including
 * overlapping targets across scopes), cycles, and model imports.
 */
internal fun arbModuleGraph(): Arb<GeneratedModuleGraph> =
    arbitrary(edgecases = moduleGraphEdgeCases(), shrinker = ModuleGraphShrinker) { rs ->
        generateModuleGraph(rs.random)
    }

/** Kotest [Arb] generating a random [GeneratedModuleGraph] together with a (possibly empty) subset of own roots. */
internal fun arbGraphWithRoots(): Arb<GraphWithRoots> =
    arbitrary(edgecases = graphWithRootsEdgeCases(), shrinker = GraphWithRootsShrinker) { rs ->
        val data = generateModuleGraph(rs.random)
        GraphWithRoots(data, pickRoots(data.modules, rs.random))
    }

/** Kotest [Arb] generating a random [GeneratedModuleGraph] together with two independent subsets of own roots. */
internal fun arbGraphWithTwoRootSets(): Arb<GraphWithTwoRootSets> =
    arbitrary(edgecases = graphWithTwoRootSetsEdgeCases(), shrinker = GraphWithTwoRootSetsShrinker) { rs ->
        val data = generateModuleGraph(rs.random)
        GraphWithTwoRootSets(data, pickRoots(data.modules, rs.random), pickRoots(data.modules, rs.random))
    }

/**
 * Kotest [Arb] generating a random [PartitionedModuleGraph] split into upstream **Gradle project** `A` (tier 0) and
 * downstream **Gradle project** `B` (tier 1), with roots in `B`. When [solutionBoundaryOnly] is true, cross-project
 * references from `B` into `A` target only solutions (while `A` itself still contains all module kinds).
 */
internal fun arbTwoProjectSplit(solutionBoundaryOnly: Boolean = false): Arb<PartitionedModuleGraph> =
    arbitrary(edgecases = twoProjectEdgeCases(solutionBoundaryOnly), shrinker = PartitionedModuleGraphShrinker) { rs ->
        generatePartitionedGraph(
            random = rs.random,
            prefixes = TWO_TIER_PREFIXES,
            maxSolutions = TWO_PROJECT_MAX_SOLUTIONS,
            maxLanguages = TWO_PROJECT_MAX_LANGUAGES,
            maxDevKits = TWO_PROJECT_MAX_DEVKITS,
            solutionBoundaryOnly = solutionBoundaryOnly,
            strictLayerChance = 0.0,
        )
    }

/**
 * Kotest [Arb] generating a random 3-project chain [PartitionedModuleGraph] (`C` -> `B` -> `A`, tiers `2 -> 1 -> 0`)
 * with roots in `C`, mixing strictly layered chains (`C` referencing only `B` and `C`) and direct chains (`C` also
 * referencing `A`).
 */
internal fun arbThreeProjectChain(): Arb<PartitionedModuleGraph> =
    arbitrary(edgecases = threeProjectEdgeCases(), shrinker = PartitionedModuleGraphShrinker) { rs ->
        generatePartitionedGraph(
            random = rs.random,
            prefixes = THREE_TIER_PREFIXES,
            maxSolutions = THREE_PROJECT_MAX_SOLUTIONS,
            maxLanguages = THREE_PROJECT_MAX_LANGUAGES,
            maxDevKits = THREE_PROJECT_MAX_DEVKITS,
            solutionBoundaryOnly = false,
            strictLayerChance = STRICT_LAYER_CHANCE,
        )
    }

/**
 * Returns all declared dependencies of [module] under runtime scopes (every scope outside `design` and `generate-into`,
 * including `default`, `extends`, and unknown custom scopes).
 */
internal fun runtimeDependenciesOf(module: ModelModuleDeps): List<ModuleId> = buildList {
    for ((scope, ids) in module.dependencies()) {
        if (scope !in NON_RUNTIME_SCOPES) {
            addAll(ids)
        }
    }
}

/**
 * Direct module needs of [module] outside its `<dependencies>` entries: extended languages, a generator's source
 * language, source-language runtimes, and external template generators, a devkit's exported solutions and extended
 * devkits, the devkits imported directly by [module]'s models, and the plan-owning modules of generation plans on those
 * directly imported own devkits.
 */
internal fun directNeedsOf(
    module: LoadedModule,
    graph: ModuleGraph,
): List<ModuleId> = buildList {
    when (val deps = module.deps) {
        is LanguageDeps -> addAll(deps.extendedLanguages())
        is GeneratorDeps -> {
            val srcLang = deps.sourceLanguage()
            add(srcLang)
            (graph.module(srcLang)?.deps as? LanguageDeps)?.let { addAll(it.runtimes()) }
            addAll(deps.externalTemplateGenerators())
        }
        is SolutionDeps -> {}
        is DevKitDeps -> {
            addAll(deps.exportedSolutions())
            addAll(deps.extendedDevKits())
        }
    }
    if (module.deps is ModelModuleDeps) {
        for (dkId in module.deps.importedDevKits()) {
            add(dkId)
            (graph.module(dkId)?.deps as? DevKitDeps)?.generationPlan()?.let { addAll(it.planModules()) }
        }
    }
}

/** Builds a scope-keyed dependency map, omitting scopes with no targets. */
internal fun scopedDependencies(vararg entries: Pair<String, List<ModuleId>>): Map<String, List<ModuleId>> = buildMap {
    for ((scope, ids) in entries) {
        if (ids.isNotEmpty()) put(scope, ids)
    }
}

/** Returns a copy of this [LoadedModule] with [targets] appended to the dependencies of [scope]. */
internal fun LoadedModule.withAddedDependencies(scope: String, targets: List<ModuleId>): LoadedModule {
    val deps = this.deps as? ModelModuleDeps
    if (targets.isEmpty() || deps == null) return this
    val updated = LinkedHashMap(deps.dependencies())
    updated[scope] = deps.dependencies(scope) + targets
    return withDependencies(updated)
}

/** Returns a copy of this [LoadedModule] with its scoped dependencies replaced. */
internal fun LoadedModule.withDependencies(dependencies: Map<String, List<ModuleId>>): LoadedModule =
    when (val d = deps) {
        is SolutionDeps ->
            copy(
                deps =
                    SolutionDeps(
                        d.name(),
                        d.id(),
                        d.made(),
                        d.sources(),
                        d.outputRoot(),
                        d.outputs(),
                        dependencies.filterValues { it.isNotEmpty() },
                        d.usedLanguages(),
                        d.importedDevKits(),
                        d.engagedLanguages(),
                        d.buildProjects(),
                    )
            )
        is LanguageDeps -> withLanguageEdges(dependencies = dependencies)
        is GeneratorDeps -> withGeneratorEdges(dependencies = dependencies)
        is DevKitDeps -> this
    }

/** Returns a copy of this [LoadedModule] with its model imports replaced. */
internal fun LoadedModule.withImports(
    usedLanguages: List<ModuleId> = (deps as? ModelModuleDeps)?.usedLanguages().orEmpty(),
    importedDevKits: List<ModuleId> = (deps as? ModelModuleDeps)?.importedDevKits().orEmpty(),
    engagedLanguages: List<ModuleId> = (deps as? ModelModuleDeps)?.engagedLanguages().orEmpty(),
): LoadedModule =
    when (val d = deps) {
        is SolutionDeps ->
            copy(
                deps =
                    SolutionDeps(
                        d.name(),
                        d.id(),
                        d.made(),
                        d.sources(),
                        d.outputRoot(),
                        d.outputs(),
                        d.dependencies(),
                        usedLanguages,
                        importedDevKits,
                        engagedLanguages,
                        d.buildProjects(),
                    )
            )
        is LanguageDeps ->
            copy(
                deps =
                    LanguageDeps(
                        d.name(),
                        d.id(),
                        d.made(),
                        d.sources(),
                        d.outputRoot(),
                        d.outputs(),
                        d.dependencies(),
                        usedLanguages,
                        importedDevKits,
                        engagedLanguages,
                        d.extendedLanguages(),
                        d.runtimes(),
                        d.generators(),
                    )
            )
        is GeneratorDeps ->
            copy(
                deps =
                    GeneratorDeps(
                        d.name(),
                        d.id(),
                        d.sourceLanguage(),
                        d.made(),
                        d.sources(),
                        d.outputRoot(),
                        d.outputs(),
                        d.dependencies(),
                        usedLanguages,
                        importedDevKits,
                        engagedLanguages,
                        d.externalTemplateGenerators(),
                    )
            )
        is DevKitDeps -> this
    }

/** Returns a copy of this language [LoadedModule] with selected edge fields replaced. */
internal fun LoadedModule.withLanguageEdges(
    dependencies: Map<String, List<ModuleId>> = (deps as LanguageDeps).dependencies(),
    extendedLanguages: List<ModuleId> = (deps as LanguageDeps).extendedLanguages(),
    runtimes: List<ModuleId> = (deps as LanguageDeps).runtimes(),
    generators: List<ModuleId> = (deps as LanguageDeps).generators(),
): LoadedModule {
    val d = deps as LanguageDeps
    return copy(
        deps =
            LanguageDeps(
                d.name(),
                d.id(),
                d.made(),
                d.sources(),
                d.outputRoot(),
                d.outputs(),
                dependencies.filterValues { it.isNotEmpty() },
                d.usedLanguages(),
                d.importedDevKits(),
                d.engagedLanguages(),
                extendedLanguages,
                runtimes,
                generators,
            )
    )
}

/** Returns a copy of this generator [LoadedModule] with selected edge fields replaced. */
internal fun LoadedModule.withGeneratorEdges(
    dependencies: Map<String, List<ModuleId>> = (deps as GeneratorDeps).dependencies(),
    externalTemplateGenerators: List<ModuleId> = (deps as GeneratorDeps).externalTemplateGenerators(),
): LoadedModule {
    val d = deps as GeneratorDeps
    return copy(
        deps =
            GeneratorDeps(
                d.name(),
                d.id(),
                d.sourceLanguage(),
                d.made(),
                d.sources(),
                d.outputRoot(),
                d.outputs(),
                dependencies.filterValues { it.isNotEmpty() },
                d.usedLanguages(),
                d.importedDevKits(),
                d.engagedLanguages(),
                externalTemplateGenerators,
            )
    )
}

/** Returns a copy of this devkit [LoadedModule] with selected edge fields replaced. */
internal fun LoadedModule.withDevKitEdges(
    exportedLanguages: List<ModuleId> = (deps as DevKitDeps).exportedLanguages(),
    exportedSolutions: List<ModuleId> = (deps as DevKitDeps).exportedSolutions(),
    extendedDevKits: List<ModuleId> = (deps as DevKitDeps).extendedDevKits(),
    generationPlan: GenerationPlanDeps? = (deps as DevKitDeps).generationPlan(),
): LoadedModule {
    val d = deps as DevKitDeps
    return copy(
        deps = DevKitDeps(d.name(), d.id(), exportedLanguages, exportedSolutions, extendedDevKits, generationPlan)
    )
}

/** Creates a synthetic solution [LoadedModule] with minimal paths suitable for [ModuleGraph] queries. */
internal fun syntheticSolution(
    id: ModuleId,
    file: Path = syntheticSolutionFile(id),
    dependencies: Map<String, List<ModuleId>> = emptyMap(),
    usedLanguages: List<ModuleId> = emptyList(),
    importedDevKits: List<ModuleId> = emptyList(),
    engagedLanguages: List<ModuleId> = emptyList(),
): LoadedModule =
    LoadedModule(
        file,
        SolutionDeps(
            id.value(),
            id,
            true,
            emptyList(),
            null,
            emptyList(),
            dependencies.filterValues { it.isNotEmpty() },
            usedLanguages,
            importedDevKits,
            engagedLanguages,
            emptyList(),
        ),
    )

/** Creates a synthetic language [LoadedModule] with minimal paths suitable for [ModuleGraph] queries. */
internal fun syntheticLanguage(
    id: ModuleId,
    dependencies: Map<String, List<ModuleId>> = emptyMap(),
    extendedLanguages: List<ModuleId> = emptyList(),
    runtimes: List<ModuleId> = emptyList(),
    generators: List<ModuleId> = emptyList(),
    file: Path = syntheticLanguageFile(id),
    usedLanguages: List<ModuleId> = emptyList(),
    importedDevKits: List<ModuleId> = emptyList(),
    engagedLanguages: List<ModuleId> = emptyList(),
): LoadedModule =
    LoadedModule(
        file,
        LanguageDeps(
            id.value(),
            id,
            true,
            emptyList(),
            null,
            emptyList(),
            dependencies.filterValues { it.isNotEmpty() },
            usedLanguages,
            importedDevKits,
            engagedLanguages,
            extendedLanguages,
            runtimes,
            generators,
        ),
    )

/**
 * Creates a synthetic generator [LoadedModule] with minimal paths suitable for [ModuleGraph] queries. By default,
 * shares the `.mpl` descriptor file of [sourceLanguage].
 */
internal fun syntheticGenerator(
    id: ModuleId,
    sourceLanguage: ModuleId,
    file: Path = syntheticLanguageFile(sourceLanguage),
    dependencies: Map<String, List<ModuleId>> = emptyMap(),
    externalTemplateGenerators: List<ModuleId> = emptyList(),
    usedLanguages: List<ModuleId> = emptyList(),
    importedDevKits: List<ModuleId> = emptyList(),
    engagedLanguages: List<ModuleId> = emptyList(),
): LoadedModule =
    LoadedModule(
        file,
        GeneratorDeps(
            id.value(),
            id,
            sourceLanguage,
            true,
            emptyList(),
            null,
            emptyList(),
            dependencies.filterValues { it.isNotEmpty() },
            usedLanguages,
            importedDevKits,
            engagedLanguages,
            externalTemplateGenerators,
        ),
    )

/** Creates a synthetic devkit [LoadedModule] suitable for [ModuleGraph] queries. */
internal fun syntheticDevKit(
    id: ModuleId,
    file: Path = syntheticDevKitFile(id),
    exportedLanguages: List<ModuleId> = emptyList(),
    exportedSolutions: List<ModuleId> = emptyList(),
    extendedDevKits: List<ModuleId> = emptyList(),
    generationPlan: GenerationPlanDeps? = null,
): LoadedModule =
    LoadedModule(
        file,
        DevKitDeps(id.value(), id, exportedLanguages, exportedSolutions, extendedDevKits, generationPlan),
    )

internal fun syntheticSolutionFile(id: ModuleId): Path =
    SYNTHETIC_ROOT.resolve("solutions/${id.value()}/${id.value()}.msd")

internal fun syntheticLanguageFile(id: ModuleId): Path =
    SYNTHETIC_ROOT.resolve("languages/${id.value()}/${id.value()}.mpl")

internal fun syntheticDevKitFile(id: ModuleId): Path =
    SYNTHETIC_ROOT.resolve("devkits/${id.value()}/${id.value()}.devkit")

private fun externalPool(): ExternalIdPool =
    ExternalIdPool(
        solutions = (0 until EXTERNAL_SOLUTIONS).map { ModuleId("ext-sol-$it") },
        languages = (0 until EXTERNAL_LANGUAGES).map { ModuleId("ext-lang-$it") },
        generators = (0 until EXTERNAL_GENERATORS).map { ModuleId("ext-gen-$it") },
        devKits = (0 until EXTERNAL_DEVKITS).map { ModuleId("ext-kit-$it") },
    )

private class TierIds(
    val solutions: List<ModuleId>,
    val languages: List<ModuleId>,
    val devKits: List<ModuleId>,
    val generatorsByLanguage: Map<ModuleId, List<ModuleId>>,
) {
    val generators: List<ModuleId> = generatorsByLanguage.values.flatten()
    val all: List<ModuleId> = solutions + languages + generators + devKits
}

private class TargetPools(
    val allDependencies: List<ModuleId>,
    val languages: List<ModuleId>,
    val runtimes: List<ModuleId>,
    val generators: List<ModuleId>,
    val devKits: List<ModuleId>,
    val solutions: List<ModuleId>,
)

private fun allocateTierIds(
    prefix: String,
    maxSolutions: Int,
    maxLanguages: Int,
    maxDevKits: Int,
    random: Random,
): TierIds {
    val solutionIds = (0 until random.nextInt(0, maxSolutions + 1)).map { ModuleId("${prefix}sol-$it") }
    val languageIds = (0 until random.nextInt(0, maxLanguages + 1)).map { ModuleId("${prefix}lang-$it") }
    val devKitIds = (0 until random.nextInt(0, maxDevKits + 1)).map { ModuleId("${prefix}kit-$it") }
    val generatorsByLanguage = languageIds.associateWith { langId ->
        val count = random.nextInt(0, MAX_GENERATORS_PER_LANGUAGE + 1)
        (0 until count).map { idx -> ModuleId("${langId.value()}-gen-$idx") }
    }
    return TierIds(solutionIds, languageIds, devKitIds, generatorsByLanguage)
}

private fun targetPoolsForTier(
    own: TierIds,
    upstream: List<TierIds>,
    external: ExternalIdPool,
    solutionBoundaryOnly: Boolean,
): TargetPools {
    val upstreamAll = if (solutionBoundaryOnly) upstream.flatMap { it.solutions } else upstream.flatMap { it.all }
    val upstreamLangs = if (solutionBoundaryOnly) emptyList() else upstream.flatMap { it.languages }
    val upstreamSols = upstream.flatMap { it.solutions }
    val upstreamGens = if (solutionBoundaryOnly) emptyList() else upstream.flatMap { it.generators }
    val upstreamKits = if (solutionBoundaryOnly) emptyList() else upstream.flatMap { it.devKits }
    return TargetPools(
        allDependencies = own.all + upstreamAll + external.all,
        languages = own.languages + upstreamLangs + external.languages,
        runtimes =
            own.solutions + own.languages + upstreamSols + upstreamLangs + external.solutions + external.languages,
        generators = own.generators + upstreamGens + external.generators,
        devKits = own.devKits + upstreamKits + external.devKits,
        solutions = own.solutions + upstreamSols + external.solutions,
    )
}

private fun appendTierModules(
    ids: TierIds,
    pools: TargetPools,
    edgeChance: Double,
    random: Random,
    modules: MutableList<LoadedModule>,
) {
    for (solId in ids.solutions) {
        val deps =
            pickScopedDependencies(
                defaultTargets = pools.allDependencies,
                extendsTargets = pools.allDependencies,
                generateIntoTargets = null,
                edgeChance = edgeChance,
                random = random,
            )
        modules.add(
            syntheticSolution(
                solId,
                dependencies = deps,
                usedLanguages = pickEdges(pools.languages, edgeChance, random),
                importedDevKits = pickEdges(pools.devKits, edgeChance, random),
                engagedLanguages = pickEdges(pools.languages, edgeChance, random),
            )
        )
    }

    for (langId in ids.languages) {
        val ownGenerators = ids.generatorsByLanguage.getValue(langId)
        val deps =
            pickScopedDependencies(
                defaultTargets = pools.allDependencies,
                extendsTargets = pools.allDependencies,
                generateIntoTargets = pools.languages,
                edgeChance = edgeChance,
                random = random,
            )
        modules.add(
            syntheticLanguage(
                id = langId,
                dependencies = deps,
                extendedLanguages = pickEdges(pools.languages, edgeChance, random),
                runtimes = pickEdges(pools.runtimes, edgeChance, random),
                generators = ownGenerators,
                usedLanguages = pickEdges(pools.languages, edgeChance, random),
                importedDevKits = pickEdges(pools.devKits, edgeChance, random),
                engagedLanguages = pickEdges(pools.languages, edgeChance, random),
            )
        )

        for (genId in ownGenerators) {
            val genDeps =
                pickScopedDependencies(
                    defaultTargets = pools.allDependencies,
                    extendsTargets = pools.generators,
                    generateIntoTargets = null,
                    edgeChance = edgeChance,
                    random = random,
                )
            modules.add(
                syntheticGenerator(
                    id = genId,
                    sourceLanguage = langId,
                    dependencies = genDeps,
                    externalTemplateGenerators = pickEdges(pools.generators, edgeChance, random),
                    usedLanguages = pickEdges(pools.languages, edgeChance, random),
                    importedDevKits = pickEdges(pools.devKits, edgeChance, random),
                    engagedLanguages = pickEdges(pools.languages, edgeChance, random),
                )
            )
        }
    }

    for (kitId in ids.devKits) {
        val generationPlan =
            if (random.nextDouble() < GENPLAN_CHANCE) {
                val planModules = pickEdges(pools.solutions, edgeChance, random)
                val reqLangs = pickEdges(pools.languages, edgeChance, random)
                val reqGens = pickEdges(pools.generators, edgeChance, random)
                if (planModules.isNotEmpty() || reqLangs.isNotEmpty() || reqGens.isNotEmpty()) {
                    GenerationPlanDeps(planModules, reqLangs, reqGens)
                } else {
                    null
                }
            } else {
                null
            }
        modules.add(
            syntheticDevKit(
                id = kitId,
                exportedLanguages = pickEdges(pools.languages, edgeChance, random),
                exportedSolutions = pickEdges(pools.solutions, edgeChance, random),
                extendedDevKits = pickEdges(pools.devKits, edgeChance, random),
                generationPlan = generationPlan,
            )
        )
    }
}

private fun generateModuleGraph(random: Random): GeneratedModuleGraph {
    val external = externalPool()
    val ids = allocateTierIds("", MAX_SOLUTIONS, MAX_LANGUAGES, MAX_DEVKITS, random)
    val pools = targetPoolsForTier(ids, emptyList(), external, solutionBoundaryOnly = false)
    val edgeChance = if (random.nextDouble() < DENSE_GRAPH_CHANCE) DENSE_EDGE_CHANCE else SPARSE_EDGE_CHANCE
    val modules = mutableListOf<LoadedModule>()
    appendTierModules(ids, pools, edgeChance, random, modules)
    return GeneratedModuleGraph(modules, external)
}

private fun generatePartitionedGraph(
    random: Random,
    prefixes: List<String>,
    maxSolutions: Int,
    maxLanguages: Int,
    maxDevKits: Int,
    solutionBoundaryOnly: Boolean,
    strictLayerChance: Double,
): PartitionedModuleGraph {
    val external = externalPool()
    val tierIds = prefixes.map { allocateTierIds(it, maxSolutions, maxLanguages, maxDevKits, random) }
    val edgeChance = if (random.nextDouble() < DENSE_GRAPH_CHANCE) DENSE_EDGE_CHANCE else SPARSE_EDGE_CHANCE
    val modules = mutableListOf<LoadedModule>()
    val tiers = linkedMapOf<ModuleId, Int>()

    for (tier in prefixes.indices) {
        val ids = tierIds[tier]
        ids.all.forEach { tiers[it] = tier }
        val upstreamTiers =
            if (prefixes.size == THREE_TIERS && tier == 2 && random.nextDouble() < strictLayerChance) {
                listOf(tierIds[1])
            } else {
                tierIds.subList(0, tier)
            }
        val pools = targetPoolsForTier(ids, upstreamTiers, external, solutionBoundaryOnly)
        appendTierModules(ids, pools, edgeChance, random, modules)
    }

    val graphData = GeneratedModuleGraph(modules, external)
    val downstreamTier = prefixes.lastIndex
    val downstreamModules = modules.filter { tiers.getValue(it.id) == downstreamTier }
    return PartitionedModuleGraph(graphData, tiers, prefixes.size, pickRoots(downstreamModules, random))
}

private fun pickEdges(candidates: List<ModuleId>, chance: Double, random: Random): List<ModuleId> {
    if (candidates.isEmpty() || random.nextDouble() >= chance) return emptyList()
    val count = random.nextInt(1, minOf(MAX_EDGE_COUNT, candidates.size) + 1)
    return candidates.shuffled(random).take(count)
}

private fun pickScopedDependencies(
    defaultTargets: List<ModuleId>,
    extendsTargets: List<ModuleId>,
    generateIntoTargets: List<ModuleId>?,
    edgeChance: Double,
    random: Random,
): Map<String, List<ModuleId>> {
    val defaultDeps = pickEdges(defaultTargets, edgeChance, random)
    val extendsDeps = pickEdges(extendsTargets, edgeChance * EXTENDS_SCOPE_FACTOR, random)
    val customScope = CUSTOM_SCOPES[random.nextInt(CUSTOM_SCOPES.size)]
    val customDeps = pickEdges(defaultTargets, edgeChance * CUSTOM_SCOPE_FACTOR, random)
    val runtimeTargets = (defaultDeps + extendsDeps + customDeps).distinct()

    val designDeps = pickWithOptionalOverlap(defaultTargets, runtimeTargets, edgeChance, random)
    val generateIntoDeps =
        if (generateIntoTargets != null) {
            pickWithOptionalOverlap(generateIntoTargets, runtimeTargets, edgeChance, random)
        } else {
            emptyList()
        }

    return scopedDependencies(
        ModuleDeps.SCOPE_DEFAULT to defaultDeps,
        ModuleDeps.SCOPE_DESIGN to designDeps,
        ModuleDeps.SCOPE_GENERATE_INTO to generateIntoDeps,
        ModuleDeps.SCOPE_EXTEND to extendsDeps,
        customScope to customDeps,
    )
}

private fun pickWithOptionalOverlap(
    candidates: List<ModuleId>,
    existingRuntimeTargets: List<ModuleId>,
    chance: Double,
    random: Random,
): List<ModuleId> {
    val picked = pickEdges(candidates, chance, random)
    val candidateSet = candidates.toSet()
    val overlapPool = existingRuntimeTargets.filter { it in candidateSet && it !in picked }
    if (overlapPool.isNotEmpty() && random.nextDouble() < OVERLAP_TARGET_CHANCE) {
        return picked + overlapPool[random.nextInt(overlapPool.size)]
    }
    return picked
}

private fun pickRoots(modules: List<LoadedModule>, random: Random): List<LoadedModule> {
    if (modules.isEmpty()) return emptyList()
    val count = random.nextInt(0, modules.size + 1)
    return modules.shuffled(random).take(count)
}

private fun moduleGraphEdgeCases(): List<GeneratedModuleGraph> {
    val external = externalPool()
    val emptyGraph = GeneratedModuleGraph(emptyList(), external)
    val singleSolution = GeneratedModuleGraph(listOf(syntheticSolution(ModuleId("sol-0"))), external)
    val langId = ModuleId("lang-0")
    val genId = ModuleId("lang-0-gen-0")
    val selfHostingLanguage =
        GeneratedModuleGraph(
            listOf(
                syntheticLanguage(
                    langId,
                    extendedLanguages = listOf(langId),
                    generators = listOf(genId),
                    usedLanguages = listOf(langId),
                ),
                syntheticGenerator(genId, sourceLanguage = langId),
            ),
            external,
        )
    val targetLangId = ModuleId("lang-1")
    val sol0Id = ModuleId("sol-0")
    val sol1Id = ModuleId("sol-1")
    val targetRtId = ModuleId("sol-2")
    val overlappingScopes =
        GeneratedModuleGraph(
            listOf(
                syntheticLanguage(
                    langId,
                    dependencies =
                        scopedDependencies(
                            ModuleDeps.SCOPE_DEFAULT to listOf(targetLangId, external.solutions.first()),
                            ModuleDeps.SCOPE_EXTEND to listOf(sol0Id),
                            "custom" to listOf(sol1Id),
                            ModuleDeps.SCOPE_DESIGN to listOf(targetLangId, sol0Id, external.solutions.first()),
                            ModuleDeps.SCOPE_GENERATE_INTO to listOf(targetLangId),
                        ),
                    generators = listOf(genId),
                ),
                syntheticGenerator(
                    genId,
                    sourceLanguage = langId,
                    dependencies =
                        scopedDependencies(
                            ModuleDeps.SCOPE_EXTEND to listOf(external.generators.first()),
                            ModuleDeps.SCOPE_DESIGN to listOf(external.generators.first()),
                        ),
                ),
                syntheticLanguage(targetLangId, runtimes = listOf(targetRtId)),
                syntheticSolution(sol0Id, usedLanguages = listOf(langId)),
                syntheticSolution(sol1Id),
                syntheticSolution(targetRtId),
            ),
            external,
        )
    return listOf(emptyGraph, singleSolution, selfHostingLanguage, overlappingScopes)
}

private fun graphWithRootsEdgeCases(): List<GraphWithRoots> =
    moduleGraphEdgeCases().flatMap { data ->
        if (data.modules.isEmpty()) listOf(GraphWithRoots(data, emptyList()))
        else listOf(GraphWithRoots(data, emptyList()), GraphWithRoots(data, listOf(data.modules.first())))
    }

private fun graphWithTwoRootSetsEdgeCases(): List<GraphWithTwoRootSets> =
    moduleGraphEdgeCases().map { data ->
        val first = data.modules.take(1)
        val second = data.modules.drop(1).take(1)
        GraphWithTwoRootSets(data, first, second)
    }

private fun partitionedGraph(
    external: ExternalIdPool,
    tierModules: List<List<LoadedModule>>,
    roots: List<LoadedModule>,
): PartitionedModuleGraph {
    val tiers = buildMap {
        tierModules.forEachIndexed { tier, modules -> modules.forEach { put(it.id, tier) } }
    }
    return PartitionedModuleGraph(
        GeneratedModuleGraph(tierModules.flatten(), external),
        tiers,
        tierModules.size,
        roots,
    )
}

private fun twoProjectEdgeCases(solutionBoundaryOnly: Boolean): List<PartitionedModuleGraph> {
    val external = externalPool()
    val empty = partitionedGraph(external, listOf(emptyList(), emptyList()), emptyList())
    val bOnlyRoot = syntheticSolution(ModuleId("b-sol-0"))
    val emptyUpstream = partitionedGraph(external, listOf(emptyList(), listOf(bOnlyRoot)), listOf(bOnlyRoot))
    val aOnlySol = syntheticSolution(ModuleId("a-sol-0"))
    val emptyDownstream = partitionedGraph(external, listOf(listOf(aOnlySol), emptyList()), emptyList())

    val aLangId = ModuleId("a-lang-0")
    val aLangGenId = ModuleId("a-lang-0-gen-0")
    val aSol1 =
        syntheticSolution(
            ModuleId("a-sol-1"),
            dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to listOf(external.solutions.first())),
        )
    val aSol2 = syntheticSolution(ModuleId("a-sol-2"))
    val aSolRt = syntheticSolution(ModuleId("a-sol-rt"))
    val aSolDesign = syntheticSolution(ModuleId("a-sol-design"))
    val aKit =
        syntheticDevKit(
            ModuleId("a-kit-0"),
            exportedLanguages = listOf(aLangId),
            exportedSolutions = listOf(aSol2.id),
        )
    val aLang = syntheticLanguage(aLangId, runtimes = listOf(aSolRt.id), generators = listOf(aLangGenId))
    val aLangGen = syntheticGenerator(aLangGenId, sourceLanguage = aLangId)
    val aSol0 =
        syntheticSolution(
            ModuleId("a-sol-0"),
            dependencies =
                scopedDependencies(
                    ModuleDeps.SCOPE_DEFAULT to listOf(aSol1.id),
                    ModuleDeps.SCOPE_DESIGN to listOf(aSolDesign.id),
                ),
            usedLanguages = listOf(external.languages.first()),
            importedDevKits = listOf(aKit.id),
        )
    val bLangId = ModuleId("b-lang-0")
    val bLangGenId = ModuleId("b-lang-0-gen-0")
    val bLang = syntheticLanguage(bLangId, generators = listOf(bLangGenId))
    val bLangGen =
        syntheticGenerator(
            bLangGenId,
            sourceLanguage = bLangId,
            dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to listOf(aSol0.id)),
        )
    val bSol0 =
        syntheticSolution(
            ModuleId("b-sol-0"),
            dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to listOf(aSol0.id)),
            usedLanguages = listOf(bLangId),
        )
    val solutionBoundary =
        partitionedGraph(
            external,
            listOf(
                listOf(aLang, aLangGen, aKit, aSol0, aSol1, aSol2, aSolRt, aSolDesign),
                listOf(bLang, bLangGen, bSol0),
            ),
            listOf(bSol0),
        )
    val baseCases = listOf(empty, emptyUpstream, emptyDownstream, solutionBoundary)
    if (solutionBoundaryOnly) return baseCases

    val aBaseRt = syntheticSolution(ModuleId("a-sol-base-rt"))
    val aBaseLang = syntheticLanguage(ModuleId("a-lang-base"), runtimes = listOf(aBaseRt.id))
    val aTargetRt = syntheticSolution(ModuleId("a-sol-target-rt"))
    val aTargetLang = syntheticLanguage(ModuleId("a-lang-target"), runtimes = listOf(aTargetRt.id))
    val aTmplRt = syntheticSolution(ModuleId("a-sol-tmpl-rt"))
    val aTmplBase = syntheticLanguage(ModuleId("a-lang-tmpl-base"), runtimes = listOf(aTmplRt.id))
    val aTmplLang =
        syntheticLanguage(
            ModuleId("a-lang-tmpl"),
            extendedLanguages = listOf(aTmplBase.id),
            generators = listOf(ModuleId("a-lang-tmpl-gen-0")),
        )
    val aTmplGen = syntheticGenerator(ModuleId("a-lang-tmpl-gen-0"), sourceLanguage = aTmplLang.id)
    val aRichLangId = ModuleId("a-lang-rich")
    val aRichGenId = ModuleId("a-lang-rich-gen-0")
    val aRichLang =
        syntheticLanguage(
            aRichLangId,
            dependencies = scopedDependencies(ModuleDeps.SCOPE_GENERATE_INTO to listOf(aTargetLang.id)),
            extendedLanguages = listOf(aBaseLang.id),
            runtimes = listOf(aSolRt.id),
            generators = listOf(aRichGenId),
        )
    val aRichGen =
        syntheticGenerator(aRichGenId, sourceLanguage = aRichLangId, externalTemplateGenerators = listOf(aTmplGen.id))
    val bGenIntoLang =
        syntheticLanguage(
            ModuleId("b-lang-into"),
            dependencies = scopedDependencies(ModuleDeps.SCOPE_GENERATE_INTO to listOf(aTargetLang.id)),
        )
    val bRichSol =
        syntheticSolution(
            ModuleId("b-sol-rich"),
            usedLanguages = listOf(aRichLangId),
            engagedLanguages = listOf(bGenIntoLang.id),
        )
    val languageBoundary =
        partitionedGraph(
            external,
            listOf(
                listOf(
                    aBaseRt,
                    aBaseLang,
                    aTargetRt,
                    aTargetLang,
                    aTmplRt,
                    aTmplBase,
                    aTmplLang,
                    aTmplGen,
                    aSolRt,
                    aRichLang,
                    aRichGen,
                ),
                listOf(bGenIntoLang, bRichSol),
            ),
            listOf(bRichSol),
        )
    val bKit = syntheticDevKit(ModuleId("b-kit-0"), extendedDevKits = listOf(aKit.id))
    val bKitUser = syntheticSolution(ModuleId("b-sol-kit"), importedDevKits = listOf(bKit.id))
    val devKitBoundary =
        partitionedGraph(
            external,
            listOf(listOf(aLang, aLangGen, aSolRt, aSol1, aSol2, aKit), listOf(bKit, bKitUser)),
            listOf(bKitUser),
        )
    val bRuntimeLangUser =
        syntheticSolution(
            ModuleId("b-sol-rt-lang"),
            dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to listOf(aLangId)),
        )
    val runtimeOnlyLanguageBoundary =
        partitionedGraph(
            external,
            listOf(listOf(aLang, aLangGen, aSolRt), listOf(bRuntimeLangUser)),
            listOf(bRuntimeLangUser),
        )
    return baseCases + listOf(languageBoundary, devKitBoundary, runtimeOnlyLanguageBoundary)
}

private fun threeProjectEdgeCases(): List<PartitionedModuleGraph> {
    val external = externalPool()
    val empty = partitionedGraph(external, listOf(emptyList(), emptyList(), emptyList()), emptyList())
    val aSol =
        syntheticSolution(
            ModuleId("a-sol-0"),
            dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to listOf(external.solutions.first())),
        )
    val bSol =
        syntheticSolution(
            ModuleId("b-sol-0"),
            dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to listOf(aSol.id)),
        )
    val cSol =
        syntheticSolution(
            ModuleId("c-sol-0"),
            dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to listOf(bSol.id)),
        )
    val strictSolutionChain = partitionedGraph(external, listOf(listOf(aSol), listOf(bSol), listOf(cSol)), listOf(cSol))

    val aTargetRt = syntheticSolution(ModuleId("a-sol-target-rt"))
    val aTarget = syntheticLanguage(ModuleId("a-lang-target"), runtimes = listOf(aTargetRt.id))
    val aLangRt = syntheticSolution(ModuleId("a-sol-rt"))
    val aLang =
        syntheticLanguage(
            ModuleId("a-lang-0"),
            runtimes = listOf(aLangRt.id),
            generators = listOf(ModuleId("a-lang-0-gen-0")),
        )
    val aLangGen = syntheticGenerator(ModuleId("a-lang-0-gen-0"), sourceLanguage = aLang.id)
    val aTmplRt = syntheticSolution(ModuleId("a-sol-tmpl-rt"))
    val aTmpl =
        syntheticLanguage(
            ModuleId("a-lang-tmpl"),
            runtimes = listOf(aTmplRt.id),
            generators = listOf(ModuleId("a-lang-tmpl-gen-0")),
        )
    val aTmplGen = syntheticGenerator(ModuleId("a-lang-tmpl-gen-0"), sourceLanguage = aTmpl.id)
    val aKit =
        syntheticDevKit(
            ModuleId("a-kit-0"),
            exportedLanguages = listOf(aLang.id),
            exportedSolutions = listOf(aSol.id),
        )

    val bKit = syntheticDevKit(ModuleId("b-kit-0"), extendedDevKits = listOf(aKit.id))
    val bLangId = ModuleId("b-lang-0")
    val bLangGenId = ModuleId("b-lang-0-gen-0")
    val bLang =
        syntheticLanguage(
            bLangId,
            dependencies = scopedDependencies(ModuleDeps.SCOPE_GENERATE_INTO to listOf(aTarget.id)),
            generators = listOf(bLangGenId),
        )
    val bLangGen =
        syntheticGenerator(
            bLangGenId,
            sourceLanguage = bLangId,
            externalTemplateGenerators = listOf(aTmplGen.id),
            importedDevKits = listOf(bKit.id),
        )
    val cUser =
        syntheticSolution(
            ModuleId("c-sol-user"),
            usedLanguages = listOf(bLangId),
            importedDevKits = listOf(bKit.id),
        )
    val strictLanguageChain =
        partitionedGraph(
            external,
            listOf(
                listOf(aSol, aTargetRt, aTarget, aLangRt, aLang, aLangGen, aTmplRt, aTmpl, aTmplGen, aKit),
                listOf(bKit, bLang, bLangGen),
                listOf(cUser),
            ),
            listOf(cUser),
        )
    return listOf(empty, strictSolutionChain, strictLanguageChain)
}

/**
 * Shrinks a [GeneratedModuleGraph] while strictly preserving all MPS invariants: first drops whole top-level modules
 * (dropping a language together with its nested generators), then drops individual generators, then removes individual
 * edges, model imports, and devkit generation-plan entries.
 */
private object ModuleGraphShrinker : Shrinker<GeneratedModuleGraph> {
    override fun shrink(value: GeneratedModuleGraph): List<GeneratedModuleGraph> {
        if (value.modules.isEmpty()) return emptyList()
        val candidates = mutableListOf<GeneratedModuleGraph>()

        for (module in value.modules) {
            val removed =
                when (val deps = module.deps) {
                    is GeneratorDeps -> continue
                    is LanguageDeps -> (listOf(module.id) + deps.generators()).toSet()
                    is SolutionDeps,
                    is DevKitDeps -> setOf(module.id)
                }
            candidates.add(removeModules(value, removed))
        }
        for (module in value.modules) {
            if (module.deps is GeneratorDeps) {
                candidates.add(removeModules(value, setOf(module.id)))
            }
        }
        for (index in value.modules.indices) {
            addEdgeShrinks(value, index, candidates)
        }
        return candidates
    }

    private fun removeModules(data: GeneratedModuleGraph, removedIds: Set<ModuleId>): GeneratedModuleGraph {
        val remaining =
            data.modules.filterNot { it.id in removedIds }.map { module -> pruneReferences(module, removedIds) }
        return GeneratedModuleGraph(remaining, data.externalIds)
    }

    private fun pruneReferences(module: LoadedModule, removedIds: Set<ModuleId>): LoadedModule =
        when (val deps = module.deps) {
            is SolutionDeps ->
                module
                    .withDependencies(prunedDependencies(deps, removedIds))
                    .withImports(
                        usedLanguages = deps.usedLanguages().filterNot { it in removedIds },
                        importedDevKits = deps.importedDevKits().filterNot { it in removedIds },
                        engagedLanguages = deps.engagedLanguages().filterNot { it in removedIds },
                    )
            is LanguageDeps ->
                module
                    .withLanguageEdges(
                        dependencies = prunedDependencies(deps, removedIds),
                        extendedLanguages = deps.extendedLanguages().filterNot { it in removedIds },
                        runtimes = deps.runtimes().filterNot { it in removedIds },
                        generators = deps.generators().filterNot { it in removedIds },
                    )
                    .withImports(
                        usedLanguages = deps.usedLanguages().filterNot { it in removedIds },
                        importedDevKits = deps.importedDevKits().filterNot { it in removedIds },
                        engagedLanguages = deps.engagedLanguages().filterNot { it in removedIds },
                    )
            is GeneratorDeps ->
                module
                    .withGeneratorEdges(
                        dependencies = prunedDependencies(deps, removedIds),
                        externalTemplateGenerators = deps.externalTemplateGenerators().filterNot { it in removedIds },
                    )
                    .withImports(
                        usedLanguages = deps.usedLanguages().filterNot { it in removedIds },
                        importedDevKits = deps.importedDevKits().filterNot { it in removedIds },
                        engagedLanguages = deps.engagedLanguages().filterNot { it in removedIds },
                    )
            is DevKitDeps -> {
                val prunedPlan =
                    deps.generationPlan()?.let { plan ->
                        val pm = plan.planModules().filterNot { it in removedIds }
                        val rl = plan.requiredLanguages().filterNot { it in removedIds }
                        val rg = plan.requiredGenerators().filterNot { it in removedIds }
                        if (pm.isEmpty() && rl.isEmpty() && rg.isEmpty()) null else GenerationPlanDeps(pm, rl, rg)
                    }
                module.withDevKitEdges(
                    exportedLanguages = deps.exportedLanguages().filterNot { it in removedIds },
                    exportedSolutions = deps.exportedSolutions().filterNot { it in removedIds },
                    extendedDevKits = deps.extendedDevKits().filterNot { it in removedIds },
                    generationPlan = prunedPlan,
                )
            }
        }

    private fun prunedDependencies(module: ModelModuleDeps, removedIds: Set<ModuleId>): Map<String, List<ModuleId>> =
        module.dependencies().mapValues { (_, ids) -> ids.filterNot { it in removedIds } }

    private fun addEdgeShrinks(
        data: GeneratedModuleGraph,
        index: Int,
        out: MutableList<GeneratedModuleGraph>,
    ) {
        val module = data.modules[index]
        val variants: List<LoadedModule> =
            when (val deps = module.deps) {
                is SolutionDeps -> dependencyVariants(module, deps) + importVariants(module, deps)
                is LanguageDeps ->
                    dependencyVariants(module, deps) +
                        importVariants(module, deps) +
                        edgeVariants(deps.extendedLanguages()) { module.withLanguageEdges(extendedLanguages = it) } +
                        edgeVariants(deps.runtimes()) { module.withLanguageEdges(runtimes = it) }
                is GeneratorDeps ->
                    dependencyVariants(module, deps) +
                        importVariants(module, deps) +
                        edgeVariants(deps.externalTemplateGenerators()) {
                            module.withGeneratorEdges(externalTemplateGenerators = it)
                        }
                is DevKitDeps ->
                    edgeVariants(deps.exportedLanguages()) { module.withDevKitEdges(exportedLanguages = it) } +
                        edgeVariants(deps.exportedSolutions()) { module.withDevKitEdges(exportedSolutions = it) } +
                        edgeVariants(deps.extendedDevKits()) { module.withDevKitEdges(extendedDevKits = it) } +
                        generationPlanVariants(module, deps)
            }

        for (updated in variants) {
            val updatedModules = data.modules.toMutableList().apply { set(index, updated) }
            out.add(data.copy(modules = updatedModules))
        }
    }

    private fun dependencyVariants(module: LoadedModule, deps: ModelModuleDeps): List<LoadedModule> = buildList {
        val depMap = deps.dependencies()
        for ((scope, targets) in depMap) {
            for (i in targets.indices) {
                val updated = LinkedHashMap(depMap)
                updated[scope] = targets.withoutIndex(i)
                add(module.withDependencies(updated))
            }
        }
    }

    private fun importVariants(module: LoadedModule, deps: ModelModuleDeps): List<LoadedModule> =
        edgeVariants(deps.usedLanguages()) { module.withImports(usedLanguages = it) } +
            edgeVariants(deps.importedDevKits()) { module.withImports(importedDevKits = it) } +
            edgeVariants(deps.engagedLanguages()) { module.withImports(engagedLanguages = it) }

    private fun generationPlanVariants(module: LoadedModule, deps: DevKitDeps): List<LoadedModule> {
        val plan = deps.generationPlan() ?: return emptyList()
        return buildList {
            add(module.withDevKitEdges(generationPlan = null))
            for (i in plan.planModules().indices) {
                add(
                    module.withDevKitEdges(
                        generationPlan =
                            GenerationPlanDeps(
                                plan.planModules().withoutIndex(i),
                                plan.requiredLanguages(),
                                plan.requiredGenerators(),
                            )
                    )
                )
            }
            for (i in plan.requiredLanguages().indices) {
                add(
                    module.withDevKitEdges(
                        generationPlan =
                            GenerationPlanDeps(
                                plan.planModules(),
                                plan.requiredLanguages().withoutIndex(i),
                                plan.requiredGenerators(),
                            )
                    )
                )
            }
            for (i in plan.requiredGenerators().indices) {
                add(
                    module.withDevKitEdges(
                        generationPlan =
                            GenerationPlanDeps(
                                plan.planModules(),
                                plan.requiredLanguages(),
                                plan.requiredGenerators().withoutIndex(i),
                            )
                    )
                )
            }
        }
    }

    private fun edgeVariants(
        edges: List<ModuleId>,
        rebuild: (List<ModuleId>) -> LoadedModule,
    ): List<LoadedModule> = edges.indices.map { i -> rebuild(edges.withoutIndex(i)) }
}

private object GraphWithRootsShrinker : Shrinker<GraphWithRoots> {
    override fun shrink(value: GraphWithRoots): List<GraphWithRoots> = buildList {
        for (i in value.roots.indices) {
            add(value.copy(roots = value.roots.withoutIndex(i)))
        }
        for (shrunkData in ModuleGraphShrinker.shrink(value.graphData)) {
            val byId = shrunkData.modules.associateBy { it.id }
            add(GraphWithRoots(shrunkData, value.roots.mapNotNull { byId[it.id] }))
        }
    }
}

private object GraphWithTwoRootSetsShrinker : Shrinker<GraphWithTwoRootSets> {
    override fun shrink(value: GraphWithTwoRootSets): List<GraphWithTwoRootSets> = buildList {
        for (i in value.firstRoots.indices) {
            add(value.copy(firstRoots = value.firstRoots.withoutIndex(i)))
        }
        for (i in value.secondRoots.indices) {
            add(value.copy(secondRoots = value.secondRoots.withoutIndex(i)))
        }
        for (shrunkData in ModuleGraphShrinker.shrink(value.graphData)) {
            val byId = shrunkData.modules.associateBy { it.id }
            add(
                GraphWithTwoRootSets(
                    shrunkData,
                    value.firstRoots.mapNotNull { byId[it.id] },
                    value.secondRoots.mapNotNull { byId[it.id] },
                )
            )
        }
    }
}

private object PartitionedModuleGraphShrinker : Shrinker<PartitionedModuleGraph> {
    override fun shrink(value: PartitionedModuleGraph): List<PartitionedModuleGraph> = buildList {
        for (i in value.roots.indices) {
            add(value.copy(roots = value.roots.withoutIndex(i)))
        }
        for (shrunkData in ModuleGraphShrinker.shrink(value.graphData)) {
            val byId = shrunkData.modules.associateBy { it.id }
            add(
                PartitionedModuleGraph(
                    graphData = shrunkData,
                    tiers = value.tiers.filterKeys { it in byId },
                    tierCount = value.tierCount,
                    roots = value.roots.mapNotNull { byId[it.id] },
                )
            )
        }
    }
}

private fun <T> List<T>.withoutIndex(index: Int): List<T> = filterIndexed { i, _ -> i != index }

/**
 * Languages used (directly or through transitively extended own devkits), engaged, or required via generation plans of
 * directly imported own devkits by [module].
 */
internal fun usedAndEngagedLanguagesOf(module: LoadedModule, data: GeneratedModuleGraph): Set<ModuleId> {
    val deps = module.deps as? ModelModuleDeps ?: return emptySet()
    val modulesById = data.modules.associateBy { it.id }
    val result = linkedSetOf<ModuleId>()
    result.addAll(deps.usedLanguages())
    val seenKits = mutableSetOf<ModuleId>()
    val pendingKits = ArrayDeque(deps.importedDevKits())
    while (pendingKits.isNotEmpty()) {
        val kit = modulesById[pendingKits.removeFirst()]?.deps
        if (kit is DevKitDeps && seenKits.add(kit.id())) {
            result.addAll(kit.exportedLanguages())
            pendingKits.addAll(kit.extendedDevKits())
        }
    }
    for (dkId in deps.importedDevKits()) {
        val kit = modulesById[dkId]?.deps as? DevKitDeps ?: continue
        kit.generationPlan()?.let { result.addAll(it.requiredLanguages()) }
    }
    result.addAll(deps.engagedLanguages())
    return result
}

/** Generators directly required by generation plans of directly imported own devkits of [module]. */
internal fun generationPlanGeneratorsOf(module: LoadedModule, data: GeneratedModuleGraph): Set<ModuleId> {
    val deps = module.deps as? ModelModuleDeps ?: return emptySet()
    val modulesById = data.modules.associateBy { it.id }
    val result = linkedSetOf<ModuleId>()
    for (dkId in deps.importedDevKits()) {
        val kit = modulesById[dkId]?.deps as? DevKitDeps ?: continue
        kit.generationPlan()?.let { result.addAll(it.requiredGenerators()) }
    }
    return result
}

/** Language IDs reachable from [start] through `extendedLanguages` (including [start] and external endpoints). */
internal fun extendedLanguageChainOf(start: ModuleId, graph: ModuleGraph): Set<ModuleId> =
    traverseLanguageChain(start, graph) { it.extendedLanguages() }

/** Language IDs reachable from [start] through `extendedLanguages` and `generate-into` dependencies. */
internal fun languageRuntimeChainOf(start: ModuleId, graph: ModuleGraph): Set<ModuleId> =
    traverseLanguageChain(start, graph) {
        it.extendedLanguages() + it.dependencies(ModuleDeps.SCOPE_GENERATE_INTO)
    }

/** Verifies that no **own module** ID of [graph] appears in `[closure].external`. */
internal fun assertExternalIdsPure(graph: ModuleGraph, closure: ModuleClosure, label: String) {
    for (externalId in closure.external) {
        assertTrue(graph.module(externalId) == null, "Own module $externalId must not appear in $label.external")
    }
}

/**
 * Verifies that `[closure].modules` contains no duplicates, is sorted by `(file, id)`, and has `files` matching the
 * distinct descriptor files of `modules` in order.
 */
internal fun assertClosureSortedAndUnique(closure: ModuleClosure, label: String) {
    assertEquals(closure.modules.toSet().size, closure.modules.size, "$label must not contain duplicate modules")
    assertEquals(
        closure.modules.sortedWith(compareBy({ it.file }, { it.id })),
        closure.modules,
        "$label modules must be sorted by (file, id)",
    )
    assertEquals(
        closure.modules.map { it.file.toFile() }.distinct(),
        closure.files,
        "$label files must match distinct descriptor files in order",
    )
}

/**
 * Augments [data] by adding fresh own and external `design`-scoped dependencies (`fresh-design-own`,
 * `fresh-design-ext`) to every [ModelModuleDeps].
 */
internal fun withAddedDesignDependencies(data: GeneratedModuleGraph): Pair<GeneratedModuleGraph, ModuleId> {
    val freshDesignOwnId = ModuleId("fresh-design-own")
    val freshDesignOwn = syntheticSolution(freshDesignOwnId)
    val newDesign = listOf(freshDesignOwnId, ModuleId("fresh-design-ext"))
    val perturbed =
        data.copy(
            modules =
                data.modules.map { module ->
                    when (module.deps) {
                        is DevKitDeps -> module
                        is ModelModuleDeps -> module.withAddedDependencies(ModuleDeps.SCOPE_DESIGN, newDesign)
                    }
                } + freshDesignOwn
        )
    return perturbed to freshDesignOwnId
}

/**
 * Verifies that every runtime of [langId] (including languages reached through `extendedLanguages` and `generate-into`
 * dependencies) is covered by [assertCovered], and that any missing language along that chain is recorded in
 * [externalIds].
 */
internal fun assertLanguageRuntimesCovered(
    langId: ModuleId,
    graph: ModuleGraph,
    externalIds: Set<ModuleId>,
    assertCovered: (ModuleId, String) -> Unit,
    reasonContext: String,
) {
    for (chainId in languageRuntimeChainOf(langId, graph)) {
        when (val language = graph.module(chainId)?.deps) {
            null ->
                assertTrue(
                    chainId in externalIds,
                    "External language $chainId $reasonContext must be in external",
                )
            is LanguageDeps ->
                for (rt in language.runtimes()) {
                    assertCovered(rt, "runtime of language $chainId $reasonContext")
                }
            is GeneratorDeps,
            is SolutionDeps,
            is DevKitDeps -> {}
        }
    }
}

private fun traverseLanguageChain(
    start: ModuleId,
    graph: ModuleGraph,
    nextIds: (LanguageDeps) -> List<ModuleId>,
): Set<ModuleId> {
    val visited = linkedSetOf<ModuleId>()
    val pending = ArrayDeque(listOf(start))
    while (pending.isNotEmpty()) {
        val id = pending.removeFirst()
        if (visited.add(id)) {
            (graph.module(id)?.deps as? LanguageDeps)?.let { pending.addAll(nextIds(it)) }
        }
    }
    return visited
}

/** Languages and generators actively invoked when generating [roots]. */
internal fun activeLanguagesAndGeneratorsOf(
    roots: Collection<LoadedModule>,
    data: GeneratedModuleGraph,
    graph: ModuleGraph,
): Set<ModuleId> {
    val visited = linkedSetOf<ModuleId>()
    val pending =
        ArrayDeque(roots.flatMap { usedAndEngagedLanguagesOf(it, data) + generationPlanGeneratorsOf(it, data) })
    while (pending.isNotEmpty()) {
        val id = pending.removeFirst()
        if (visited.add(id)) {
            val module = graph.module(id)
            when (val deps = module?.deps) {
                is GeneratorDeps -> {
                    pending.addAll(usedAndEngagedLanguagesOf(module, data))
                    pending.addAll(generationPlanGeneratorsOf(module, data))
                    pending.addAll(deps.externalTemplateGenerators())
                }
                is LanguageDeps -> {
                    pending.addAll(deps.extendedLanguages())
                    pending.addAll(deps.generators())
                }
                is SolutionDeps,
                is DevKitDeps,
                null -> {}
            }
        }
    }
    return visited
}

/**
 * A fresh unreferenced language attached to a generated graph, paired with its own runtime solution, nested generator
 * (sharing the `.mpl` file), and a solution that depends on the language without using or engaging it.
 */
internal class FreshLanguageFixture(
    val graph: ModuleGraph,
    val language: LoadedModule,
    val runtime: LoadedModule,
    val generator: LoadedModule,
    val dependentSolution: LoadedModule,
)

/** Augments [data] with a fresh unreferenced language that depends on, extends, and uses modules of [data]. */
internal fun withFreshLanguageFixture(data: GeneratedModuleGraph): FreshLanguageFixture {
    val langId = ModuleId("fresh-top-lang")
    val rtId = ModuleId("fresh-top-lang-rt")
    val genId = ModuleId("fresh-top-lang-gen")
    val depUserId = ModuleId("fresh-top-lang-dep-user")
    val ownLangs = data.modules.filter { it.deps is LanguageDeps }.map { it.id }

    val language =
        syntheticLanguage(
            id = langId,
            dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to data.modules.take(2).map { it.id }),
            extendedLanguages = ownLangs.take(2),
            runtimes = listOf(rtId),
            generators = listOf(genId),
            usedLanguages = ownLangs.take(2),
        )
    val runtime = syntheticSolution(rtId)
    val generator = syntheticGenerator(genId, sourceLanguage = langId)
    val dependentSolution =
        syntheticSolution(
            depUserId,
            dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to listOf(langId)),
        )
    val graph = ModuleGraph(data.modules + listOf(language, runtime, generator, dependentSolution))
    return FreshLanguageFixture(graph, language, runtime, generator, dependentSolution)
}
