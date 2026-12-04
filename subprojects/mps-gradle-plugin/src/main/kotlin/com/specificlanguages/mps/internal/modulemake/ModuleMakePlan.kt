package com.specificlanguages.mps.internal.modulemake

import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import org.gradle.api.GradleException
import java.io.File
import java.io.Serializable

/** What planning needs to know about an MPS build of the project. */
internal data class PlannedBuild(
    val name: String,
    val isMain: Boolean,
    val buildSolutionDescriptor: File?,
    val buildFile: File?,
    val mpsProjectDirectory: File,
) : Serializable

/** A module make to register: one module cycle and how to make it. */
internal class PlannedMake(
    val cycle: ModuleCycle,
    val generatorOptions: GeneratorOptions,
    val javaLevel: String?,
)

/** Plans the module makes of the modules that the main [builds] list. */
internal fun planModuleMakes(
    builds: List<PlannedBuild>,
    pathVariables: Map<String, File>,
    files: MpsFiles,
): List<PlannedMake> {
    val sortedBuilds = builds.sortedBy { it.name }
    val modulesByBuild = linkedMapOf<String, List<ModuleDescriptor>>()
    val buildProjects = mutableMapOf<String, BuildProjectInfo>()
    for (build in sortedBuilds.filter { it.isMain }) {
        val buildProject = buildProject(build, pathVariables, files)
        buildProjects[build.name] = buildProject
        modulesByBuild[build.name] = buildProject.modules
            .map { files.moduleDescriptor(it.descriptor, "module ${it.name} of build ${build.name}") }
    }

    val cycles = planModuleCycles(modulesByBuild, projectModules(sortedBuilds, files))
    return cycles.map { cycle ->
        val buildProject = buildProjects.getValue(cycle.buildName)
        PlannedMake(cycle, buildProject.generatorOptions, buildProject.javaLevel)
    }
}

/** The make that generates the build scripts of the builds. */
internal class BuildScriptMake(
    /** The build solutions and the modules of the MPS project they need, except those [madeSeparately]. */
    val targets: List<ModuleDescriptor>,
    /** Modules the make needs loaded, other than [targets]. */
    val closure: List<ModuleDescriptor>,
    /** Modules that the build solutions need and that module makes of their own make, by UUID. */
    val madeSeparately: Set<String>,
    /** The build scripts that the make generates. */
    val buildFiles: List<File>,
)

/**
 * Plans the make of the build solutions of [builds], which generates their build scripts. Modules in [madeSeparately]
 * (UUIDs) are made by module makes of their own and only loaded.
 */
internal fun planBuildScriptMake(builds: List<PlannedBuild>, madeSeparately: Set<String>, files: MpsFiles): BuildScriptMake {
    val sortedBuilds = builds.sortedBy { it.name }
    val solutions = linkedMapOf<String, ModuleDescriptor>()
    val buildFiles = mutableListOf<File>()
    for (build in sortedBuilds) {
        val solution = files.moduleDescriptor(buildSolutionDescriptor(build), "build solution of build ${build.name}")
        solutions.putIfAbsent(solution.uuid, solution)
        if (solution.uuid !in madeSeparately) buildFiles.addAll(listOfNotNull(build.buildFile))
    }

    val modules = linkedMapOf<String, ModuleDescriptor>()
    projectModules(sortedBuilds, files).forEach { modules.putIfAbsent(it.uuid, it) }
    solutions.values.forEach { modules.putIfAbsent(it.uuid, it) }
    val graph = ModuleDependencyGraph(modules.values)
    val needed = (solutions.keys + graph.reachableFrom(solutions.keys)).map(modules::getValue)

    val targets = needed.filter { it.uuid !in madeSeparately && it.isMade() }.sortedBy { it.name }
    return BuildScriptMake(
        targets = targets,
        closure = needed - targets.toSet(),
        madeSeparately = needed.map { it.uuid }.filter { it in madeSeparately }.toSet(),
        buildFiles = buildFiles,
    )
}

private fun projectModules(builds: List<PlannedBuild>, files: MpsFiles) =
    builds.map { it.mpsProjectDirectory }.distinct().flatMap(files::projectModules)

private fun buildSolutionDescriptor(build: PlannedBuild): File {
    val file = build.buildSolutionDescriptor ?: throw GradleException("Build ${build.name} has no buildSolutionDescriptor.")
    if (!file.isFile) throw GradleException("Descriptor of build solution of build ${build.name} not found: ${file.path}")
    return file
}

/** The build project of the build solution of [build] that generates the build's `buildFile`. */
private fun buildProject(build: PlannedBuild, pathVariables: Map<String, File>, files: MpsFiles): BuildProjectInfo {
    val solutionDescriptor = buildSolutionDescriptor(build)
    val buildFile = build.buildFile?.normalize() ?: throw GradleException("Build ${build.name} has no buildFile.")
    val solution = files.moduleDescriptor(solutionDescriptor, "build solution of build ${build.name}")
    val projects = files.buildProjects(solution, pathVariables)
    return projects.firstOrNull { it.buildFile == buildFile } ?: throw GradleException(
        "None of the build projects in the models of ${solutionDescriptor.path} generates ${buildFile.path}, the " +
                "buildFile of build ${build.name}. Build projects found: " +
                projects.joinToString { "${it.name} (${it.buildFile.path})" }.ifEmpty { "none" }
    )
}
