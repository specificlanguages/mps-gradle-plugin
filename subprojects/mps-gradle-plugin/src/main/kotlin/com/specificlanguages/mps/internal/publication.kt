package com.specificlanguages.mps.internal

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsAttributes
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.internal.make.BuildSolutions
import com.specificlanguages.mps.internal.make.MAKE_BUILD_SOLUTIONS_USING_WORKER_TASK_NAME
import com.specificlanguages.mps.internal.make.MakeTaskPlan
import com.specificlanguages.mps.internal.make.ModuleVariant
import java.io.File
import java.util.Date
import java.util.HexFormat
import java.util.concurrent.ConcurrentHashMap
import org.gradle.api.DomainObjectCollection
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.artifacts.ConsumableConfiguration
import org.gradle.api.artifacts.PublishArtifact
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.component.SoftwareComponentFactory
import org.gradle.api.file.FileCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.TaskDependency
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.bundling.Zip
import org.gradle.language.base.plugins.LifecycleBasePlugin

private const val ARTIFACT_DIRECTORIES_VARIANT = "artifactDirectories"
private const val BUILD_SOLUTIONS_VARIANT = "buildSolutions"

/**
 * The artifact type of the sources of build solutions and of the modules that they depend on, which other Gradle
 * projects load as source modules: their descriptors, model roots and Java libraries.
 */
private const val BUILD_SOLUTION_ARTIFACT_TYPE = "mps-build-solution"

private const val MODULE_OUTPUT_ARTIFACT_TYPE = "mps-module-output"

/**
 * Packages the published main builds of [mpsBuilds] into the `zip` task and publishes the zip through `apiElements`,
 * with `api` of [libraries] as its dependencies, and as the `mps` component. Other Gradle projects of the Gradle build
 * get the artifacts directories, build solutions, and per-module outputs of the published main builds through secondary
 * variants of `apiElements`, which are not published.
 */
@Suppress("UnstableApiUsage")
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

    registerMpsComponent(apiElements, softwareComponentFactory)
    return apiElements
}

/**
 * Updates the secondary variants of [apiElements] once the Gradle project opts into `makeModulesSeparately()`: marks
 * `artifactDirectories` and `buildSolutions` as making modules separately, populates `buildSolutions` from [plan], and
 * registers the per-module `mpsModule_*` variants.
 */
@Suppress("UnstableApiUsage")
internal fun Project.enableMakingModulesSeparatelyInPublication(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    plan: MakeTaskPlan,
    mpsBuilds: Collection<MpsBuild>,
    libraries: MpsLibraries,
    bundledDependencies: DomainObjectCollection<BundledDependency>,
) {
    markVariantMakesModulesSeparately(apiElements, ARTIFACT_DIRECTORIES_VARIANT, true)
    markVariantMakesModulesSeparately(apiElements, BUILD_SOLUTIONS_VARIANT, true)
    populateBuildSolutionsVariant(apiElements, mpsBuilds, plan.buildSolutions, bundledDependencies)
    addModuleOutputsVariants(apiElements, plan.moduleVariants, libraries, bundledDependencies)
}

private fun Project.registerZipTask(mpsBuilds: DomainObjectCollection<MpsBuild>): TaskProvider<Zip> =
    tasks.register("zip", Zip::class.java) {
        this.group = LifecycleBasePlugin.BUILD_GROUP
        this.description = "Packages the artifacts of all main published MPS builds into a ZIP archive."

        fun addToZipIfPublished(build: MainBuild) {
            val published = build.published

            dependsOn(published.map { if (it) build.assembleTask else emptyList<Task>() })

            into(
                published.flatMap {
                    if (it) build.artifactsDirectory.locationOnly.map { dir -> dir.asFile.name }
                    else providers.provider { "" }
                }
            ) {
                from(published.map { if (it) build.artifactsDirectory else emptyList<File>() })
            }
        }

        mpsBuilds.withType(MainBuild::class.java).all { addToZipIfPublished(this) }
    }

@Suppress("UnstableApiUsage")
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
 * Adds a secondary variant to [apiElements] that exposes the artifacts directories of published main MPS builds instead
 * of the zip, for other Gradle projects that depend on this one. The variant must not be published because its
 * artifacts are directories.
 */
@Suppress("UnstableApiUsage")
private fun registerArtifactDirectoriesVariant(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    providers: ProviderFactory,
) {
    apiElements.configure {
        outgoing.variants.create(ARTIFACT_DIRECTORIES_VARIANT) {
            attributes.attribute(MpsAttributes.CONTENTS, MpsAttributes.CONTENTS_ARTIFACTS)
            attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
            artifacts.addAllLater(
                providers.provider {
                    mpsBuilds
                        .withType(MainBuild::class.java)
                        .filter { it.published.get() }
                        .map(::MainBuildArtifactsDirectory)
                }
            )
        }
    }
    markVariantMakesModulesSeparately(apiElements, ARTIFACT_DIRECTORIES_VARIANT, false)
}

/**
 * Registers the empty `buildSolutions` secondary variant on [apiElements] (marked as not making modules separately).
 * Its artifacts are populated by [populateBuildSolutionsVariant] if the Gradle project opts into
 * `makeModulesSeparately()`. The variant must not be published because its artifacts are files of the Gradle project's
 * sources.
 */
@Suppress("UnstableApiUsage")
private fun registerBuildSolutionsVariant(apiElements: NamedDomainObjectProvider<ConsumableConfiguration>) {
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
 * that depend on this one and load these modules as source modules. The files are the exports of [buildSolutions] for
 * the published main builds among [mpsBuilds]. The artifacts are built by the tasks that resolve [bundledDependencies],
 * because the MPS build projects in the build solutions refer to their files.
 *
 * Known to be incomplete: loading a module as a source module also needs the languages that its models use, with their
 * compiled classes and runtimes, as in the design-time closure of the MPS build language
 * (MPSModulesClosure.designtimeClosure). These languages are not among the exports, so a consumer can't load a
 * published module that uses a language of this Gradle project. Publishing them needs the classes that the make tasks
 * of this Gradle project build.
 */
@Suppress("UnstableApiUsage")
private fun populateBuildSolutionsVariant(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    mpsBuilds: Collection<MpsBuild>,
    buildSolutions: BuildSolutions,
    bundledDependencies: DomainObjectCollection<BundledDependency>,
) {
    apiElements.configure {
        outgoing.variants.named(BUILD_SOLUTIONS_VARIANT) {
            val resolveDependencies = TaskDependency { bundledDependencies.map { it.resolveTask.get() }.toSet() }
            for (file in buildSolutions.exports(publishedBuildSolutionDescriptors(mpsBuilds))) {
                artifacts.add(FilePublishArtifact(file, BUILD_SOLUTION_ARTIFACT_TYPE, resolveDependencies))
            }
        }
    }
}

/** The build solution descriptors of the published main builds among [mpsBuilds]. */
private fun publishedBuildSolutionDescriptors(mpsBuilds: Collection<MpsBuild>): List<File> =
    mpsBuilds.filter { it is MainBuild && it.published.get() }.map { it.buildSolutionDescriptor.get().asFile }

/**
 * Adds one secondary variant to [apiElements] per module in [moduleVariants]. Each variant exposes the descriptors,
 * sources and make outputs of the module and its export closure, and forwards matching outputs from upstream Gradle
 * project dependencies for transitive 3+ Gradle project chains.
 */
@Suppress("UnstableApiUsage")
private fun Project.addModuleOutputsVariants(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    moduleVariants: List<ModuleVariant>,
    libraries: MpsLibraries,
    bundledDependencies: DomainObjectCollection<BundledDependency>,
) {
    val forwardedCache = ConcurrentHashMap<ModuleId, Lazy<Pair<Set<File>, FileCollection>>>()
    apiElements.configure {
        for (variant in moduleVariants) {
            outgoing.variants.create(moduleVariantName(variant.moduleId)) {
                description.set(
                    "Outputs and sources of MPS module ${variant.moduleName} (${variant.moduleId.value()})."
                )
                attributes.attribute(MpsAttributes.CONTENTS, MPS_CONTENTS_MODULE_OUTPUTS)
                attributes.attribute(MPS_MODULE_ATTRIBUTE, variant.moduleId.value())
                val ownBuildDependencies = TaskDependency {
                    buildSet {
                        for (taskName in variant.makeTaskNames) add(tasks.named(taskName).get())
                        if (variant.includesBuildSolutions)
                            add(tasks.named(MAKE_BUILD_SOLUTIONS_USING_WORKER_TASK_NAME).get())
                        for (resolveTask in variant.bundledDependencyTasks(bundledDependencies)) {
                            add(resolveTask.get())
                        }
                    }
                }
                for (file in variant.files) {
                    artifacts.add(FilePublishArtifact(file, MODULE_OUTPUT_ARTIFACT_TYPE, ownBuildDependencies))
                }
                if (variant.externalModuleIds.isNotEmpty()) {
                    val forwarded: List<PublishArtifact> by lazy {
                        forwardedModuleArtifacts(variant, libraries, objects, forwardedCache)
                    }
                    artifacts.addAllLater(providers.provider { forwarded })
                }
            }
        }
    }
}

private fun forwardedModuleArtifacts(
    variant: ModuleVariant,
    libraries: MpsLibraries,
    objects: ObjectFactory,
    forwardedCache: ConcurrentHashMap<ModuleId, Lazy<Pair<Set<File>, FileCollection>>>,
): List<PublishArtifact> {
    if (!libraries.hasExportedGradleProjectDependencies()) return emptyList()
    val files = linkedSetOf<File>()
    val views = mutableListOf<FileCollection>()
    for (externalId in variant.externalModuleIds) {
        val (resolvedFiles, view) =
            forwardedCache
                .computeIfAbsent(externalId) {
                    lazy {
                        val view = libraries.exportedGradleProjectDependencyModuleOutputs(externalId).get()
                        view.files to view
                    }
                }
                .value
        if (resolvedFiles.isNotEmpty()) {
            files.addAll(resolvedFiles)
            views.add(view)
        }
    }
    return if (files.isEmpty()) {
        emptyList()
    } else {
        val unionDependencies = objects.fileCollection().from(views).buildDependencies
        files.map { FilePublishArtifact(it, MODULE_OUTPUT_ARTIFACT_TYPE, unionDependencies) }
    }
}

private fun moduleVariantName(moduleId: ModuleId): String = buildString {
    val hex = HexFormat.of().withUpperCase()
    append("mpsModule_")
    for (byte in moduleId.value().toByteArray(Charsets.UTF_8)) {
        when (val ch = byte.toInt().toChar()) {
            in 'A'..'Z',
            in 'a'..'z',
            in '0'..'9',
            '_',
            '-' -> append(ch)
            else -> {
                append('%')
                append(hex.toHexDigits(byte))
            }
        }
    }
}

/** Marks the secondary variant [variantName] of [apiElements] with [MPS_MAKES_MODULES_SEPARATELY_ATTRIBUTE]. */
@Suppress("UnstableApiUsage")
private fun markVariantMakesModulesSeparately(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    variantName: String,
    makesModulesSeparately: Boolean,
) {
    val value = if (makesModulesSeparately) MPS_MAKES_MODULES_SEPARATELY_TRUE else MPS_MAKES_MODULES_SEPARATELY_FALSE
    apiElements.configure {
        outgoing.variants.named(variantName) { attributes.attribute(MPS_MAKES_MODULES_SEPARATELY_ATTRIBUTE, value) }
    }
}

/**
 * The artifacts directory of a main MPS build, built by its `assemble` task.
 *
 * `ConfigurationVariant.artifact(...)` would create and configure the artifact for us, but it adds the artifact
 * immediately, so it would have to be called once [MainBuild.published] is known. That is not the case in
 * `mps.builds.all { ... }`: `create(name) { ... }` adds an MPS build to the container before running its configuration
 * block. Implementing [PublishArtifact] lets [registerArtifactDirectoriesVariant] add the artifacts lazily through
 * `addAllLater`. Gradle's own plugins use the internal `LazyPublishArtifact` class for the same purpose.
 */
private class MainBuildArtifactsDirectory(private val build: MainBuild) : PublishArtifact {
    override fun getName(): String = file.name

    override fun getExtension(): String = ""

    override fun getType(): String = ArtifactTypeDefinition.DIRECTORY_TYPE

    override fun getClassifier(): String? = null

    override fun getFile(): File = build.artifactsDirectory.locationOnly.get().asFile

    override fun getDate(): Date? = null

    override fun getBuildDependencies(): TaskDependency = TaskDependency { setOf(build.assembleTask.get()) }
}
