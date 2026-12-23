package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.deps.NodeReference
import com.specificlanguages.mps.internal.make.LoadedBuildProject
import org.gradle.api.GradleException

/**
 * Tracks MPS builds derived by [populateMpsBuildsFromBuildSolutions] across calls so duplicate MPS build project
 * references are rejected and cross-call `BuildProjectDependency` edges are wired in either call order.
 */
internal class DerivedBuildRegistry {
    private val buildsByReference = mutableMapOf<NodeReference, MpsBuild>()
    private val derivedBuilds = mutableListOf<DerivedBuild>()

    fun register(buildProject: LoadedBuildProject, create: () -> MpsBuild) {
        val ref = buildProject.deps.reference()
        val existing = buildsByReference[ref]
        if (existing != null) {
            throw GradleException(
                "Duplicate MPS build project reference $ref " +
                    "(already registered for MPS build '${existing.name}', also found for '${buildProject.name}')."
            )
        }
        val build = create()
        buildsByReference[ref] = build
        derivedBuilds.add(DerivedBuild(build, buildProject))
    }

    fun remove(build: MpsBuild) {
        buildsByReference.values.removeIf { it === build }
        derivedBuilds.removeIf { it.build === build }
    }

    fun wireDependencies() {
        for (derived in derivedBuilds) {
            wireBuildDependencies(derived, buildsByReference)
        }
    }
}

private class DerivedBuild(
    val build: MpsBuild,
    val buildProject: LoadedBuildProject,
    val wiredTargets: MutableSet<NodeReference> = mutableSetOf(),
)

private fun wireBuildDependencies(
    derived: DerivedBuild,
    buildsByReference: Map<NodeReference, MpsBuild>,
) {
    val build = derived.build
    val dependencies =
        derived.buildProject.deps.dependencies().mapNotNull { targetRef ->
            if (targetRef in derived.wiredTargets) return@mapNotNull null
            val target = buildsByReference[targetRef] ?: return@mapNotNull null
            if (target === build) {
                throw GradleException("MPS build '${build.name}' depends on itself.")
            }
            if (target !is MainBuild) {
                throw GradleException(
                    "MPS build '${build.name}' depends on '${target.name}', which is a TestBuild. " +
                        "An MPS build can only depend on a MainBuild."
                )
            }
            derived.wiredTargets.add(targetRef)
            target
        }
    if (dependencies.isNotEmpty()) {
        build.dependsOn(*dependencies.toTypedArray())
    }
}
