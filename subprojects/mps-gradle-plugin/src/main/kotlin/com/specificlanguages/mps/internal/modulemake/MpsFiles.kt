package com.specificlanguages.mps.internal.modulemake

import org.gradle.api.GradleException
import org.gradle.api.logging.Logging
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ProviderFactory
import org.xml.sax.SAXException
import java.io.File

/** Reads the MPS files that module makes are planned from. */
internal interface MpsFiles {
    /** The module descriptor [file]; [what] describes the module in messages. */
    fun moduleDescriptor(file: File, what: String): ModuleDescriptor

    /** The build projects in the models of the build solution [buildSolution]. */
    fun buildProjects(buildSolution: ModuleDescriptor, pathVariables: Map<String, File>): List<BuildProjectInfo>

    /**
     * The modules listed in `.mps/modules.xml` of the MPS project in [projectDirectory]. Modules whose descriptors can't
     * be read are left out: no build lists them, and a make that needs one fails when MPS can't find it.
     */
    fun projectModules(projectDirectory: File): List<ModuleDescriptor>
}

/**
 * Reads MPS files through Gradle so that the configuration cache records them as inputs, for planning at configuration
 * time.
 */
internal fun gradleMpsFiles(providers: ProviderFactory, objects: ObjectFactory): MpsFiles =
    FileSystemMpsFiles { file -> providers.fileContents(objects.fileProperty().fileValue(file)).asBytes.get() }

/** Reads MPS files with [readBytes]. */
internal class FileSystemMpsFiles(private val readBytes: (File) -> ByteArray = File::readBytes) : MpsFiles {
    private val logger = Logging.getLogger(FileSystemMpsFiles::class.java)

    override fun moduleDescriptor(file: File, what: String): ModuleDescriptor {
        if (!file.isFile) throw GradleException("Descriptor of $what not found: ${file.path}")
        return try {
            parseModuleDescriptor(file.normalize(), readBytes(file))
        } catch (e: MpsFileFormatException) {
            throw GradleException(e.message ?: e.toString(), e)
        } catch (e: SAXException) {
            throw GradleException("Could not parse ${file.path} ($what): ${e.message}", e)
        }
    }

    override fun buildProjects(buildSolution: ModuleDescriptor, pathVariables: Map<String, File>): List<BuildProjectInfo> =
        buildSolution.modelRootDirectories.flatMap(::modelFiles).distinct().flatMap { modelFile ->
            try {
                val model = parseModelXml(readBytes(modelFile), modelFile.path)
                readBuildProjects(model, modelFile.path, buildSolution.moduleDirectory, pathVariables)
            } catch (e: MpsFileFormatException) {
                throw GradleException(e.message ?: e.toString(), e)
            }
        }

    override fun projectModules(projectDirectory: File): List<ModuleDescriptor> {
        val modulesFile = projectDirectory.resolve(".mps/modules.xml")
        if (!modulesFile.isFile) return emptyList()
        return readProjectModulePaths(readBytes(modulesFile), projectDirectory).mapNotNull { file ->
            if (!file.isFile) return@mapNotNull null
            try {
                parseModuleDescriptor(file.normalize(), readBytes(file))
            } catch (e: MpsFileFormatException) {
                logger.info("Ignoring module {} of the MPS project: {}", file, e.message)
                null
            } catch (e: SAXException) {
                logger.info("Ignoring module {} of the MPS project: {}", file, e.message)
                null
            }
        }
    }

    /**
     * Model files in [directory]. Lists folders with `File.listFiles` so that Gradle records the listing as a
     * configuration cache input.
     */
    private fun modelFiles(directory: File): List<File> {
        val result = mutableListOf<File>()
        val children = directory.listFiles() ?: return result
        for (child in children.sortedBy { it.name }) {
            when {
                child.isDirectory && child.resolve(".model").isFile -> throw GradleException(
                    "${child.path} is a model in file-per-root persistence, which is not supported for build models."
                )
                child.isDirectory -> result += modelFiles(child)
                child.name.endsWith(".mpb") -> throw GradleException(
                    "${child.path} is a model in binary persistence, which is not supported for build models."
                )
                child.name.endsWith(".mps") -> result += child
            }
        }
        return result
    }
}
