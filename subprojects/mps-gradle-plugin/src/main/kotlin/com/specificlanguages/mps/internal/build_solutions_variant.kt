package com.specificlanguages.mps.internal

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsAttributes
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.internal.make.BuildSolutionMakeTaskPlan
import java.io.File
import org.gradle.api.DomainObjectCollection
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.artifacts.ConsumableConfiguration
import org.gradle.api.provider.ProviderFactory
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
 * Registers the empty `buildSolutions` secondary variant on [apiElements] (marked as not making modules separately).
 * Its artifacts are populated by [populateBuildSolutionsVariant] if the Gradle project opts into
 * `makeModulesSeparately()`. The variant must not be published because its artifacts are files of the Gradle project's
 * sources.
 */
internal fun registerBuildSolutionsVariant(apiElements: NamedDomainObjectProvider<ConsumableConfiguration>) {
    apiElements.configure {
        outgoing.variants.create(BUILD_SOLUTIONS_VARIANT) {
            attributes.attribute(MpsAttributes.CONTENTS, MpsAttributes.CONTENTS_BUILD_SOLUTIONS)
        }
    }
    markVariantMakesModulesSeparately(apiElements, BUILD_SOLUTIONS_VARIANT, false)
}

/**
 * Populates the `buildSolutions` secondary variant of [apiElements] with the sources of the build solutions of
 * published main builds and of the modules of the Gradle project that loading them needs, for other Gradle projects
 * that depend on this one and load these modules as source modules. The files are the exports of [buildSolutionPlan]
 * for the published main builds among [mpsBuilds]. The artifacts are built by the tasks that resolve
 * [bundledDependencies], because the MPS build projects in the build solutions refer to their files.
 *
 * Known to be incomplete: loading a module as a source module also needs the languages that its models use, with their
 * compiled classes and runtimes, as in the design-time closure of the MPS build language
 * (MPSModulesClosure.designtimeClosure). These languages are not among the exports, so a consumer can't load a
 * published module that uses a language of this Gradle project. Publishing them needs the classes that the make tasks
 * of this project build.
 */
internal fun populateBuildSolutionsVariant(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    mpsBuilds: Collection<MpsBuild>,
    buildSolutionPlan: BuildSolutionMakeTaskPlan,
    bundledDependencies: DomainObjectCollection<BundledDependency>,
    providers: ProviderFactory,
) {
    markVariantMakesModulesSeparately(apiElements, BUILD_SOLUTIONS_VARIANT, true)
    apiElements.configure {
        outgoing.variants.named(BUILD_SOLUTIONS_VARIANT) {
            val resolveDependencies = TaskDependency { bundledDependencies.map { it.resolveTask.get() }.toSet() }
            artifacts.addAllLater(
                providers.provider {
                    buildSolutionPlan.exports(publishedBuildSolutionDescriptors(mpsBuilds)).map { file ->
                        FilePublishArtifact(file, BUILD_SOLUTION_ARTIFACT_TYPE, resolveDependencies)
                    }
                }
            )
        }
    }
}

/** The build solution descriptors of the published main builds among [mpsBuilds]. */
private fun publishedBuildSolutionDescriptors(mpsBuilds: Collection<MpsBuild>): List<File> =
    mpsBuilds.filter { it is MainBuild && it.published.get() }.map { it.buildSolutionDescriptor.get().asFile }
