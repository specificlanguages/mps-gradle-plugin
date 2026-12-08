package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.internal.buildSolutionDescriptors
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleDescriptors
import org.gradle.api.DomainObjectCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import java.io.File

/** The `.mps/modules.xml` file of the MPS project in [mpsProjectDirectory], which lists its project modules. */
internal fun moduleList(mpsProjectDirectory: File): File = mpsProjectDirectory.resolve(".mps/modules.xml")

/** Reads the content of a file, or returns `null` if there is no such file. */
internal typealias FileReader = (File) -> ByteArray?

internal val readFromDisk: FileReader = { file -> if (file.isFile) file.readBytes() else null }

/**
 * Modules and the dependencies between them. Only module dependencies count, not used languages. A language counts with
 * its generators.
 */
internal class ModuleGraph private constructor(
    /** The modules of the graph, without generators, which are part of their languages. */
    val modules: Collection<ModuleDescriptor>,
) {
    private val modulesByFile = modules.associateBy { key(it.file().toFile()) }
    private val modulesById = modules.flatMap { module -> module.allModules().map { it.id() to module } }.toMap()

    /** The module that [file] describes, if the graph has it. */
    fun module(file: File): ModuleDescriptor? = modulesByFile[key(file)]

    /** The modules that [files] describe, without duplicates, leaving out files that the graph doesn't have. */
    fun modulesOf(files: Collection<File>): List<ModuleDescriptor> = files.mapNotNull(::module).distinct()

    /**
     * The descriptor files of the modules of the graph that the modules in [roots] depend on, directly or through other
     * modules, without [roots] themselves. Roots that the graph doesn't have are left out.
     */
    fun dependencies(roots: Collection<File>): List<File> {
        val rootModules = roots.mapNotNull(::module).toSet()
        val loaded = mutableSetOf<ModuleDescriptor>()
        val pending = ArrayDeque(rootModules)
        while (pending.isNotEmpty()) {
            for (id in pending.removeFirst().allModules().flatMap(ModuleDescriptor::dependencies)) {
                val dependency = modulesById[id] ?: continue
                if (dependency !in rootModules && loaded.add(dependency)) pending.add(dependency)
            }
        }
        return loaded.map { it.file().toFile() }.sorted()
    }

    companion object {
        /**
         * Reads the modules that [moduleLists] list and those that [descriptors] describe, each file once through
         * [read]. [moduleLists] are `.mps/modules.xml` files. Module lists and descriptors that don't exist are left
         * out.
         */
        fun read(moduleLists: Collection<File>, descriptors: Collection<File>, read: FileReader = readFromDisk) =
            ModuleGraph(
                (moduleLists.flatMap { moduleList -> listedModules(moduleList, read) } + descriptors)
                    .map { it.absoluteFile.normalize() }
                    .distinctBy(::key)
                    .mapNotNull { file -> read(file)?.let { ModuleDescriptors.parse(file.toPath(), it) } }
            )

        private fun listedModules(moduleList: File, read: FileReader): List<File> {
            val content = read(moduleList) ?: return emptyList()
            return ModuleDescriptors.readProjectModulePaths(moduleList.toPath(), content).map { it.toFile() }
        }

        /** Identifies the file, also through symbolic links. */
        private fun key(file: File): File = file.canonicalFile
    }
}

/**
 * The modules of the MPS projects of [mpsBuilds] and their build solutions, read through [providers] the first time
 * the graph is queried, so that the configuration cache sees the files.
 */
internal fun projectModuleGraph(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    providers: ProviderFactory,
    objects: ObjectFactory,
): Provider<ModuleGraph> {
    val graph by lazy {
        ModuleGraph.read(
            moduleLists = mpsBuilds.map { moduleList(it.mpsProjectDirectory.get().asFile) },
            descriptors = buildSolutionDescriptors(mpsBuilds),
            read = gradleFileReader(providers, objects),
        )
    }
    return providers.provider { graph }
}

/** Reads files through [providers], so that the configuration cache sees them. */
internal fun gradleFileReader(providers: ProviderFactory, objects: ObjectFactory): FileReader =
    { file -> providers.fileContents(objects.fileProperty().fileValue(file)).asBytes.orNull }
