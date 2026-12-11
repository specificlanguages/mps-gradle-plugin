package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.ModelLanguageImports
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleDescriptors
import com.specificlanguages.mps.modelparser.ModuleId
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
 * Generators are described in the descriptors of their languages. In the closures, a generator is a module of its own,
 * as in MPS: a language doesn't need its generators, a generator needs its language. In the results and in the make
 * order, a generator counts as part of its language.
 *
 * Three queries are available:
 * - [runtimeClosure]: the modules that loading modules needs, like MPS's dependencies of kind `EXECUTE` but without
 *   dependencies that MPS leaves off the class path;
 * - [generationClosure]: the modules that generating modules needs in addition;
 * - [stronglyConnectedComponents] and [reachableFrom]: the order in which modules are made.
 */
internal class ModuleGraph(
    modules: Collection<ModuleDescriptor>,
    /** The languages and devkits that the models of modules use, by module ID. Modules without an entry use none. */
    private val modelLanguageImports: Map<ModuleId, ModelLanguageImports> = emptyMap(),
) {
    /** All modules of the graph by their ID, generators included. */
    private val modulesById = modules.associateBy { it.id() }

    /** The modules of the graph other than generators, which are made with their languages. */
    val modules: List<ModuleDescriptor> = modules.filter { it.sourceLanguage() == null }.distinct()

    private val modulesByFile = this.modules.associateBy { key(it.file().toFile()) }

    /** The generators of the languages of the graph. */
    val generatorsOfLanguage: Map<ModuleDescriptor, List<ModuleDescriptor>> =
        this.modules.associateWith { language -> language.generators().mapNotNull(modulesById::get) }

    /** The languages of generators. */
    private val languageOfGenerator =
        generatorsOfLanguage.flatMap { (language, generators) -> generators.map { it to language } }.toMap()

    /** The devkits that the models of each module use, by module ID. */
    private val modelDevKits: Map<ModuleId, Set<ModuleId>> = modelLanguageImports.mapValues { it.value.devKits() }

    /** The languages that each module uses, by module ID; see [usedLanguagesOf]. */
    private val usedLanguages: Map<ModuleId, List<ModuleId>> = modulesById.mapValues { (id, _) ->
        usedLanguagesOf(modelLanguageImports[id], modulesById)
    }

    private val makeOrderEdges: Map<ModuleId, Set<ModuleId>> =
        this.modules.associate { it.id() to makeOrderEdgesOf(it) }

    /** The module that [file] describes, if the graph has it. */
    fun module(file: File): ModuleDescriptor? = modulesByFile[key(file)]

    /** The module with the ID [id], or whose generator has it, if the graph has it. */
    fun module(id: ModuleId): ModuleDescriptor? = modulesById[id]?.let { languageOfGenerator[it] ?: it }

    /** The modules that [files] describe, without duplicates, leaving out files that the graph doesn't have. */
    fun modulesOf(files: Collection<File>): List<ModuleDescriptor> = files.mapNotNull(::module).distinct()

    /**
     * The modules that loading [roots] needs, transitively: their dependencies (other than those of scope `design` and
     * `generate-into`), the devkits that their models use, and the runtimes of the languages they use. A devkit needs
     * the solutions it exports and the devkits it extends. The runtimes of a language include those of the languages it
     * extends and generates into. As in MPS, a language depends on the languages it extends but not on its generators,
     * and a generator depends on its language, the runtimes of its language and the generators whose templates it uses.
     * The reexport flag of dependencies doesn't count.
     */
    fun runtimeClosure(roots: Collection<ModuleDescriptor>): ModuleClosure = closure(roots, roots)

    /**
     * The modules that generating [roots] needs besides [roots]: the [runtimeClosure] of [roots] and their generators,
     * and the languages they use with the languages these extend, their generators, and the [runtimeClosure] of those.
     * The languages that the generators use and the generators whose templates they use are followed the same way.
     *
     * Languages engaged on generation (`<engage>` in the headers of models) are left out.
     */
    fun generationClosure(roots: Collection<ModuleDescriptor>): ModuleClosure {
        val external = mutableSetOf<ModuleId>()
        val languagesAndGenerators = linkedSetOf<ModuleDescriptor>()
        val pending = ArrayDeque(withGenerators(roots).flatMap { usedLanguages.getValue(it.id()) })
        val seen = mutableSetOf<ModuleId>()
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!seen.add(id)) continue
            val module = modulesById[id]
            when {
                module == null -> external.add(id)
                module in languageOfGenerator -> {
                    languagesAndGenerators.add(module)
                    pending.addAll(usedLanguages.getValue(module.id()) + module.externalTemplateGenerators())
                }
                else -> {
                    languagesAndGenerators.add(module)
                    pending.addAll(module.extendedLanguages() + module.generators())
                }
            }
        }
        // The roots are generated, not run, but generating them needs their dependencies: generators resolve
        // references from the models of the roots into the models of those dependencies, and the generated code is
        // compiled against the dependencies and the runtimes of the languages that the roots use. The runtime closure
        // of the roots holds more than that, for example the runtimes needed only to run the dependencies, but it is
        // computed anyway for the languages, so the roots are added to its start for simplicity.
        val closure = closure(withGenerators(roots) + languagesAndGenerators, roots)
        return ModuleClosure(closure.modules, closure.external + external)
    }

    /**
     * The modules that [start] (modules and generators) need at runtime, and [start] itself, without [excluded].
     * Generators are replaced by their languages.
     */
    private fun closure(start: Collection<ModuleDescriptor>, excluded: Collection<ModuleDescriptor>): ModuleClosure {
        val external = mutableSetOf<ModuleId>()
        val reached = linkedSetOf<ModuleDescriptor>()
        val pending = ArrayDeque(start)
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (!reached.add(next)) continue
            for (id in runtimeNeeds(next)) {
                val needed = modulesById[id]
                if (needed == null) external.add(id) else pending.add(needed)
            }
            for (language in usedLanguages.getValue(next.id())) {
                pending.addAll(runtimesOf(language, external))
            }
        }
        val excludedSet = excluded.toSet()
        val modules = reached.map { languageOfGenerator[it] ?: it }.distinct().filter { it !in excludedSet }
        return ModuleClosure(modules.sortedBy { it.file() }, external)
    }

    /**
     * The IDs of the modules that [module] (a module or a generator) refers to and needs at runtime, as MPS declares
     * them, and the devkits that its models use. A language needs the languages it extends, not its generators. A
     * generator needs its language, the runtimes of its language and the generators whose templates it uses.
     */
    private fun runtimeNeeds(module: ModuleDescriptor): List<ModuleId> {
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
    private fun runtimesOf(id: ModuleId, external: MutableSet<ModuleId>): List<ModuleDescriptor> {
        val runtimes = mutableListOf<ModuleDescriptor>()
        val seen = mutableSetOf<ModuleId>()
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

    /** Modules reachable from [start] (IDs) along the edges of the make order, without [start] itself. */
    fun reachableFrom(start: Collection<ModuleId>): Set<ModuleId> {
        val reachable = linkedSetOf<ModuleId>()
        val pending = ArrayDeque(start.flatMap(makeOrderEdges::getValue))
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (next in start || !reachable.add(next)) continue
            pending.addAll(makeOrderEdges.getValue(next))
        }
        return reachable
    }

    /** Strongly connected components along the edges of the make order (IDs), dependencies first. */
    fun stronglyConnectedComponents(): List<List<ModuleId>> =
        componentsDependenciesFirst(modules.map { it.id() }, makeOrderEdges)

    /**
     * The edges of the make order from [module], as MPS orders the modules that it makes (`ModulesCluster.fillEdges`),
     * for [module] and each of its generators:
     * - the languages it extends;
     * - the languages it uses, with the languages that these extend, and their generators;
     * - its dependencies of every scope, the generators whose templates it uses, and the devkits that its models use;
     * - for a generator, its language and the runtimes of its language, which MPS counts as dependencies of a
     *   generator;
     * - the runtimes of the languages it uses, including those of the languages they extend and generate into;
     * - for a devkit, the solutions it exports and the devkits it extends.
     *
     * Edges lead only to modules of the graph, so the dependencies of a dependency come in through the edges of the
     * dependency, and the languages that a language extends only if the graph has the language. As in MPS, the
     * languages that the generators of a used language use are no edges of [module]: they come in through the edges of
     * the used language, which has its generators' edges. A language without generators is not made after its own
     * runtimes.
     */
    private fun makeOrderEdgesOf(module: ModuleDescriptor): Set<ModuleId> {
        fun usedLanguagesAndTheirExtended(part: ModuleDescriptor): Set<ModuleId> {
            val languages = linkedSetOf<ModuleId>()
            val pending = ArrayDeque(usedLanguages.getValue(part.id()))
            while (pending.isNotEmpty()) {
                val next = pending.removeFirst()
                if (languages.add(next)) module(next)?.let { pending.addAll(it.extendedLanguages()) }
            }
            return languages
        }

        val ignored = mutableSetOf<ModuleId>()
        val referenced = buildList {
            for (part in withGenerators(listOf(module))) {
                addAll(part.extendedLanguages())
                addAll(part.dependencies())
                addAll(part.externalTemplateGenerators())
                addAll(part.exportedSolutions())
                addAll(part.extendedDevKits())
                addAll(modelDevKits[part.id()].orEmpty())
                languageOfGenerator[part]?.let { addAll(it.runtimes()) }
                for (language in usedLanguagesAndTheirExtended(part)) {
                    add(language)
                    runtimesOf(language, ignored).mapTo(this) { it.id() }
                }
            }
        }
        return referenced.mapNotNull { module(it) }.map { it.id() }.filter { it != module.id() }.toSet()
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
                    .flatMap { file -> read(file)?.let { ModuleDescriptors.parse(file.toPath(), it) }.orEmpty() }
            )

        /** Identifies the file, also through symbolic links. */
        private fun key(file: File): File = file.canonicalFile
    }
}

/** [modules], each followed by the generators of a language. */
internal fun ModuleGraph.withGenerators(modules: Collection<ModuleDescriptor>): List<ModuleDescriptor> =
    modules.flatMap {
        listOf(it) + generatorsOfLanguage[it].orEmpty()
    }

/**
 * The modules in a closure computed by [ModuleGraph]: [modules] are those of the graph, sorted by descriptor file, and
 * [external] are the IDs of the **external modules** and used languages that the graph doesn't have, whose needs are
 * therefore not followed.
 */
internal class ModuleClosure(val modules: List<ModuleDescriptor>, val external: Set<ModuleId>) {
    /** The descriptor files of [modules]. */
    val files: List<File>
        get() = modules.map { it.file().toFile() }
}

/**
 * The languages that a module uses whose models use the languages and devkits [modelLanguageImports]: those languages,
 * and those that the devkits in [modulesById] export, also through the devkits they extend. As in MPS
 * (`AbstractModule.collectLanguagesAndDevkits`), they come from the models only, not from `<languageVersions>` in the
 * descriptor, which MPS writes from the models at design time.
 */
private fun usedLanguagesOf(
    modelLanguageImports: ModelLanguageImports?,
    modulesById: Map<ModuleId, ModuleDescriptor>,
): List<ModuleId> {
    if (modelLanguageImports == null) return emptyList()
    val languages = linkedSetOf<ModuleId>()
    languages.addAll(modelLanguageImports.languages())
    val seen = mutableSetOf<ModuleId>()
    val pending = ArrayDeque(modelLanguageImports.devKits())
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
private fun componentsDependenciesFirst(
    nodes: List<ModuleId>,
    edges: Map<ModuleId, Set<ModuleId>>,
): List<List<ModuleId>> {
    val index = mutableMapOf<ModuleId, Int>()
    val lowLink = mutableMapOf<ModuleId, Int>()
    val onStack = mutableSetOf<ModuleId>()
    val stack = ArrayDeque<ModuleId>()
    val result = mutableListOf<List<ModuleId>>()
    var counter = 0

    fun visit(node: ModuleId) {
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
            val component = mutableListOf<ModuleId>()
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
