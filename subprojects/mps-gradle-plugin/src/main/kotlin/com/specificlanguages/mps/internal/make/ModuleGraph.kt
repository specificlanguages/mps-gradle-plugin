package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MpsBuild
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
internal class ModuleGraph private constructor(modules: Collection<ModuleDescriptor>) {
    private val modulesByFile = modules.associateBy { normalize(it.file().toFile()) }
    private val modulesById = modules.flatMap { module -> module.allModules().map { it.id() to module } }.toMap()

    /** The module that [file] describes, if the graph has it. */
    fun module(file: File): ModuleDescriptor? = modulesByFile[normalize(file)]

    /**
     * The descriptor files of the modules of the graph that the modules in [roots] depend on, directly or through other
     * modules, without [roots] themselves. Roots that the graph doesn't have are left out.
     */
    fun dependencies(roots: Collection<File>): List<File> {
        val rootFiles = roots.map(::normalize).toSet()
        val loaded = mutableSetOf<File>()
        val pending = ArrayDeque(rootFiles.mapNotNull(modulesByFile::get))
        while (pending.isNotEmpty()) {
            for (id in pending.removeFirst().allModules().flatMap(ModuleDescriptor::dependencies)) {
                val dependency = modulesById[id] ?: continue
                val file = normalize(dependency.file().toFile())
                if (file !in rootFiles && loaded.add(file)) pending.add(dependency)
            }
        }
        return loaded.sorted()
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
                    .map(::normalize)
                    .distinct()
                    .mapNotNull { file -> read(file)?.let { ModuleDescriptors.parse(file.toPath(), it) } }
            )

        private fun listedModules(moduleList: File, read: FileReader): List<File> {
            val content = read(moduleList) ?: return emptyList()
            return ModuleDescriptors.readProjectModulePaths(moduleList.toPath(), content).map { it.toFile() }
        }

        private fun normalize(file: File) = file.absoluteFile.normalize()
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
            descriptors = mpsBuilds.map { it.buildSolutionDescriptor.get().asFile },
        ) { file -> providers.fileContents(objects.fileProperty().fileValue(file)).asBytes.orNull }
    }
    return providers.provider { graph }
}
