package com.specificlanguages.mps.internal.modulemake

import com.specificlanguages.mps.modelparser.ModuleDescriptor
import org.gradle.api.GradleException
import java.io.File
import java.io.Serializable
import java.nio.file.Path

/** What planning needs to know about an MPS build of the project. */
internal data class PlannedBuild(
    val name: String,
    val buildSolutionDescriptor: File?,
    val mpsProjectDirectory: File,
) : Serializable

/** The make that generates the Ant build scripts of the builds. */
internal class BuildScriptMake(
    /** The build solutions and the modules of the MPS project they need. */
    val targets: List<ModuleDescriptor>,
    /** Modules the make needs loaded, other than [targets]. */
    val closure: List<ModuleDescriptor>,
    /** The Ant build scripts that the build solutions generate, wherever their MPS build projects put them. */
    val antBuildScripts: List<Path>,
) {
    /** What the make writes: the output directories of [targets] and [antBuildScripts]. */
    val outputs: List<Path>
        get() = targets.flatMap { it.allModules() }.flatMap { moduleMakeOutputs(it).directories } + antBuildScripts
}

/**
 * Plans the make of the build solutions of [builds], which generates their Ant build scripts. [pathVariables] take
 * precedence over the default paths of build project macros.
 */
internal fun planBuildScriptMake(
    builds: List<PlannedBuild>,
    pathVariables: Map<String, Path>,
    files: MpsFiles,
): BuildScriptMake {
    val sortedBuilds = builds.sortedBy { it.name }
    val solutions = linkedMapOf<String, ModuleDescriptor>()
    for (build in sortedBuilds) {
        val descriptor = buildSolutionDescriptor(build).toPath()
        val solution = files.moduleDescriptor(descriptor, "build solution of build ${build.name}")
        solutions.putIfAbsent(solution.uuid, solution)
    }

    val modules = linkedMapOf<String, ModuleDescriptor>()
    sortedBuilds.map { it.mpsProjectDirectory.toPath() }.distinct().flatMap(files::projectModules)
        .forEach { modules.putIfAbsent(it.uuid, it) }
    solutions.values.forEach { modules.putIfAbsent(it.uuid, it) }
    val graph = ModuleDependencyGraph(modules.values)
    val needed = (solutions.keys + graph.reachableFrom(solutions.keys)).map(modules::getValue)

    val targets = needed.filter { it.isMade() }.sortedBy { it.name }
    return BuildScriptMake(
        targets = targets,
        closure = needed - targets.toSet(),
        antBuildScripts = solutions.values.flatMap { files.antBuildScripts(it, pathVariables) }.distinct().sorted(),
    )
}

private fun buildSolutionDescriptor(build: PlannedBuild): File {
    val file = build.buildSolutionDescriptor
        ?: throw GradleException("Build ${build.name} has no buildSolutionDescriptor.")
    if (!file.isFile) {
        throw GradleException("Descriptor of build solution of build ${build.name} not found: ${file.path}")
    }
    return file
}
