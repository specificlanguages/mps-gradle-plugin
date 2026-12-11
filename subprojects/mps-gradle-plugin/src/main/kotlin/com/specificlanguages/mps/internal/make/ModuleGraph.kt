package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.ModelLanguages
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleDescriptors
import java.io.File
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ProviderFactory

/** Reads the content of a file, or returns `null` if there is no such file. */
internal typealias FileReader = (File) -> ByteArray?

internal val readFromDisk: FileReader = { file -> if (file.isFile) file.readBytes() else null }

/**
 * The **own modules** of a **Gradle project** and the dependencies between them. The dependencies of **external
 * modules** are not part of the graph.
 *
 * Generators are described in the descriptors of their languages. In the closures and in the make order, a generator is
 * a module of its own, as in MPS: a language doesn't need its generators, a generator needs its language. In the
 * modules of a closure, a generator is represented by its language; the closure lists the generators separately.
 *
 * Three queries are available:
 * - [runtimeClosure]: the modules that loading modules needs, like MPS's dependencies of kind `EXECUTE` but without
 *   dependencies that MPS leaves off the class path;
 * - [generationClosure]: the modules that generating modules needs in addition;
 * - [stronglyConnectedComponents] and [reachableFrom]: the order in which modules are made.
 */
internal class ModuleGraph(
    modules: Collection<ModuleDescriptor>,
    /**
     * The languages and devkits that the models of modules and generators use, and the languages that they engage on
     * generation, by module ID. Modules without an entry use and engage none.
     */
    private val modelLanguages: Map<String, ModelLanguages> = emptyMap(),
) {
    /** The modules of the graph other than generators, which their languages hold. */
    val modules: List<ModuleDescriptor> = modules.distinct()

    private val modulesByFile = this.modules.associateBy { key(it.file().toFile()) }

    /** The modules of the graph and the generators of its languages by their ID. */
    private val allModulesById = this.modules.flatMap { it.allModules() }.associateBy { it.id() }

    /** The languages of generators. */
    private val languageOfGenerator =
        this.modules.flatMap { language -> language.generators().map { it to language } }.toMap()

    /** The devkits that the models of each module use, by module ID. */
    private val modelDevKits: Map<String, Set<String>> = modelLanguages.mapValues { it.value.devKits() }

    /** The languages that each module uses, by module ID; see [usedLanguagesOf]. */
    private val usedLanguages: Map<String, List<String>> = allModulesById.mapValues { (id, _) ->
        usedLanguagesOf(modelLanguages[id], allModulesById)
    }

    /**
     * The languages that each module and generator uses, followed by the languages that its models engage on
     * generation, by module ID. As in MPS, generating a model runs the generators of the languages it engages
     * (`EngagedGeneratorCollector`), and the runtimes of these languages are dependencies of a source module
     * (`RuntimesOfUsedLanguageCalculator`).
     */
    private val usedAndEngagedLanguages: Map<String, List<String>> = usedLanguages.mapValues { (id, used) ->
        (used + modelLanguages[id]?.engagedLanguages().orEmpty()).distinct()
    }

    private val makeOrderEdges: Map<String, Set<String>> = allModulesById.mapValues { (_, module) ->
        makeOrderEdgesOf(module)
    }

    /** The module that [file] describes, if the graph has it. */
    fun module(file: File): ModuleDescriptor? = modulesByFile[key(file)]

    /** The module with the ID [id], if the graph has it. */
    fun module(id: String): ModuleDescriptor? = allModulesById[id]

    /** The modules that [files] describe, without duplicates, leaving out files that the graph doesn't have. */
    fun modulesOf(files: Collection<File>): List<ModuleDescriptor> = files.mapNotNull(::module).distinct()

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
     * The modules that generating [roots] (modules and generators) needs besides [roots]: the [runtimeClosure] of
     * [roots], and the languages they use or their models engage on generation, with the languages these extend, their
     * generators, and the [runtimeClosure] of those. The languages that the generators use or engage and the generators
     * whose templates they use are followed the same way. Generating a language doesn't need its generators.
     */
    fun generationClosure(roots: Collection<ModuleDescriptor>): ModuleClosure {
        val external = mutableSetOf<String>()
        val languagesAndGenerators = linkedSetOf<ModuleDescriptor>()
        val pending = ArrayDeque(roots.flatMap { usedAndEngagedLanguages.getValue(it.id()) })
        val seen = mutableSetOf<String>()
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!seen.add(id)) continue
            val module = allModulesById[id]
            when {
                module == null -> external.add(id)
                module in languageOfGenerator -> {
                    languagesAndGenerators.add(module)
                    pending.addAll(usedAndEngagedLanguages.getValue(module.id()) + module.externalTemplateGenerators())
                }
                else -> {
                    languagesAndGenerators.add(module)
                    pending.addAll(module.extendedLanguages() + module.generators().map { it.id() })
                }
            }
        }
        // The roots are generated, not run, but generating them needs their dependencies: generators resolve
        // references from the models of the roots into the models of those dependencies, and the generated code is
        // compiled against the dependencies and the runtimes of the languages that the roots use. The runtime closure
        // of the roots holds more than that, for example the runtimes needed only to run the dependencies, but it is
        // computed anyway for the languages, so the roots are added to its start for simplicity.
        val closure = closure(roots + languagesAndGenerators, roots)
        return ModuleClosure(closure.modules, closure.generators, closure.external + external)
    }

    /**
     * The modules that [start] need at runtime, and [start], without [excluded].
     */
    private fun closure(start: Collection<ModuleDescriptor>, excluded: Collection<ModuleDescriptor>): ModuleClosure {
        val external = mutableSetOf<String>()
        val reached = linkedSetOf<ModuleDescriptor>()
        val pending = ArrayDeque(start)
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (!reached.add(next)) continue
            for (id in runtimeNeeds(next)) {
                val needed = allModulesById[id]
                if (needed == null) external.add(id) else pending.add(needed)
            }
            for (language in usedAndEngagedLanguages.getValue(next.id())) {
                pending.addAll(runtimesOf(language, external))
            }
        }
        val excludedSet = excluded.toSet()
        val modules = reached.map { languageOfGenerator[it] ?: it }.distinct().filter { it !in excludedSet }
        val generators = reached.filter { it in languageOfGenerator && it !in excludedSet }
        return ModuleClosure(modules.sortedBy { it.file() }, generators.sortedBy { it.id() }, external)
    }

    /**
     * The IDs of the modules that [module] (a module or a generator) refers to and needs at runtime, as MPS declares
     * them, and the devkits that its models use. A language needs the languages it extends, not its generators. A
     * generator needs its language, the runtimes of its language and the generators whose templates it uses.
     */
    private fun runtimeNeeds(module: ModuleDescriptor): List<String> {
        val language = languageOfGenerator[module]
        return buildList {
            addAll(module.extendedLanguages())
            if (language != null) {
                add(language.id())
                addAll(language.runtimes())
                addAll(module.externalTemplateGenerators())
            }
            val excluded = (module.designDependencies() + module.generateIntoDependencies()).toSet()
            module.dependencies().filterNotTo(this) { it in excluded }
            addAll(module.exportedSolutions())
            addAll(module.extendedDevKits())
            addAll(modelDevKits[module.id()].orEmpty())
        }
    }

    /**
     * The runtimes of the language [id], including those of the languages it extends and generates into. Languages that
     * the graph doesn't have go into [external].
     */
    private fun runtimesOf(id: String, external: MutableSet<String>): List<ModuleDescriptor> {
        val runtimes = mutableListOf<ModuleDescriptor>()
        val seen = mutableSetOf<String>()
        val pending = ArrayDeque(listOf(id))
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (!seen.add(next)) continue
            val language = module(next)
            if (language == null) {
                external.add(next)
            } else {
                for (runtime in language.runtimes()) {
                    module(runtime)?.let(runtimes::add) ?: external.add(runtime)
                }
                pending.addAll(language.extendedLanguages() + language.generateIntoDependencies())
            }
        }
        return runtimes
    }

    /**
     * Modules and generators reachable from [start] (IDs of modules and generators) along the edges of the make order,
     * without [start] itself.
     */
    fun reachableFrom(start: Collection<String>): Set<String> {
        val reachable = linkedSetOf<String>()
        val pending = ArrayDeque(start.flatMap(makeOrderEdges::getValue))
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (next in start || !reachable.add(next)) continue
            pending.addAll(makeOrderEdges.getValue(next))
        }
        return reachable
    }

    /**
     * Strongly connected components along the edges of the make order (IDs of modules and generators), dependencies
     * first.
     */
    fun stronglyConnectedComponents(): List<List<String>> =
        componentsDependenciesFirst(allModulesById.keys.toList(), makeOrderEdges)

    /**
     * The edges of the make order from [module] (a module or a generator), as MPS orders the modules that it makes
     * (`ModulesCluster.fillEdges`):
     * - the languages it extends;
     * - the languages it uses or its models engage on generation, with the languages that these extend, and their
     *   generators;
     * - its dependencies of every scope, the generators whose templates it uses, and the devkits that its models use;
     * - for a generator, its language and the runtimes of its language, which MPS counts as dependencies of a
     *   generator;
     * - the runtimes of the languages it uses or engages, including those of the languages they extend and generate
     *   into;
     * - for a devkit, the solutions it exports and the devkits it extends.
     *
     * Edges lead only to modules and generators of the graph, so the dependencies of a dependency come in through the
     * edges of the dependency, and the languages that a language extends only if the graph has the language. As in MPS,
     * the languages that the generators of a used language use are no edges of [module]: they come in through the edges
     * of those generators. A language is not made after its own runtimes, nor after its generators.
     *
     * MPS orders only generators after the languages that their models engage and the generators of these languages,
     * other modules only after the runtimes of these languages. The plugin orders every module after them, because
     * generating the module runs the generators of these languages, so its make task needs their make tasks to have
     * run.
     */
    private fun makeOrderEdgesOf(module: ModuleDescriptor): Set<String> {
        val languages = linkedSetOf<String>()
        val pending = ArrayDeque(usedAndEngagedLanguages.getValue(module.id()))
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (languages.add(next)) module(next)?.let { pending.addAll(it.extendedLanguages()) }
        }

        val ignored = mutableSetOf<String>()
        val referenced = buildList {
            addAll(module.extendedLanguages())
            addAll(module.dependencies())
            addAll(module.externalTemplateGenerators())
            addAll(module.exportedSolutions())
            addAll(module.extendedDevKits())
            addAll(modelDevKits[module.id()].orEmpty())
            languageOfGenerator[module]?.let {
                add(it.id())
                addAll(it.runtimes())
            }
            for (language in languages) {
                add(language)
                module(language)?.generators()?.mapTo(this) { it.id() }
                runtimesOf(language, ignored).mapTo(this) { it.id() }
            }
        }
        return referenced.filter { it in allModulesById && it != module.id() }.toSet()
    }

    companion object {
        /**
         * Reads the modules that [descriptors] describe, each file once per call through [read]. Descriptors that don't
         * exist are left out.
         */
        fun read(descriptors: Collection<File>, read: FileReader = readFromDisk) =
            ModuleGraph(
                descriptors
                    .map { it.absoluteFile.normalize() }
                    .distinctBy(::key)
                    .mapNotNull { file -> read(file)?.let { ModuleDescriptors.parse(file.toPath(), it) } }
            )

        /** Identifies the file, also through symbolic links. */
        private fun key(file: File): File = file.canonicalFile
    }
}

/**
 * The modules in a closure computed by [ModuleGraph]: [modules] are those of the graph, sorted by descriptor file, and
 * [external] are the IDs of the **external modules** and used languages that the graph doesn't have, whose needs are
 * therefore not followed.
 */
internal class ModuleClosure(
    val modules: List<ModuleDescriptor>,
    /** The generators in the closure, sorted by ID. Their languages are in [modules], unless they are roots. */
    val generators: List<ModuleDescriptor>,
    val external: Set<String>,
) {
    /** The descriptor files of [modules]. */
    val files: List<File>
        get() = modules.map { it.file().toFile() }
}

/**
 * The languages that a module uses whose models use the languages and devkits [modelLanguages]: those languages, and
 * those that the devkits in [modulesById] export, also through the devkits they extend. As in MPS
 * (`AbstractModule.collectLanguagesAndDevkits`), they come from the models only, not from `<languageVersions>` in the
 * descriptor, which MPS writes from the models at design time.
 */
private fun usedLanguagesOf(
    modelLanguages: ModelLanguages?,
    modulesById: Map<String, ModuleDescriptor>,
): List<String> {
    if (modelLanguages == null) return emptyList()
    val languages = linkedSetOf<String>()
    languages.addAll(modelLanguages.languages())
    val seen = mutableSetOf<String>()
    val pending = ArrayDeque(modelLanguages.devKits())
    while (pending.isNotEmpty()) {
        val devKit = modulesById[pending.removeFirst()]
        if (devKit != null && seen.add(devKit.id())) {
            languages.addAll(devKit.exportedLanguages())
            pending.addAll(devKit.extendedDevKits())
        }
    }
    return languages.toList()
}

/** Tarjan's algorithm; components come out in reverse topological order (dependencies first). */
private fun componentsDependenciesFirst(nodes: List<String>, edges: Map<String, Set<String>>): List<List<String>> {
    val index = mutableMapOf<String, Int>()
    val lowLink = mutableMapOf<String, Int>()
    val onStack = mutableSetOf<String>()
    val stack = ArrayDeque<String>()
    val result = mutableListOf<List<String>>()
    var counter = 0

    fun visit(node: String) {
        index[node] = counter
        lowLink[node] = counter
        counter++
        stack.addLast(node)
        onStack.add(node)
        for (next in edges.getValue(node)) {
            if (next !in index) {
                visit(next)
                lowLink[node] = minOf(lowLink.getValue(node), lowLink.getValue(next))
            } else if (next in onStack) {
                lowLink[node] = minOf(lowLink.getValue(node), index.getValue(next))
            }
        }
        if (lowLink[node] == index[node]) {
            val component = mutableListOf<String>()
            do {
                val member = stack.removeLast()
                onStack.remove(member)
                component.add(member)
            } while (member != node)
            result.add(component)
        }
    }

    nodes.forEach { if (it !in index) visit(it) }
    return result
}

/** Reads files through [providers], so that the configuration cache sees them. */
internal fun gradleFileReader(providers: ProviderFactory, objects: ObjectFactory): FileReader = { file ->
    providers.fileContents(objects.fileProperty().fileValue(file)).asBytes.orNull
}
