package com.specificlanguages.mps.internal.modulemake

import com.specificlanguages.mps.modelparser.ModelXmlParser
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleDescriptors
import com.specificlanguages.mps.modelparser.MpsFileFormatException
import com.specificlanguages.mps.modelparser.build.BuildProjects
import org.gradle.api.GradleException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** Reads the MPS files that makes are planned from. */
internal interface MpsFiles {
    /** The module descriptor [file]; [description] names the module in messages. */
    fun moduleDescriptor(file: Path, description: String): ModuleDescriptor

    /** The modules listed in `.mps/modules.xml` of the MPS project in [projectDirectory]. */
    fun projectModules(projectDirectory: Path): List<ModuleDescriptor>

    /**
     * The Ant build scripts that the MPS build projects in the models of [buildSolution] generate, with
     * [pathVariables] taking precedence over the default paths of their build project macros.
     */
    fun antBuildScripts(buildSolution: ModuleDescriptor, pathVariables: Map<String, Path>): List<Path>
}

/** Reads MPS files from the file system. */
internal class FileSystemMpsFiles : MpsFiles {
    override fun moduleDescriptor(file: Path, description: String): ModuleDescriptor {
        if (!Files.isRegularFile(file)) throw GradleException("Descriptor of $description not found: $file")
        return try {
            ModuleDescriptors.parse(file.normalize())
        } catch (e: MpsFileFormatException) {
            throw GradleException("Could not parse $file ($description): ${e.message}", e)
        }
    }

    override fun projectModules(projectDirectory: Path): List<ModuleDescriptor> {
        val modulesXml = projectDirectory.resolve(".mps/modules.xml")
        if (!Files.isRegularFile(modulesXml)) return emptyList()
        return ModuleDescriptors.readProjectModulePaths(modulesXml)
            .filter { Files.isRegularFile(it) }
            .map { ModuleDescriptors.parse(it.normalize()) }
    }

    override fun antBuildScripts(buildSolution: ModuleDescriptor, pathVariables: Map<String, Path>): List<Path> =
        buildSolution.modelRootDirectories().flatMap(::modelFiles).distinct().flatMap { modelFile ->
            try {
                val model = ModelXmlParser.parse(modelFile)
                BuildProjects.read(model, modelFile.toString(), buildSolution.moduleDirectory(), pathVariables)
                    .map { it.buildFile() }
            } catch (e: MpsFileFormatException) {
                throw GradleException("Could not read build model $modelFile: ${e.message}", e)
            }
        }

    /** The model files in [directory] and its subdirectories. */
    private fun modelFiles(directory: Path): List<Path> {
        if (!directory.isDirectory()) return emptyList()
        return directory.listDirectoryEntries().sortedBy { it.name }.flatMap { child ->
            when {
                child.isDirectory() && Files.isRegularFile(child.resolve(".model")) -> throw GradleException(
                    "$child is a model in file-per-root persistence, which is not supported for build models."
                )
                child.isDirectory() -> modelFiles(child)
                child.name.endsWith(".mpb") -> throw GradleException(
                    "$child is a model in binary persistence, which is not supported for build models."
                )
                child.name.endsWith(".mps") -> listOf(child)
                else -> emptyList()
            }
        }
    }
}
