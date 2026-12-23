package com.specificlanguages.mps

import javax.inject.Inject
import org.gradle.api.Named
import org.gradle.api.Task
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.ProjectLayout
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.TaskProvider

abstract class MpsBuild(
    /**
     * The lifecycle task that generates and compiles the modules of the MPS build. It depends on a task that forks Ant
     * to run the `generate` target of [antBuildScript] or, if the Gradle project opted in with
     * [MpsExtension.makeModulesSeparately], on the make tasks of the MPS build.
     */
    val generateTask: TaskProvider<Task>,
    /** The task that forks Ant to run the `generate` target of [antBuildScript]. */
    internal val antGenerateTask: TaskProvider<RunAnt>,
) : Named {

    @get:Inject protected abstract val layout: ProjectLayout

    /** The MPS project that contains the build solution */
    abstract val mpsProjectDirectory: DirectoryProperty

    /** Tasks that perform this MPS build's generate step (`antGenerate<Name>` by default, make tasks once opted in). */
    internal abstract val generateStepTasks: ListProperty<Any>

    init {
        mpsProjectDirectory.convention(layout.projectDirectory)
        generateStepTasks.convention(listOf(antGenerateTask))
        buildSolutionDescriptor.finalizeValueOnRead()
        antBuildScript.finalizeValueOnRead()
    }

    /** The .msd file of the build solution. */
    abstract val buildSolutionDescriptor: RegularFileProperty

    /** The Ant build script generated from the MPS build project. */
    abstract val antBuildScript: RegularFileProperty

    /**
     * The artifacts directory where the MPS build places its artifacts. Typically
     * `$buildDir/artifacts/[mps-build-project-name]`. `build.layout` Ant property will be set to this directory.
     */
    abstract val artifactsDirectory: DirectoryProperty

    /**
     * Other MPS builds that this MPS build depends on. This translates to the dependency on the
     * [assemble task][MainBuild.assembleTask] of the corresponding MPS build.
     */
    abstract val dependencies: SetProperty<MainBuild>

    fun dependsOn(vararg builds: MainBuild) {
        dependencies.addAll(*builds)
    }

    internal abstract fun antTasks(): List<TaskProvider<out RunAnt>>
}

abstract class MainBuild
@Inject
constructor(
    generateTask: TaskProvider<Task>,
    antGenerateTask: TaskProvider<RunAnt>,
    /** The task that forks Ant to run the `clean` and `assemble` targets of [antBuildScript], in that order. */
    val assembleTask: TaskProvider<out RunAnt>,
) : MpsBuild(generateTask, antGenerateTask) {

    /**
     * Indicates whether the MPS build is internal or published (packaged). Published MPS builds have their artifacts
     * included in the zip produced by the `zip` task and published by `components["mps"]`. By default, all main MPS
     * builds are published.
     */
    abstract val published: Property<Boolean>

    init {
        published.convention(true)
        published.finalizeValueOnRead()
    }

    override fun antTasks(): List<TaskProvider<out RunAnt>> = listOf(antGenerateTask, assembleTask)
}

abstract class TestBuild
@Inject
constructor(
    generateTask: TaskProvider<Task>,
    antGenerateTask: TaskProvider<RunAnt>,
    /**
     * The task that forks Ant to run the `clean` and `check` targets of [antBuildScript], in that order. In
     * MPS-generated Ant build scripts `check` depends on `assemble` and it is not possible to run `check` alone.
     */
    val assembleAndCheckTask: TaskProvider<out RunAnt>,
) : MpsBuild(generateTask, antGenerateTask) {
    override fun antTasks(): List<TaskProvider<out RunAnt>> = listOf(antGenerateTask, assembleAndCheckTask)
}
