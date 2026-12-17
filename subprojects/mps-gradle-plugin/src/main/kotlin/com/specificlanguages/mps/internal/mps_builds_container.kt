package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.RunAnt
import com.specificlanguages.mps.TestBuild
import org.gradle.api.NamedDomainObjectFactory
import org.gradle.api.PolymorphicDomainObjectContainer
import org.gradle.api.model.ObjectFactory
import org.gradle.api.tasks.TaskContainer
import org.gradle.api.tasks.TaskProvider

internal fun createMpsBuildsContainer(
    objects: ObjectFactory,
    tasks: TaskContainer,
): PolymorphicDomainObjectContainer<MpsBuild> {
    val mpsBuilds = objects.polymorphicDomainObjectContainer(MpsBuild::class.java)

    mpsBuilds.registerFactory(MainBuild::class.java, MainBuildFactory(objects, tasks))
    mpsBuilds.registerFactory(TestBuild::class.java, TestBuildFactory(objects, tasks))

    return mpsBuilds
}

private class MainBuildFactory(
    val objects: ObjectFactory,
    val tasks: TaskContainer,
) : NamedDomainObjectFactory<MainBuild> {
    override fun create(name: String): MainBuild {
        val generateTask = tasks.register("generate${capitalize(name)}")
        val assembleTask = tasks.register("assemble${capitalize(name)}", RunAnt::class.java)

        val antGenerateTask = tasks.register("antGenerate${capitalize(name)}", RunAnt::class.java)
        val build = objects.newInstance(MainBuild::class.java, name, generateTask, antGenerateTask, assembleTask)

        configureGenerateTasks(build)
        configureLayoutAntTask(build.assembleTask, build, "assemble")

        return build
    }
}

private class TestBuildFactory(
    val objects: ObjectFactory,
    val tasks: TaskContainer,
) : NamedDomainObjectFactory<TestBuild> {
    override fun create(name: String): TestBuild {
        val generateTask = tasks.register("generate${capitalize(name)}")
        val assembleAndCheckTask = tasks.register("check${capitalize(name)}", RunAnt::class.java)

        val antGenerateTask = tasks.register("antGenerate${capitalize(name)}", RunAnt::class.java)
        val build =
            objects.newInstance(TestBuild::class.java, name, generateTask, antGenerateTask, assembleAndCheckTask)

        configureGenerateTasks(build)
        configureLayoutAntTask(build.assembleAndCheckTask, build, "check")

        return build
    }
}

private fun configureGenerateTasks(build: MpsBuild) {
    build.generateTask.configure {
        group = "build"
        description = "Generates and compiles the modules of the '${build.name}' build."
    }

    configureAntTask(
        build.antGenerateTask,
        build,
        targets = listOf("generate"),
        description = "Runs 'generate' target of the '${build.name}' build.",
    )
}

private fun configureLayoutAntTask(task: TaskProvider<out RunAnt>, build: MpsBuild, target: String) {
    configureAntTask(
        task,
        build,
        targets = listOf("clean", target),
        description = "Runs 'clean' and '$target' targets of the '${build.name}' build.",
    ) {
        group = "build"
        dependsOn(build.generateTask)
        pathProperties.put("build.layout", build.artifactsDirectory.asFile)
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
