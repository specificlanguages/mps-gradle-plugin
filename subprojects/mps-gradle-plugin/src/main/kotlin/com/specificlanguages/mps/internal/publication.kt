package com.specificlanguages.mps.internal

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsAttributes
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.internal.make.MakeTaskPlan
import java.io.File
import java.util.Date
import org.gradle.api.DomainObjectCollection
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.artifacts.ConsumableConfiguration
import org.gradle.api.artifacts.Dependency
import org.gradle.api.artifacts.PublishArtifact
import org.gradle.api.component.SoftwareComponentFactory
import org.gradle.api.tasks.TaskDependency
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.bundling.Zip
import org.gradle.kotlin.dsl.get
import org.gradle.language.base.plugins.LifecycleBasePlugin

/**
 * Packages the published main builds of [mpsBuilds] into the `zip` task and publishes the zip through `apiElements` and
 * the `default` configuration, with `api` of [libraries] as its dependencies, and as the `mps` component. Other Gradle
 * projects of the Gradle build get the artifacts directories, build solutions, and per-module outputs of the published
 * main builds through secondary variants of `apiElements`, which are not published.
 */
internal fun Project.configurePublication(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    libraries: MpsLibraries,
    softwareComponentFactory: SoftwareComponentFactory,
): NamedDomainObjectProvider<ConsumableConfiguration> {
    val zipTask = registerZipTask(mpsBuilds)

    val apiElements =
        configurations.consumable(ConfigurationNames.API_ELEMENTS) {
            extendsFrom(libraries.api.get())
            outgoing.artifact(zipTask)
            attributes.attribute(MpsAttributes.CONTENTS, MpsAttributes.CONTENTS_ARTIFACTS)
        }
    registerArtifactDirectoriesVariant(apiElements, mpsBuilds, providers)
    registerBuildSolutionsVariant(apiElements)

    configurations[Dependency.DEFAULT_CONFIGURATION].apply {
        extendsFrom(apiElements.get())
        outgoing.artifact(zipTask)
    }

    registerMpsComponent(apiElements, softwareComponentFactory)
    return apiElements
}

/**
 * Updates the secondary variants of [apiElements] once the Gradle project opts into `makeModulesSeparately()`: marks
 * `artifactDirectories` and `buildSolutions` as making modules separately, populates `buildSolutions` from [plan], and
 * registers the per-module `mpsModule_*` variants.
 */
internal fun Project.enableMakingModulesSeparatelyInPublication(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    plan: MakeTaskPlan,
    mpsBuilds: Collection<MpsBuild>,
    libraries: MpsLibraries,
    bundledDependencies: DomainObjectCollection<BundledDependency>,
) {
    markVariantMakesModulesSeparately(apiElements, ARTIFACT_DIRECTORIES_VARIANT, true)
    populateBuildSolutionsVariant(apiElements, mpsBuilds, plan.buildSolutionPlan, bundledDependencies)
    addModuleOutputsVariants(apiElements, plan.moduleVariantPlans, libraries, bundledDependencies)
}

private fun Project.registerZipTask(mpsBuilds: DomainObjectCollection<MpsBuild>): TaskProvider<Zip> =
    tasks.register("zip", Zip::class.java) {
        this.group = LifecycleBasePlugin.BUILD_GROUP
        this.description = "Packages the artifacts of all main published MPS builds into a ZIP archive."

        fun addToZipIfPublished(build: MainBuild) {
            val task = this
            val published = build.published

            task.dependsOn(build.published.map { if (it) build.assembleTask else emptyList<Task>() })

            task.into(
                build.published.map {
                    if (it) build.artifactsDirectory.locationOnly.map { dir -> dir.asFile.name } else ""
                }
            ) {
                from(
                    build.published.map {
                        if (it) build.artifactsDirectory else project.layout.buildDirectory.dir("nonexistent")
                    }
                )
                exclude { !published.getOrElse(false) }
            }
        }

        mpsBuilds.withType(MainBuild::class.java).all { addToZipIfPublished(this) }
    }

private fun Project.registerMpsComponent(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    softwareComponentFactory: SoftwareComponentFactory,
) {
    val mpsComponent = softwareComponentFactory.adhoc("mps")
    val primaryVariantName = apiElements.name
    mpsComponent.addVariantsFromConfiguration(apiElements.get()) {
        if (configurationVariant.name != primaryVariantName) {
            skip()
        } else {
            mapToMavenScope("compile")
        }
    }
    components.add(mpsComponent)
}

/**
 * A secondary-variant artifact wrapping an existing file or directory [file] with artifact type [type] and task
 * dependencies [buildDependencies]. Used by variants added lazily through `addAllLater`.
 */
internal class FilePublishArtifact(
    private val file: File,
    private val type: String,
    private val buildDependencies: TaskDependency,
) : PublishArtifact {
    override fun getName(): String = file.nameWithoutExtension.ifEmpty { file.name }

    override fun getExtension(): String = file.extension

    override fun getType(): String = type

    override fun getClassifier(): String? = null

    override fun getFile(): File = file

    override fun getDate(): Date? = null

    override fun getBuildDependencies(): TaskDependency = buildDependencies
}
