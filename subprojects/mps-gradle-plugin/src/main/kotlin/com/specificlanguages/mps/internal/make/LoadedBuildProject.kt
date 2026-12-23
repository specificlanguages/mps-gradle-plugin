package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.BuildProjectDeps
import java.nio.file.Path

/**
 * An MPS build project ([BuildProjectDeps]) paired with the build solution directory that owns it, so its relative
 * paths can be resolved.
 */
internal data class LoadedBuildProject(val buildSolutionDirectory: Path, val deps: BuildProjectDeps) {
    val name: String
        get() = deps.name()

    val antBuildScript: Path
        get() = deps.antBuildScript(buildSolutionDirectory)

    val useMakeTask: Boolean
        get() = deps.useMakeTask()

    val unknownConcepts: List<String>
        get() = deps.unknownConcepts()

    fun listedModules(pathVariables: Map<String, Path>) =
        deps.resolveListedModules(buildSolutionDirectory, pathVariables)

    fun buildInputs(pathVariables: Map<String, Path>, externallyTrackedMacros: Set<String>) =
        deps.resolveBuildInputs(buildSolutionDirectory, pathVariables, externallyTrackedMacros)

    fun testReportFiles(pathVariables: Map<String, Path>) =
        deps.resolveTestReportFiles(buildSolutionDirectory, pathVariables)
}
