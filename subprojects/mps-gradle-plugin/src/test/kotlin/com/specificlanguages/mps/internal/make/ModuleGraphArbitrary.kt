package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.Generator
import com.specificlanguages.mps.modelparser.Language
import com.specificlanguages.mps.modelparser.ModelLanguageImports
import com.specificlanguages.mps.modelparser.ModelModule
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleId
import com.specificlanguages.mps.modelparser.Solution
import io.kotest.property.Arb
import io.kotest.property.Shrinker
import io.kotest.property.arbitrary.arbitrary
import java.nio.file.Path
import java.util.TreeSet
import kotlin.random.Random

private const val MAX_SOLUTIONS = 5
private const val MAX_LANGUAGES = 5
private const val MAX_GENERATORS_PER_LANGUAGE = 2
private const val MAX_DEVKITS = 3
private const val EXTERNAL_SOLUTIONS = 2
private const val EXTERNAL_LANGUAGES = 2
private const val EXTERNAL_GENERATORS = 2
private const val EXTERNAL_DEVKITS = 2
private const val MAX_EDGE_COUNT = 3
private const val DENSE_GRAPH_CHANCE = 0.35
private const val SPARSE_EDGE_CHANCE = 0.25
private const val DENSE_EDGE_CHANCE = 0.55
private const val EXPLICIT_NONE_IMPORT_CHANCE = 0.15
private const val EXTENDS_SCOPE_FACTOR = 0.6
private const val CUSTOM_SCOPE_FACTOR = 0.35
private const val OVERLAP_TARGET_CHANCE = 0.35

private val CUSTOM_SCOPES = listOf("custom", "extra-scope")
private val NON_RUNTIME_SCOPES = setOf(ModuleDescriptor.SCOPE_DESIGN, ModuleDescriptor.SCOPE_GENERATE_INTO)

private val SYNTHETIC_ROOT: Path = Path.of("/synthetic-mps").toAbsolutePath().normalize()

/**
 * Generated inputs for a [ModuleGraph]: a valid set of **own modules** and their [ModelLanguageImports], together with
 * a helper to build the graph and a compact representation for Kotest counterexample reports.
 *
 * Every instance respects real MPS descriptor invariants:
 * - Each module has a unique **module ID**; external IDs are disjoint from own module IDs.
 * - A [Language] and its nested [Generator]s share the same `.mpl` descriptor file, and `language.generators()` matches
 *   the generators whose `sourceLanguage()` is that language.
 * - Every [ModelModule]'s `dependencies` is keyed by non-blank scope strings (`default`, `design`, `generate-into`,
 *   `extends`, and occasional unknown custom scopes), and the same target **module ID** may appear under multiple
 *   scopes.
 * - [DevKit]s have no declared dependencies and no models (hence no [ModelLanguageImports]).
 */
internal data class GeneratedModuleGraph(
    val modules: List<ModuleDescriptor>,
    val imports: Map<ModuleId, ModelLanguageImports>,
    val externalIds: ExternalIdPool,
) {
    fun toGraph(moduleOrder: List<ModuleDescriptor> = modules): ModuleGraph = ModuleGraph(moduleOrder, imports)

    fun moduleById(id: ModuleId): ModuleDescriptor = modules.first { it.id() == id }

    override fun toString(): String = buildString {
        append("GeneratedModuleGraph(modules=${modules.size}) {\n")
        for (module in modules) {
            val label =
                when (module) {
                    is Language -> "language"
                    is Generator -> "generator"
                    is Solution -> "solution"
                    is DevKit -> "devkit"
                }
            append("  $label ${module.id()}")
            if (module is Generator) {
                append(" [of ${module.sourceLanguage()}]")
            }
            val details = moduleDetails(module)
            if (details.isNotEmpty()) {
                append(": ")
                append(details.joinToString(", "))
            }
            append('\n')
        }
        append('}')
    }

    private fun moduleDetails(module: ModuleDescriptor): List<String> = buildList {
        when (module) {
            is ModelModule -> {
                for ((scope, targets) in module.dependencies()) {
                    addIfNotEmpty("deps[$scope]", targets)
                }
                when (module) {
                    is Language -> {
                        addIfNotEmpty("extends", module.extendedLanguages())
                        addIfNotEmpty("runtimes", module.runtimes())
                        addIfNotEmpty("generators", module.generators())
                    }
                    is Generator -> addIfNotEmpty("extTemplates", module.externalTemplateGenerators())
                    is Solution -> {}
                }
            }
            is DevKit -> {
                addIfNotEmpty("expLangs", module.exportedLanguages())
                addIfNotEmpty("expSols", module.exportedSolutions())
                addIfNotEmpty("extKits", module.extendedDevKits())
            }
        }
        imports[module.id()]?.let { modelImports ->
            addIfNotEmpty("uses", modelImports.languages())
            addIfNotEmpty("devKits", modelImports.devKits())
            addIfNotEmpty("engages", modelImports.engagedLanguages())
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
    val roots: List<ModuleDescriptor>,
) {
    override fun toString(): String = "GraphWithRoots(roots=${roots.map { it.id() }})\n$graphData"
}

/** A generated [ModuleGraph] paired with two independent root selections, for monotonicity and additivity checks. */
internal data class GraphWithTwoRootSets(
    val graphData: GeneratedModuleGraph,
    val firstRoots: List<ModuleDescriptor>,
    val secondRoots: List<ModuleDescriptor>,
) {
    override fun toString(): String =
        "GraphWithTwoRootSets(first=${firstRoots.map { it.id() }}, second=${secondRoots.map { it.id() }})\n$graphData"
}

/**
 * Kotest [Arb] generating random valid [GeneratedModuleGraph] instances covering solutions, languages (with 0–2 nested
 * generators sharing the `.mpl` file), devkits, external module IDs, scoped dependencies (`default`, `design`,
 * `generate-into`, `extends`, and occasional unknown custom scopes, including overlapping targets across scopes),
 * cycles, and [ModelLanguageImports].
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
 * Returns all declared dependencies of [module] under runtime scopes (every scope outside `design` and `generate-into`,
 * including `default`, `extends`, and unknown custom scopes).
 */
internal fun runtimeDependenciesOf(module: ModelModule): List<ModuleId> = buildList {
    for ((scope, ids) in module.dependencies()) {
        if (scope !in NON_RUNTIME_SCOPES) {
            addAll(ids)
        }
    }
}

/**
 * Direct module needs of [module] outside its `<dependencies>` entries: extended languages, a generator's source
 * language, source-language runtimes, and external template generators, a devkit's exported solutions and extended
 * devkits, and the devkits imported by [module]'s models.
 */
internal fun directNeedsOf(
    module: ModuleDescriptor,
    data: GeneratedModuleGraph,
    graph: ModuleGraph,
): List<ModuleId> = buildList {
    when (module) {
        is Language -> addAll(module.extendedLanguages())
        is Generator -> {
            val srcLang = module.sourceLanguage()
            add(srcLang)
            (graph.module(srcLang) as? Language)?.let { addAll(it.runtimes()) }
            addAll(module.externalTemplateGenerators())
        }
        is Solution -> {}
        is DevKit -> {
            addAll(module.exportedSolutions())
            addAll(module.extendedDevKits())
        }
    }
    addAll(data.imports[module.id()]?.devKits().orEmpty())
}

/** Builds a scope-keyed dependency map, omitting scopes with no targets. */
internal fun scopedDependencies(vararg entries: Pair<String, List<ModuleId>>): Map<String, List<ModuleId>> = buildMap {
    for ((scope, ids) in entries) {
        if (ids.isNotEmpty()) put(scope, ids)
    }
}

/** Returns a copy of this [ModelModule] with [targets] appended to the dependencies of [scope]. */
internal fun ModelModule.withAddedDependencies(scope: String, targets: List<ModuleId>): ModelModule {
    if (targets.isEmpty()) return this
    val updated = LinkedHashMap(dependencies())
    updated[scope] = dependencies(scope) + targets
    return withDependencies(updated)
}

/** Returns a copy of this [ModelModule] with its scoped dependencies replaced. */
internal fun ModelModule.withDependencies(dependencies: Map<String, List<ModuleId>>): ModelModule =
    when (this) {
        is Solution ->
            Solution(
                name(),
                id(),
                file(),
                dependencies.filterValues { it.isNotEmpty() },
                javaFacet(),
                testsFacet(),
                plainTextFacet(),
                documentationFacet(),
                modelRootDirectories(),
                defaultModelRootDirectories(),
                outputRoot(),
            )
        is Language -> withEdges(dependencies = dependencies)
        is Generator -> withEdges(dependencies = dependencies)
    }

/** Returns a copy of this [Language] with selected descriptor edge fields replaced. */
internal fun Language.withEdges(
    dependencies: Map<String, List<ModuleId>> = dependencies(),
    extendedLanguages: List<ModuleId> = extendedLanguages(),
    runtimes: List<ModuleId> = runtimes(),
    generators: List<ModuleId> = generators(),
): Language =
    Language(
        name(),
        id(),
        file(),
        dependencies.filterValues { it.isNotEmpty() },
        extendedLanguages,
        runtimes,
        generators,
        javaFacet(),
        testsFacet(),
        plainTextFacet(),
        documentationFacet(),
        modelRootDirectories(),
        defaultModelRootDirectories(),
        outputRoot(),
    )

/** Returns a copy of this [Generator] with selected descriptor edge fields replaced. */
internal fun Generator.withEdges(
    dependencies: Map<String, List<ModuleId>> = dependencies(),
    externalTemplateGenerators: List<ModuleId> = externalTemplateGenerators(),
): Generator =
    Generator(
        name(),
        id(),
        file(),
        sourceLanguage(),
        dependencies.filterValues { it.isNotEmpty() },
        externalTemplateGenerators,
        javaFacet(),
        testsFacet(),
        plainTextFacet(),
        documentationFacet(),
        modelRootDirectories(),
        defaultModelRootDirectories(),
        outputRoot(),
    )

/** Returns a copy of this [DevKit] with selected descriptor edge fields replaced. */
internal fun DevKit.withEdges(
    exportedLanguages: List<ModuleId> = exportedLanguages(),
    exportedSolutions: List<ModuleId> = exportedSolutions(),
    extendedDevKits: List<ModuleId> = extendedDevKits(),
): DevKit = DevKit(name(), id(), file(), exportedLanguages, exportedSolutions, extendedDevKits)

/** Creates a synthetic [Solution] with minimal facets and paths suitable for [ModuleGraph] queries. */
internal fun syntheticSolution(
    id: ModuleId,
    file: Path = syntheticSolutionFile(id),
    dependencies: Map<String, List<ModuleId>> = emptyMap(),
): Solution =
    Solution(
        id.value(),
        id,
        file,
        dependencies.filterValues { it.isNotEmpty() },
        null,
        null,
        null,
        null,
        emptyList(),
        emptyList(),
        null,
    )

/** Creates a synthetic [Language] with minimal facets and paths suitable for [ModuleGraph] queries. */
internal fun syntheticLanguage(
    id: ModuleId,
    dependencies: Map<String, List<ModuleId>> = emptyMap(),
    extendedLanguages: List<ModuleId> = emptyList(),
    runtimes: List<ModuleId> = emptyList(),
    generators: List<ModuleId> = emptyList(),
    file: Path = syntheticLanguageFile(id),
): Language =
    Language(
        id.value(),
        id,
        file,
        dependencies.filterValues { it.isNotEmpty() },
        extendedLanguages,
        runtimes,
        generators,
        null,
        null,
        null,
        null,
        emptyList(),
        emptyList(),
        null,
    )

/**
 * Creates a synthetic [Generator] with minimal facets and paths suitable for [ModuleGraph] queries. By default, shares
 * the `.mpl` descriptor file of [sourceLanguage].
 */
internal fun syntheticGenerator(
    id: ModuleId,
    sourceLanguage: ModuleId,
    file: Path = syntheticLanguageFile(sourceLanguage),
    dependencies: Map<String, List<ModuleId>> = emptyMap(),
    externalTemplateGenerators: List<ModuleId> = emptyList(),
): Generator =
    Generator(
        id.value(),
        id,
        file,
        sourceLanguage,
        dependencies.filterValues { it.isNotEmpty() },
        externalTemplateGenerators,
        null,
        null,
        null,
        null,
        emptyList(),
        emptyList(),
        null,
    )

/** Creates a synthetic [DevKit] suitable for [ModuleGraph] queries. */
internal fun syntheticDevKit(
    id: ModuleId,
    file: Path = syntheticDevKitFile(id),
    exportedLanguages: List<ModuleId> = emptyList(),
    exportedSolutions: List<ModuleId> = emptyList(),
    extendedDevKits: List<ModuleId> = emptyList(),
): DevKit = DevKit(id.value(), id, file, exportedLanguages, exportedSolutions, extendedDevKits)

internal fun syntheticSolutionFile(id: ModuleId): Path =
    SYNTHETIC_ROOT.resolve("solutions/${id.value()}/${id.value()}.msd")

internal fun syntheticLanguageFile(id: ModuleId): Path =
    SYNTHETIC_ROOT.resolve("languages/${id.value()}/${id.value()}.mpl")

internal fun syntheticDevKitFile(id: ModuleId): Path =
    SYNTHETIC_ROOT.resolve("devkits/${id.value()}/${id.value()}.devkit")

internal fun modelImports(
    languages: Collection<ModuleId> = emptyList(),
    devKits: Collection<ModuleId> = emptyList(),
    engagedLanguages: Collection<ModuleId> = emptyList(),
): ModelLanguageImports = ModelLanguageImports(TreeSet(languages), TreeSet(devKits), TreeSet(engagedLanguages))

private fun externalPool(): ExternalIdPool =
    ExternalIdPool(
        solutions = (0 until EXTERNAL_SOLUTIONS).map { ModuleId("ext-sol-$it") },
        languages = (0 until EXTERNAL_LANGUAGES).map { ModuleId("ext-lang-$it") },
        generators = (0 until EXTERNAL_GENERATORS).map { ModuleId("ext-gen-$it") },
        devKits = (0 until EXTERNAL_DEVKITS).map { ModuleId("ext-kit-$it") },
    )

private fun generateModuleGraph(random: Random): GeneratedModuleGraph {
    val external = externalPool()
    val solutionIds = (0 until random.nextInt(0, MAX_SOLUTIONS + 1)).map { ModuleId("sol-$it") }
    val languageIds = (0 until random.nextInt(0, MAX_LANGUAGES + 1)).map { ModuleId("lang-$it") }
    val devKitIds = (0 until random.nextInt(0, MAX_DEVKITS + 1)).map { ModuleId("kit-$it") }
    val generatorsByLanguage = languageIds.associateWith { langId ->
        val count = random.nextInt(0, MAX_GENERATORS_PER_LANGUAGE + 1)
        (0 until count).map { idx -> ModuleId("${langId.value()}-gen-$idx") }
    }
    val generatorIds = generatorsByLanguage.values.flatten()

    val edgeChance = if (random.nextDouble() < DENSE_GRAPH_CHANCE) DENSE_EDGE_CHANCE else SPARSE_EDGE_CHANCE
    val allDependencyTargets = solutionIds + languageIds + generatorIds + devKitIds + external.all
    val languageTargets = languageIds + external.languages
    val runtimeTargets = solutionIds + languageIds + external.solutions + external.languages
    val generatorTargets = generatorIds + external.generators
    val devKitTargets = devKitIds + external.devKits
    val solutionTargets = solutionIds + external.solutions

    val modules = mutableListOf<ModuleDescriptor>()
    val imports = linkedMapOf<ModuleId, ModelLanguageImports>()

    for (solId in solutionIds) {
        val deps =
            pickScopedDependencies(
                defaultTargets = allDependencyTargets,
                extendsTargets = allDependencyTargets,
                generateIntoTargets = null,
                edgeChance = edgeChance,
                random = random,
            )
        modules.add(syntheticSolution(solId, dependencies = deps))
        putRandomImports(imports, solId, languageTargets, devKitTargets, edgeChance, random)
    }

    for (langId in languageIds) {
        val ownGenerators = generatorsByLanguage.getValue(langId)
        val deps =
            pickScopedDependencies(
                defaultTargets = allDependencyTargets,
                extendsTargets = allDependencyTargets,
                generateIntoTargets = languageTargets,
                edgeChance = edgeChance,
                random = random,
            )
        modules.add(
            syntheticLanguage(
                id = langId,
                dependencies = deps,
                extendedLanguages = pickEdges(languageTargets, edgeChance, random),
                runtimes = pickEdges(runtimeTargets, edgeChance, random),
                generators = ownGenerators,
            )
        )
        putRandomImports(imports, langId, languageTargets, devKitTargets, edgeChance, random)

        for (genId in ownGenerators) {
            val genDeps =
                pickScopedDependencies(
                    defaultTargets = allDependencyTargets,
                    extendsTargets = generatorTargets,
                    generateIntoTargets = null,
                    edgeChance = edgeChance,
                    random = random,
                )
            modules.add(
                syntheticGenerator(
                    id = genId,
                    sourceLanguage = langId,
                    dependencies = genDeps,
                    externalTemplateGenerators = pickEdges(generatorTargets, edgeChance, random),
                )
            )
            putRandomImports(imports, genId, languageTargets, devKitTargets, edgeChance, random)
        }
    }

    for (kitId in devKitIds) {
        modules.add(
            syntheticDevKit(
                id = kitId,
                exportedLanguages = pickEdges(languageTargets, edgeChance, random),
                exportedSolutions = pickEdges(solutionTargets, edgeChance, random),
                extendedDevKits = pickEdges(devKitTargets, edgeChance, random),
            )
        )
    }

    return GeneratedModuleGraph(modules, imports, external)
}

private fun putRandomImports(
    imports: MutableMap<ModuleId, ModelLanguageImports>,
    id: ModuleId,
    languageTargets: List<ModuleId>,
    devKitTargets: List<ModuleId>,
    edgeChance: Double,
    random: Random,
) {
    val used = pickEdges(languageTargets, edgeChance, random)
    val kits = pickEdges(devKitTargets, edgeChance, random)
    val engaged = pickEdges(languageTargets, edgeChance, random)
    if (used.isNotEmpty() || kits.isNotEmpty() || engaged.isNotEmpty()) {
        imports[id] = modelImports(used, kits, engaged)
    } else if (random.nextDouble() < EXPLICIT_NONE_IMPORT_CHANCE) {
        imports[id] = ModelLanguageImports.NONE
    }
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
        ModuleDescriptor.SCOPE_DEFAULT to defaultDeps,
        ModuleDescriptor.SCOPE_DESIGN to designDeps,
        ModuleDescriptor.SCOPE_GENERATE_INTO to generateIntoDeps,
        ModuleDescriptor.SCOPE_EXTENDS to extendsDeps,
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

private fun pickRoots(modules: List<ModuleDescriptor>, random: Random): List<ModuleDescriptor> {
    if (modules.isEmpty()) return emptyList()
    val count = random.nextInt(0, modules.size + 1)
    return modules.shuffled(random).take(count)
}

private fun moduleGraphEdgeCases(): List<GeneratedModuleGraph> {
    val external = externalPool()
    val emptyGraph = GeneratedModuleGraph(emptyList(), emptyMap(), external)
    val singleSolution = GeneratedModuleGraph(listOf(syntheticSolution(ModuleId("sol-0"))), emptyMap(), external)
    val langId = ModuleId("lang-0")
    val genId = ModuleId("lang-0-gen-0")
    val selfHostingLanguage =
        GeneratedModuleGraph(
            listOf(
                syntheticLanguage(langId, extendedLanguages = listOf(langId), generators = listOf(genId)),
                syntheticGenerator(genId, sourceLanguage = langId),
            ),
            mapOf(langId to modelImports(languages = listOf(langId))),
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
                            ModuleDescriptor.SCOPE_DEFAULT to listOf(targetLangId, external.solutions.first()),
                            ModuleDescriptor.SCOPE_EXTENDS to listOf(sol0Id),
                            "custom" to listOf(sol1Id),
                            ModuleDescriptor.SCOPE_DESIGN to listOf(targetLangId, sol0Id, external.solutions.first()),
                            ModuleDescriptor.SCOPE_GENERATE_INTO to listOf(targetLangId),
                        ),
                    generators = listOf(genId),
                ),
                syntheticGenerator(
                    genId,
                    sourceLanguage = langId,
                    dependencies =
                        scopedDependencies(
                            ModuleDescriptor.SCOPE_EXTENDS to listOf(external.generators.first()),
                            ModuleDescriptor.SCOPE_DESIGN to listOf(external.generators.first()),
                        ),
                ),
                syntheticLanguage(targetLangId, runtimes = listOf(targetRtId)),
                syntheticSolution(sol0Id),
                syntheticSolution(sol1Id),
                syntheticSolution(targetRtId),
            ),
            mapOf(sol0Id to modelImports(languages = listOf(langId))),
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

/**
 * Shrinks a [GeneratedModuleGraph] while strictly preserving all MPS invariants: first drops whole top-level modules
 * (dropping a language together with its nested generators), then drops individual generators, then removes individual
 * edges and model imports.
 */
private object ModuleGraphShrinker : Shrinker<GeneratedModuleGraph> {
    override fun shrink(value: GeneratedModuleGraph): List<GeneratedModuleGraph> {
        if (value.modules.isEmpty()) return emptyList()
        val candidates = mutableListOf<GeneratedModuleGraph>()

        for (module in value.modules) {
            val removed =
                when (module) {
                    is Generator -> continue
                    is Language -> (listOf(module.id()) + module.generators()).toSet()
                    is Solution,
                    is DevKit -> setOf(module.id())
                }
            candidates.add(removeModules(value, removed))
        }
        for (module in value.modules) {
            if (module is Generator) {
                candidates.add(removeModules(value, setOf(module.id())))
            }
        }
        for (index in value.modules.indices) {
            addEdgeShrinks(value, index, candidates)
        }
        return candidates
    }

    private fun removeModules(data: GeneratedModuleGraph, removedIds: Set<ModuleId>): GeneratedModuleGraph {
        val remaining =
            data.modules.filterNot { it.id() in removedIds }.map { module -> pruneReferences(module, removedIds) }
        val remainingImports =
            data.imports
                .filterKeys { it !in removedIds }
                .mapValues { (_, imp) ->
                    modelImports(
                        imp.languages().filterNot { it in removedIds },
                        imp.devKits().filterNot { it in removedIds },
                        imp.engagedLanguages().filterNot { it in removedIds },
                    )
                }
                .filterValues { !it.isEmpty() }
        return GeneratedModuleGraph(remaining, remainingImports, data.externalIds)
    }

    private fun pruneReferences(module: ModuleDescriptor, removedIds: Set<ModuleId>): ModuleDescriptor =
        when (module) {
            is Solution -> module.withDependencies(prunedDependencies(module, removedIds))
            is Language ->
                module.withEdges(
                    dependencies = prunedDependencies(module, removedIds),
                    extendedLanguages = module.extendedLanguages().filterNot { it in removedIds },
                    runtimes = module.runtimes().filterNot { it in removedIds },
                    generators = module.generators().filterNot { it in removedIds },
                )
            is Generator ->
                module.withEdges(
                    dependencies = prunedDependencies(module, removedIds),
                    externalTemplateGenerators = module.externalTemplateGenerators().filterNot { it in removedIds },
                )
            is DevKit ->
                module.withEdges(
                    exportedLanguages = module.exportedLanguages().filterNot { it in removedIds },
                    exportedSolutions = module.exportedSolutions().filterNot { it in removedIds },
                    extendedDevKits = module.extendedDevKits().filterNot { it in removedIds },
                )
        }

    private fun prunedDependencies(module: ModelModule, removedIds: Set<ModuleId>): Map<String, List<ModuleId>> =
        module.dependencies().mapValues { (_, ids) -> ids.filterNot { it in removedIds } }

    private fun addEdgeShrinks(
        data: GeneratedModuleGraph,
        index: Int,
        out: MutableList<GeneratedModuleGraph>,
    ) {
        val module = data.modules[index]
        val variants: List<ModuleDescriptor> =
            when (module) {
                is Solution -> dependencyVariants(module)
                is Language ->
                    dependencyVariants(module) +
                        edgeVariants(module.extendedLanguages()) { module.withEdges(extendedLanguages = it) } +
                        edgeVariants(module.runtimes()) { module.withEdges(runtimes = it) }
                is Generator ->
                    dependencyVariants(module) +
                        edgeVariants(module.externalTemplateGenerators()) {
                            module.withEdges(externalTemplateGenerators = it)
                        }
                is DevKit ->
                    edgeVariants(module.exportedLanguages()) { module.withEdges(exportedLanguages = it) } +
                        edgeVariants(module.exportedSolutions()) { module.withEdges(exportedSolutions = it) } +
                        edgeVariants(module.extendedDevKits()) { module.withEdges(extendedDevKits = it) }
            }

        for (updated in variants) {
            val updatedModules = data.modules.toMutableList().apply { set(index, updated) }
            out.add(data.copy(modules = updatedModules))
        }
        addImportShrinks(data, module.id(), out)
    }

    private fun dependencyVariants(module: ModelModule): List<ModelModule> = buildList {
        val deps = module.dependencies()
        for ((scope, targets) in deps) {
            for (i in targets.indices) {
                val updated = LinkedHashMap(deps)
                updated[scope] = targets.withoutIndex(i)
                add(module.withDependencies(updated))
            }
        }
    }

    private fun edgeVariants(
        edges: List<ModuleId>,
        rebuild: (List<ModuleId>) -> ModuleDescriptor,
    ): List<ModuleDescriptor> = edges.indices.map { i -> rebuild(edges.withoutIndex(i)) }

    private fun addImportShrinks(
        data: GeneratedModuleGraph,
        moduleId: ModuleId,
        out: MutableList<GeneratedModuleGraph>,
    ) {
        val imp = data.imports[moduleId] ?: return
        if (imp.isEmpty()) {
            out.add(data.copy(imports = data.imports - moduleId))
            return
        }
        fun emitImports(updated: ModelLanguageImports) {
            val updatedMap = data.imports.toMutableMap()
            if (updated.isEmpty()) updatedMap.remove(moduleId) else updatedMap[moduleId] = updated
            out.add(data.copy(imports = updatedMap))
        }

        for (lang in imp.languages()) {
            emitImports(modelImports(imp.languages() - lang, imp.devKits(), imp.engagedLanguages()))
        }
        for (kit in imp.devKits()) {
            emitImports(modelImports(imp.languages(), imp.devKits() - kit, imp.engagedLanguages()))
        }
        for (eng in imp.engagedLanguages()) {
            emitImports(modelImports(imp.languages(), imp.devKits(), imp.engagedLanguages() - eng))
        }
    }
}

private object GraphWithRootsShrinker : Shrinker<GraphWithRoots> {
    override fun shrink(value: GraphWithRoots): List<GraphWithRoots> = buildList {
        for (i in value.roots.indices) {
            add(value.copy(roots = value.roots.withoutIndex(i)))
        }
        for (shrunkData in ModuleGraphShrinker.shrink(value.graphData)) {
            val byId = shrunkData.modules.associateBy { it.id() }
            add(GraphWithRoots(shrunkData, value.roots.mapNotNull { byId[it.id()] }))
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
            val byId = shrunkData.modules.associateBy { it.id() }
            add(
                GraphWithTwoRootSets(
                    shrunkData,
                    value.firstRoots.mapNotNull { byId[it.id()] },
                    value.secondRoots.mapNotNull { byId[it.id()] },
                )
            )
        }
    }
}

private fun ModelLanguageImports.isEmpty(): Boolean =
    languages().isEmpty() && devKits().isEmpty() && engagedLanguages().isEmpty()

private fun <T> List<T>.withoutIndex(index: Int): List<T> = filterIndexed { i, _ -> i != index }

/** Languages used (directly or through transitively extended own devkits) or engaged by [moduleId]. */
internal fun usedAndEngagedLanguagesOf(moduleId: ModuleId, data: GeneratedModuleGraph): Set<ModuleId> {
    val imp = data.imports[moduleId] ?: return emptySet()
    val modulesById = data.modules.associateBy { it.id() }
    val result = linkedSetOf<ModuleId>()
    result.addAll(imp.languages())
    val seenKits = mutableSetOf<ModuleId>()
    val pendingKits = ArrayDeque(imp.devKits())
    while (pendingKits.isNotEmpty()) {
        val kit = modulesById[pendingKits.removeFirst()]
        if (kit is DevKit && seenKits.add(kit.id())) {
            result.addAll(kit.exportedLanguages())
            pendingKits.addAll(kit.extendedDevKits())
        }
    }
    result.addAll(imp.engagedLanguages())
    return result
}

/** Language IDs reachable from [start] through `extendedLanguages` (including [start] and external endpoints). */
internal fun extendedLanguageChainOf(start: ModuleId, graph: ModuleGraph): Set<ModuleId> =
    traverseLanguageChain(start, graph) { it.extendedLanguages() }

/** Language IDs reachable from [start] through `extendedLanguages` and `generate-into` dependencies. */
internal fun languageRuntimeChainOf(start: ModuleId, graph: ModuleGraph): Set<ModuleId> =
    traverseLanguageChain(start, graph) {
        it.extendedLanguages() + it.dependencies(ModuleDescriptor.SCOPE_GENERATE_INTO)
    }

private fun traverseLanguageChain(
    start: ModuleId,
    graph: ModuleGraph,
    nextIds: (Language) -> List<ModuleId>,
): Set<ModuleId> {
    val visited = linkedSetOf<ModuleId>()
    val pending = ArrayDeque(listOf(start))
    while (pending.isNotEmpty()) {
        val id = pending.removeFirst()
        if (visited.add(id)) {
            (graph.module(id) as? Language)?.let { pending.addAll(nextIds(it)) }
        }
    }
    return visited
}

/** Languages and generators actively invoked when generating [roots]. */
internal fun activeLanguagesAndGeneratorsOf(
    roots: Collection<ModuleDescriptor>,
    data: GeneratedModuleGraph,
    graph: ModuleGraph,
): Set<ModuleId> {
    val visited = linkedSetOf<ModuleId>()
    val pending = ArrayDeque(roots.flatMap { usedAndEngagedLanguagesOf(it.id(), data) })
    while (pending.isNotEmpty()) {
        val id = pending.removeFirst()
        if (visited.add(id)) {
            when (val module = graph.module(id)) {
                is Generator -> {
                    pending.addAll(usedAndEngagedLanguagesOf(module.id(), data))
                    pending.addAll(module.externalTemplateGenerators())
                }
                is Language -> {
                    pending.addAll(module.extendedLanguages())
                    pending.addAll(module.generators())
                }
                is Solution,
                is DevKit,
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
    val language: Language,
    val runtime: Solution,
    val generator: Generator,
    val dependentSolution: Solution,
)

/** Augments [data] with a fresh unreferenced language that depends on, extends, and uses modules of [data]. */
internal fun withFreshLanguageFixture(data: GeneratedModuleGraph): FreshLanguageFixture {
    val langId = ModuleId("fresh-top-lang")
    val rtId = ModuleId("fresh-top-lang-rt")
    val genId = ModuleId("fresh-top-lang-gen")
    val depUserId = ModuleId("fresh-top-lang-dep-user")
    val ownLangs = data.modules.filterIsInstance<Language>().map { it.id() }

    val language =
        syntheticLanguage(
            id = langId,
            dependencies = scopedDependencies(ModuleDescriptor.SCOPE_DEFAULT to data.modules.take(2).map { it.id() }),
            extendedLanguages = ownLangs.take(2),
            runtimes = listOf(rtId),
            generators = listOf(genId),
        )
    val runtime = syntheticSolution(rtId)
    val generator = syntheticGenerator(genId, sourceLanguage = langId)
    val dependentSolution =
        syntheticSolution(
            depUserId,
            dependencies = scopedDependencies(ModuleDescriptor.SCOPE_DEFAULT to listOf(langId)),
        )
    val graph =
        ModuleGraph(
            data.modules + listOf(language, runtime, generator, dependentSolution),
            data.imports + (langId to modelImports(languages = ownLangs.take(2))),
        )
    return FreshLanguageFixture(graph, language, runtime, generator, dependentSolution)
}
