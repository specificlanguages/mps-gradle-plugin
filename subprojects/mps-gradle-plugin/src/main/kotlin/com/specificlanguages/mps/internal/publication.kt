package com.specificlanguages.mps.internal

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.internal.make.ModuleGraph
import java.io.File
import org.gradle.api.DomainObjectCollection
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ConsumableConfiguration
import org.gradle.api.artifacts.Dependency
import org.gradle.api.attributes.Usage
import org.gradle.api.component.SoftwareComponentFactory
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.bundling.Zip
import org.gradle.kotlin.dsl.get
import org.gradle.kotlin.dsl.named
import org.gradle.language.base.plugins.LifecycleBasePlugin

/**
 * Packages the published main builds of [mpsBuilds] into the `zip` task, which `assemble` runs, and publishes the zip
 * through `apiElements` and the `default` configuration, with [api] as its dependencies, and as the `mps` component.
 * Other Gradle projects of the Gradle build get the artifacts directories and the build solutions of the published main
 * builds through secondary variants of `apiElements`, which are not published.
 */
internal fun Project.configurePublication(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    api: Provider<out Configuration>,
    moduleGraph: Provider<ModuleGraph>,
    bundledDependencies: DomainObjectCollection<BundledDependency>,
    softwareComponentFactory: SoftwareComponentFactory,
) {
    val zipTask = registerZipTask(mpsBuilds)
    tasks.named(LifecycleBasePlugin.ASSEMBLE_TASK_NAME) {
        dependsOn(zipTask)
    }

    val apiElements =
        configurations.consumable(ConfigurationNames.API_ELEMENTS) {
            extendsFrom(api.get())
            outgoing.artifact(zipTask)
            attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class, Usage.JAVA_API))
        }
    registerArtifactDirectoriesVariant(apiElements, mpsBuilds, providers, dependencies.attributesSchema)
    registerBuildSolutionsVariant(apiElements, mpsBuilds, moduleGraph, bundledDependencies)

    configurations[Dependency.DEFAULT_CONFIGURATION].apply {
        extendsFrom(apiElements.get())
        outgoing.artifact(zipTask)
    }

    registerMpsComponent(apiElements, softwareComponentFactory)
}

private fun Project.registerZipTask(mpsBuilds: DomainObjectCollection<MpsBuild>): TaskProvider<Zip> =
    tasks.register("zip", Zip::class.java) {
        this.group = LifecycleBasePlugin.BUILD_GROUP
        this.description = "Packages the artifacts of all main published MPS builds into a ZIP archive."

        fun addToZipIfPublished(build: MainBuild) {
            val task = this
            val published = build.published

            task.dependsOn(build.published.map { if (it) build.assembleTask else emptyList<Task>() })

            task.into(build.published.map { if (it) build.buildArtifactsDirectory.asFile.map(File::getName) else "" }) {
                from(
                    build.published.map {
                        if (it) build.buildArtifactsDirectory else project.layout.buildDirectory.dir("nonexistent")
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
    val unpublished = setOf(ARTIFACT_DIRECTORIES_VARIANT, BUILD_SOLUTIONS_VARIANT)
    mpsComponent.addVariantsFromConfiguration(apiElements.get()) {
        if (configurationVariant.name in unpublished) {
            skip()
        } else {
            mapToMavenScope("compile")
        }
    }
    components.add(mpsComponent)
}
