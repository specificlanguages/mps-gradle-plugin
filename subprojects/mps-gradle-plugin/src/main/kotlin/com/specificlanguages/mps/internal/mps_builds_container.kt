package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.RunAnt
import com.specificlanguages.mps.TestBuild
import com.specificlanguages.mps.deps.ModuleDepsFile
import com.specificlanguages.mps.deps.NodeReference
import com.specificlanguages.mps.internal.make.LoadedBuildProject
import com.specificlanguages.mps.internal.make.ModuleDepsReader
import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.NamedDomainObjectFactory
import org.gradle.api.PolymorphicDomainObjectContainer
import org.gradle.api.file.ProjectLayout
import org.gradle.api.logging.Logger
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.tasks.TaskContainer
import org.gradle.api.tasks.TaskProvider

internal fun createMpsBuildsContainer(
    objects: ObjectFactory,
    tasks: TaskContainer,
    parallelismService: Provider<out BuildService<*>>,
): PolymorphicDomainObjectContainer<MpsBuild> {
    val mpsBuilds = objects.polymorphicDomainObjectContainer(MpsBuild::class.java)

    mpsBuilds.registerFactory(MainBuild::class.java, MainBuildFactory(objects, tasks, parallelismService))
    mpsBuilds.registerFactory(TestBuild::class.java, TestBuildFactory(objects, tasks, parallelismService))

    return mpsBuilds
}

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

/**
 * Populates [builds] from the `<descriptor>.deps.json` files of [descriptors]. Records every discovered MPS project
 * directory in [discoveredMpsProjects] and delegates missing `.deps.json` tracking to [moduleDepsReader] so
 * `updateModuleDeps` can run even before `.deps.json` files exist.
 */
internal fun populateMpsBuildsFromBuildSolutions(
    builds: PolymorphicDomainObjectContainer<MpsBuild>,
    derivedBuildRegistry: DerivedBuildRegistry,
    descriptors: Array<out Any>,
    layout: ProjectLayout,
    moduleDepsReader: ModuleDepsReader,
    discoveredMpsProjects: MutableSet<File>,
    logger: Logger,
) {
    val descriptorFiles = resolveBuildSolutionFiles(descriptors, layout)
    val settingsDir = layout.settingsDirectory.asFile.canonicalFile

    for (descriptor in descriptorFiles) {
        val mpsProjectDir = findMpsProjectDirectory(descriptor, settingsDir)
        if (mpsProjectDir != null) {
            discoveredMpsProjects.add(mpsProjectDir)
        }
        val module = moduleDepsReader.module(descriptor)
        if (module == null) {
            logger.warn(
                "Module deps file {} not found; skipping mps.buildsFromBuildSolutions() derivation. " +
                    "Run './gradlew updateModuleDeps' to generate it.",
                ModuleDepsFile.depsFileFor(descriptor.toPath()),
            )
            continue
        }
        val buildProjects = moduleDepsReader.buildProjectsOf(descriptor)
        if (buildProjects.isEmpty()) {
            logger.warn("Build solution {} contains no MPS build projects.", descriptor)
        }
        for (buildProject in buildProjects) {
            derivedBuildRegistry.register(buildProject) {
                createDerivedBuild(builds, buildProject, descriptor, mpsProjectDir, layout)
            }
        }
    }

    derivedBuildRegistry.wireDependencies()
}

private class DerivedBuild(
    val build: MpsBuild,
    val buildProject: LoadedBuildProject,
    val wiredTargets: MutableSet<NodeReference> = mutableSetOf(),
)

private fun resolveBuildSolutionFiles(descriptors: Array<out Any>, layout: ProjectLayout): List<File> {
    val files = layout.files(*descriptors).files.map { it.canonicalFile }.distinct()
    if (files.isEmpty()) {
        throw GradleException(
            "At least one build solution descriptor must be passed to mps.buildsFromBuildSolutions()."
        )
    }
    for (file in files) {
        val reason =
            when {
                !file.exists() -> "does not exist"
                !file.isFile -> "is not a file"
                else -> null
            }
        if (reason != null) throw GradleException("Build solution descriptor $file $reason.")
    }
    return files
}

private fun findMpsProjectDirectory(descriptor: File, settingsDir: File): File? {
    var dir: File? = descriptor.parentFile
    while (dir != null && dir.startsWith(settingsDir)) {
        if (dir.resolve(".mps").isDirectory) return dir
        dir = dir.parentFile
    }
    return null
}

private fun createDerivedBuild(
    builds: PolymorphicDomainObjectContainer<MpsBuild>,
    buildProject: LoadedBuildProject,
    descriptor: File,
    mpsProjectDir: File?,
    layout: ProjectLayout,
): MpsBuild {
    val buildType = if (buildProject.deps.testBuild()) TestBuild::class.java else MainBuild::class.java
    return builds.create(buildProject.name, buildType) {
        if (mpsProjectDir != null) {
            mpsProjectDirectory.convention(layout.projectDirectory.dir(mpsProjectDir.path))
        }
        buildSolutionDescriptor.convention(layout.projectDirectory.file(descriptor.path))
        antBuildScript.convention(layout.projectDirectory.file(buildProject.antBuildScript.toString()))
        artifactsDirectory.convention(layout.buildDirectory.dir("artifacts/${buildProject.name}"))
    }
}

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

private class MainBuildFactory(
    val objects: ObjectFactory,
    val tasks: TaskContainer,
    val parallelismService: Provider<out BuildService<*>>,
) : NamedDomainObjectFactory<MainBuild> {
    override fun create(name: String): MainBuild {
        val generateTask = tasks.register("generate${capitalize(name)}")
        val assembleTask = tasks.register("assemble${capitalize(name)}", RunAnt::class.java)

        val antGenerateTask = tasks.register("antGenerate${capitalize(name)}", RunAnt::class.java)
        val build = objects.newInstance(MainBuild::class.java, name, generateTask, antGenerateTask, assembleTask)

        configureGenerateTasks(build, parallelismService)
        configureLayoutAntTask(build.assembleTask, build, "assemble")

        return build
    }
}

private class TestBuildFactory(
    val objects: ObjectFactory,
    val tasks: TaskContainer,
    val parallelismService: Provider<out BuildService<*>>,
) : NamedDomainObjectFactory<TestBuild> {
    override fun create(name: String): TestBuild {
        val generateTask = tasks.register("generate${capitalize(name)}")
        val assembleAndCheckTask = tasks.register("check${capitalize(name)}", RunAnt::class.java)

        val antGenerateTask = tasks.register("antGenerate${capitalize(name)}", RunAnt::class.java)
        val build =
            objects.newInstance(TestBuild::class.java, name, generateTask, antGenerateTask, assembleAndCheckTask)

        configureGenerateTasks(build, parallelismService)
        configureLayoutAntTask(build.assembleAndCheckTask, build, "check") { usesService(parallelismService) }

        return build
    }
}

private fun configureGenerateTasks(build: MpsBuild, parallelismService: Provider<out BuildService<*>>) {
    build.generateTask.configure {
        group = "build"
        description = "Generates and compiles the modules of the '${build.name}' MPS build."
        dependsOn(build.generateStepTasks)
    }

    configureAntTask(
        build.antGenerateTask,
        build,
        targets = listOf("generate"),
        description = "Runs 'generate' target of the '${build.name}' MPS build.",
    ) {
        usesService(parallelismService)
    }
}

private fun configureLayoutAntTask(
    task: TaskProvider<out RunAnt>,
    build: MpsBuild,
    target: String,
    configure: RunAnt.() -> Unit = {},
) {
    configureAntTask(
        task,
        build,
        targets = listOf("clean", target),
        description = "Runs 'clean' and '$target' targets of the '${build.name}' MPS build.",
    ) {
        group = "build"
        dependsOn(build.generateTask)
        pathProperties.put("build.layout", build.artifactsDirectory.locationOnly.map { it.asFile })
        configure()
    }
}

private fun configureAntTask(
    task: TaskProvider<out RunAnt>,
    build: MpsBuild,
    targets: List<String>,
    description: String,
    configure: RunAnt.() -> Unit = {},
) {
    task.configure {
        this.description = description
        buildFile.set(build.antBuildScript)
        this.targets.set(targets)
        dependsOn(build.dependencies.map { it.map(MainBuild::assembleTask) })
        configure()
    }
}
