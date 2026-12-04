package com.specificlanguages.mps.internal.modulemake

import org.gradle.api.GradleException
import java.io.File
import java.io.Serializable

/** What planning needs to know about an MPS build of the project. */
internal data class PlannedBuild(
    val name: String,
    val buildSolutionDescriptor: File?,
    val buildFile: File?,
    val mpsProjectDirectory: File,
) : Serializable

/** The make that generates the build scripts of the builds. */
internal class BuildScriptMake(
    /** The build solutions and the modules of the MPS project they need. */
    val targets: List<ModuleDescriptor>,
    /** Modules the make needs loaded, other than [targets]. */
    val closure: List<ModuleDescriptor>,
    /** The build scripts that the make generates. */
    val buildFiles: List<File>,
)

/** Plans the make of the build solutions of [builds], which generates their build scripts. */
internal fun planBuildScriptMake(builds: List<PlannedBuild>, files: MpsFiles): BuildScriptMake {
    val sortedBuilds = builds.sortedBy { it.name }
    val solutions = linkedMapOf<String, ModuleDescriptor>()
    for (build in sortedBuilds) {
        val solution = files.moduleDescriptor(buildSolutionDescriptor(build), "build solution of build ${build.name}")
        solutions.putIfAbsent(solution.uuid, solution)
    }

    val modules = linkedMapOf<String, ModuleDescriptor>()
    sortedBuilds.map { it.mpsProjectDirectory }.distinct().flatMap(files::projectModules)
        .forEach { modules.putIfAbsent(it.uuid, it) }
    solutions.values.forEach { modules.putIfAbsent(it.uuid, it) }
    val graph = ModuleDependencyGraph(modules.values)
    val needed = (solutions.keys + graph.reachableFrom(solutions.keys)).map(modules::getValue)

    val targets = needed.filter { it.isMade() }.sortedBy { it.name }
    return BuildScriptMake(
        targets = targets,
        closure = needed - targets.toSet(),
        buildFiles = sortedBuilds.mapNotNull { it.buildFile },
    )
}

private fun buildSolutionDescriptor(build: PlannedBuild): File {
    val file = build.buildSolutionDescriptor ?: throw GradleException("Build ${build.name} has no buildSolutionDescriptor.")
    if (!file.isFile) throw GradleException("Descriptor of build solution of build ${build.name} not found: ${file.path}")
    return file
}
