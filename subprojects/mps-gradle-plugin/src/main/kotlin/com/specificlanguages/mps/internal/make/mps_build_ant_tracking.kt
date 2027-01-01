package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsExtension
import com.specificlanguages.mps.RunAnt
import com.specificlanguages.mps.TestBuild
import com.specificlanguages.mps.deps.ResolvedBuildInput
import java.util.concurrent.Callable
import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.gradle.api.logging.Logger
import org.gradle.api.model.ObjectFactory
import org.gradle.api.tasks.PathSensitivity

/**
 * Declares incremental inputs and outputs on `assemble<Name>` (for [MainBuild]) and `check<Name>` (for [TestBuild])
 * from [trackingByBuild] so Gradle can mark unchanged tasks `UP-TO-DATE` while keeping [RunAnt]
 * `@DisableCachingByDefault`.
 */
internal fun Project.configureMpsBuildAntTaskTracking(
    mps: MpsExtension,
    trackingByBuild: Map<String, MpsBuildAntTracking>,
    ignoredBuildConcepts: Set<String>,
    mpsDistribution: FileCollection,
    sources: SourceFileCollections,
) {
    val warnedConcepts = mutableSetOf<String>()
    for (build in mps.builds) {
        val tracking = trackingByBuild[build.name] ?: continue
        warnUnknownBuildConcepts(build.name, tracking.unknownConcepts, ignoredBuildConcepts, warnedConcepts, logger)
        when (build) {
            is MainBuild ->
                build.assembleTask.configure {
                    declareMpsBuildAntInputs(tracking, mpsDistribution, mps.bundledDependencies, sources, objects)
                    outputs.dir(build.artifactsDirectory).withPropertyName("artifactsDirectory")
                }
            is TestBuild ->
                if (tracking.testReportFiles.isNotEmpty()) {
                    build.assembleAndCheckTask.configure {
                        declareMpsBuildAntInputs(tracking, mpsDistribution, mps.bundledDependencies, sources, objects)
                        tracking.testReportFiles.forEachIndexed { index, file ->
                            outputs.file(file).withPropertyName("testReport$index")
                        }
                    }
                }
        }
    }
}

private fun warnUnknownBuildConcepts(
    buildName: String,
    unknownConcepts: List<String>,
    ignoredBuildConcepts: Set<String>,
    warnedConcepts: MutableSet<String>,
    logger: Logger,
) {
    for (concept in unknownConcepts) {
        if (concept !in ignoredBuildConcepts && warnedConcepts.add(concept)) {
            logger.warn(
                "MPS build '{}' uses unrecognized concept '{}' in its MPS build project; ignoring it when tracking " +
                    "inputs of its Ant tasks. If this concept does not read extra files (or you declare its inputs " +
                    "manually), silence this warning with ignoreBuildConcepts(\"{}\") inside " +
                    "mps.caching { ... }.",
                buildName,
                concept,
                concept,
            )
        }
    }
}

private fun RunAnt.declareMpsBuildAntInputs(
    tracking: MpsBuildAntTracking,
    mpsDistribution: FileCollection,
    bundledDependencies: Collection<BundledDependency>,
    sources: SourceFileCollections,
    objects: ObjectFactory,
) {
    dependsOn(Callable { tracking.bundledDependencyTasks(bundledDependencies) })
    inputs.files(mpsDistribution).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("mpsDistribution")
    inputs
        .files(artifactsDirectories)
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("artifactsDirectoriesContents")
    inputs
        .files(tracking.moduleDescriptors)
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("listedModuleDescriptors")
    inputs
        .files(tracking.moduleSources.map(sources::of))
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("listedModuleSources")
    inputs
        .files(tracking.moduleOutputs)
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("listedModuleOutputs")
    inputs
        .files(
            tracking.buildInputs.map { input ->
                when (input) {
                    is ResolvedBuildInput.SingleFile -> input.path().toFile()
                    is ResolvedBuildInput.Fileset ->
                        objects.fileTree().from(input.directory().toFile()).apply {
                            if (input.includes().isNotEmpty()) include(input.includes())
                            if (input.excludes().isNotEmpty()) exclude(input.excludes())
                        }
                }
            }
        )
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("buildProjectInputs")
}
