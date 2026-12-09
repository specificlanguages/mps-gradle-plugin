package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.internal.buildSolutionDescriptors
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleDescriptors
import com.specificlanguages.mps.modelparser.ModuleKind
import java.io.File
import org.gradle.api.DomainObjectCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory

/** Reads the content of a file, or returns `null` if there is no such file. */
internal typealias FileReader = (File) -> ByteArray?

internal val readFromDisk: FileReader = { file -> if (file.isFile) file.readBytes() else null }

/**
 * The **own modules** of a **Gradle project** and the dependencies between them. A language counts with its generators:
 * a reference to a generator is one to its language. The dependencies of **external modules** are not part of the
 * graph.
 *
 * Three queries are available:
 * - [runtimeClosure]: the modules that loading modules needs, like MPS's dependencies of kind `EXECUTE` but without
 *   dependencies that MPS leaves off the class path;
 * - [generationClosure]: the modules that generating modules needs in addition;
 * - [stronglyConnectedComponents] and [reachableFrom]: the order in which modules are made.
 */
internal class ModuleGraph(modules: Collection<ModuleDescriptor>) {
    /** The modules of the graph, without generators, which are part of their languages. */
    val modules: List<ModuleDescriptor> = modules.distinct()

    private val modulesByFile = this.modules.associateBy { key(it.file().toFile()) }

    /** Modules by their ID and the IDs of their generators. */
    private val modulesById = this.modules.flatMap { module -> module.allModules().map { it.id() to module } }.toMap()

    private val devkits = this.modules.filter { it.kind() == ModuleKind.DEVKIT }

    private val makeOrderEdges: Map<String, Set<String>> = this.modules.associate { it.id() to makeOrderEdgesOf(it) }

    /** The module that [file] describes, if the graph has it. */
    fun module(file: File): ModuleDescriptor? = modulesByFile[key(file)]

    /** The module with the ID [id], or whose generator has it, if the graph has it. */
    fun module(id: String): ModuleDescriptor? = modulesById[id]

    /** The modules that [files] describe, without duplicates, leaving out files that the graph doesn't have. */
    fun modulesOf(files: Collection<File>): List<ModuleDescriptor> = files.mapNotNull(::module).distinct()

    /**
     * The modules that loading [roots] needs, transitively: their dependencies (other than those of scope `design` and
     * `generate-into`), the runtimes of the languages they use, and the devkits that export a language they use, with
     * the solutions that the devkits export. The runtimes of a language include those of the languages it extends and
     * generates into. As in MPS, a language depends on the languages it extends, and its generators on its runtimes and
     * on the generators whose templates they use. The reexport flag of dependencies doesn't count.
     */
    fun runtimeClosure(roots: Collection<ModuleDescriptor>): ModuleClosure = closure(roots, roots)

    /**
     * The modules that generating [roots] needs besides [roots]: their [runtimeClosure], and the languages they use
     * with the languages these extend, their generators, and the [runtimeClosure] of those. The languages that the
     * generators use and the generators whose templates they use are followed the same way.
     *
     * Languages engaged on generation are left out: they are declared in models, not in module descriptors.
     */
    fun generationClosure(roots: Collection<ModuleDescriptor>): ModuleClosure {
        val external = mutableSetOf<String>()
        val languages = linkedSetOf<ModuleDescriptor>()
        val pending = ArrayDeque(roots.flatMap { it.allModules() }.flatMap { it.usedLanguages() })
        val seen = mutableSetOf<String>()
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!seen.add(id)) continue
            val language = module(id)
            if (language == null) {
                external.add(id)
            } else {
                languages.add(language)
                pending.addAll(language.extendedLanguages())
                for (generator in language.generators()) {
                    pending.addAll(generator.usedLanguages())
                    pending.addAll(generator.externalTemplateGenerators())
                }
            }
        }
        // The roots are generated, not run, but generating them needs their dependencies: generators resolve
        // references from the models of the roots into the models of those dependencies, and the generated code is
        // compiled against the dependencies and the runtimes of the languages that the roots use. The runtime closure
        // of the roots holds more than that, for example the runtimes needed only to run the dependencies, but it is
        // computed anyway for the languages, so the roots are added to its start for simplicity.
        val closure = closure(roots + languages, roots)
        return ModuleClosure(closure.modules, closure.external + external)
    }

    /** The modules that [start] need at runtime, and [start] itself, without [excluded]. */
    private fun closure(start: Collection<ModuleDescriptor>, excluded: Collection<ModuleDescriptor>): ModuleClosure {
        val external = mutableSetOf<String>()
        val reached = linkedSetOf<ModuleDescriptor>()
        val pending = ArrayDeque(start)
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (!reached.add(next)) continue
            for (id in runtimeNeeds(next)) {
                val needed = module(id)
                if (needed == null) external.add(id) else pending.add(needed)
            }
            for (language in next.allModules().flatMap { it.usedLanguages() }) {
                pending.addAll(runtimesOf(language, external))
                pending.addAll(devkits.filter { language in it.exportedLanguages() })
            }
        }
        val excludedSet = excluded.toSet()
        return ModuleClosure(reached.filter { it !in excludedSet }.sortedBy { it.file() }, external)
    }

    /**
     * The IDs of the modules that [module] (with its generators) refers to and needs at runtime. A language needs the
     * languages it extends; a generator needs the runtimes of its language and the generators whose templates it uses.
     */
    private fun runtimeNeeds(module: ModuleDescriptor): List<String> {
        val generatorNeeds = module.generators().flatMap { it.externalTemplateGenerators() + module.runtimes() }
        return buildList {
            addAll(module.extendedLanguages())
            addAll(generatorNeeds)
            for (part in module.allModules()) {
                val excluded = (part.designDependencies() + part.generateIntoDependencies()).toSet()
                part.dependencies().filterNotTo(this) { it in excluded }
                addAll(part.exportedSolutions())
                addAll(part.extendedDevKits())
            }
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

    /** Modules reachable from [start] (IDs) along the edges of the make order, without [start] itself. */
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

    /** Strongly connected components along the edges of the make order (IDs), dependencies first. */
    fun stronglyConnectedComponents(): List<List<String>> =
        componentsDependenciesFirst(modules.map { it.id() }, makeOrderEdges)

    /**
     * The edges of the make order from [module]: the modules of the graph that its descriptor (or those of its
     * generators) refers to, whatever the kind of reference, and the devkits that export a language that it uses, since
     * module descriptors don't record used devkits.
     */
    private fun makeOrderEdgesOf(module: ModuleDescriptor): Set<String> {
        val parts = module.allModules()
        val referenced = buildList {
            for (part in parts) {
                addAll(part.dependencies())
                addAll(part.usedLanguages())
                addAll(part.extendedLanguages())
                addAll(part.runtimes())
                addAll(part.externalTemplateGenerators())
                addAll(part.exportedSolutions())
                addAll(part.extendedDevKits())
            }
        }
        val usedLanguages = parts.flatMap { it.usedLanguages() }.toSet()
        val usedDevkits = devkits.filter { it.exportedLanguages().any(usedLanguages::contains) }
        return (referenced.mapNotNull { module(it) } + usedDevkits).map { it.id() }.filter { it != module.id() }.toSet()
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
internal class ModuleClosure(val modules: List<ModuleDescriptor>, val external: Set<String>) {
    /** The descriptor files of [modules]. */
    val files: List<File>
        get() = modules.map { it.file().toFile() }
}

/**
 * The module graph of the Gradle project with [mpsBuilds] (see [readModuleGraph]), read through [mpsBuildProjects] the
 * first time it is queried. Files have to be read through Gradle providers, so that the configuration cache sees them.
 */
internal fun projectModuleGraph(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    mpsBuildProjects: MpsBuildProjects,
    providers: ProviderFactory,
): Provider<ModuleGraph> {
    val graph by lazy {
        // Without a buildFile, no build project in the build solution can be matched to the build.
        readModuleGraph(
            buildSolutionDescriptors(mpsBuilds),
            resolvedMpsBuilds(mpsBuilds.filter { it.buildFile.isPresent }),
            mpsBuildProjects,
        )
    }
    return providers.provider { graph }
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
