package com.specificlanguages.mps.internal

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.internal.make.MakeTaskPlan
import java.io.File
import java.util.Date
import org.gradle.api.DomainObjectCollection
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.artifacts.ConsumableConfiguration
import org.gradle.api.artifacts.PublishArtifact
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskDependency

internal const val BUILD_SOLUTIONS_VARIANT = "buildSolutions"

/**
 * The artifact type of the sources of build solutions and of the modules that they depend on, which other projects load
 * as source modules: their descriptors, model roots and Java libraries. [isModuleDescriptor] tells the descriptors
 * apart.
 */
internal const val BUILD_SOLUTION_ARTIFACT_TYPE = "mps-build-solution"

private val MODULE_DESCRIPTOR_EXTENSIONS = setOf("msd", "mpl", "devkit")

/** Whether [file] is a module descriptor, by its extension, whether or not it exists. */
internal fun isModuleDescriptor(file: File): Boolean = file.extension in MODULE_DESCRIPTOR_EXTENSIONS

/**
 * Adds a secondary variant to [apiElements] that exposes the sources of the build solutions of published main builds
 * and of the modules of the Gradle project that loading them needs, for other projects that depend on this one and load
 * these modules as source modules. The files are the exports of the build solution make task of [plan] for the
 * published main builds among [mpsBuilds]. The artifacts are built by the tasks that resolve [bundledDependencies],
 * because the MPS build projects in the build solutions refer to their files. The variant must not be published because
 * its artifacts are files of the project's sources.
 *
 * Known to be incomplete: loading a module as a source module also needs the languages that its models use, with their
 * compiled classes and runtimes, as in the design-time closure of the MPS build language
 * (MPSModulesClosure.designtimeClosure). These languages are not among the exports, so a consumer can't load a
 * published module that uses a language of this Gradle project. Publishing them needs the classes that the make tasks
 * of this project build.
 */
internal fun registerBuildSolutionsVariant(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    mpsBuilds: Collection<MpsBuild>,
    plan: Provider<MakeTaskPlan>,
    bundledDependencies: DomainObjectCollection<BundledDependency>,
) {
    apiElements.configure {
        outgoing.variants.create(BUILD_SOLUTIONS_VARIANT) {
            attributes.attribute(MPS_CONTENTS_ATTRIBUTE, MPS_CONTENTS_BUILD_SOLUTIONS)
            artifacts.addAllLater(
                plan.map { plan ->
                    plan.buildSolutionMakeTask.exports(publishedBuildSolutionDescriptors(mpsBuilds)).map { file ->
                        SourceArtifact(file, bundledDependencies)
                    }
                }
            )
        }
    }
}

/** The build solution descriptors of the published main builds among [mpsBuilds]. */
private fun publishedBuildSolutionDescriptors(mpsBuilds: Collection<MpsBuild>): List<File> =
    mpsBuilds.filter { it is MainBuild && it.published.get() }.map { it.buildSolutionDescriptor.get().asFile }

/** A file or directory of the project's sources. Added lazily for the same reason as [BuildArtifactsDirectory]. */
private class SourceArtifact(
    private val file: File,
    private val bundledDependencies: DomainObjectCollection<BundledDependency>,
) : PublishArtifact {
    override fun getName(): String = file.nameWithoutExtension

    override fun getExtension(): String = file.extension

    override fun getType(): String = BUILD_SOLUTION_ARTIFACT_TYPE

    override fun getClassifier(): String? = null

    override fun getFile(): File = file

    override fun getDate(): Date? = null

    override fun getBuildDependencies(): TaskDependency = TaskDependency {
        bundledDependencies.map { it.resolveTask.get() }.toSet()
    }
}
