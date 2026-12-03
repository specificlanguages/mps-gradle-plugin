package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.RunAnt
import com.specificlanguages.mps.TestBuild
import org.gradle.api.NamedDomainObjectFactory
import org.gradle.api.PolymorphicDomainObjectContainer
import org.gradle.api.model.ObjectFactory
import org.gradle.api.tasks.TaskContainer
import com.specificlanguages.mps.internal.modulemake.ModuleMakes
import java.util.concurrent.Callable

internal fun createMpsBuildsContainer(
    objects: ObjectFactory,
    tasks: TaskContainer,
    generateBuildScriptsTask: Any,
    moduleMakes: ModuleMakes
): PolymorphicDomainObjectContainer<MpsBuild> {
    val mpsBuilds = objects.polymorphicDomainObjectContainer(MpsBuild::class.java)

    mpsBuilds.registerFactory(MainBuild::class.java, MainBuildFactory(objects, tasks, generateBuildScriptsTask, moduleMakes))
    mpsBuilds.registerFactory(TestBuild::class.java, TestBuildFactory(objects, tasks, generateBuildScriptsTask, moduleMakes))

    return mpsBuilds
}

private class MainBuildFactory(
    val objects: ObjectFactory,
    val tasks: TaskContainer,
    val generateBuildScriptsTask: Any,
    val moduleMakes: ModuleMakes
) : NamedDomainObjectFactory<MainBuild> {
    override fun create(name: String): MainBuild {
        val generateTask = tasks.register("generate${capitalize(name)}")
        val assembleTask = tasks.register("assemble${capitalize(name)}", RunAnt::class.java)

        val build = objects.newInstance(MainBuild::class.java, name, generateTask, assembleTask)
        build.antGenerateTask = tasks.register("antGenerate${capitalize(name)}", RunAnt::class.java)

        configureGenerateTasks(build, generateBuildScriptsTask, moduleMakes)
        configureAssembleTask(build, generateBuildScriptsTask)

        return build
    }

}

private class TestBuildFactory(
    val objects: ObjectFactory,
    val tasks: TaskContainer,
    val generateBuildScriptsTask: Any,
    val moduleMakes: ModuleMakes
) : NamedDomainObjectFactory<TestBuild> {
    override fun create(name: String): TestBuild {
        val generateTask = tasks.register("generate${capitalize(name)}")
        val assembleAndCheckTask = tasks.register("check${capitalize(name)}", RunAnt::class.java)

        val build = objects.newInstance(TestBuild::class.java, name, generateTask, assembleAndCheckTask)
        build.antGenerateTask = tasks.register("antGenerate${capitalize(name)}", RunAnt::class.java)

        configureGenerateTasks(build, generateBuildScriptsTask, moduleMakes)
        configureAssembleAndCheckTask(build, generateBuildScriptsTask)

        return build
    }
}

private fun configureGenerateTasks(build: MpsBuild, generateBuildScriptsTask: Any, moduleMakes: ModuleMakes) {
    build.generateTask.configure {
        group = "build"
        description = "Generates and compiles the modules of the '${build.name}' build."
        dependsOn(Callable { moduleMakes.generateDependencies(build) })
    }

    build.antGenerateTask.configure {
        description = "Runs 'generate' target of the '${build.name}' build."
        dependsOn(generateBuildScriptsTask)

        buildFile.set(build.buildFile)
        targets.set(listOf("generate"))

        dependsOn(build.dependencies.map { it.map(MainBuild::assembleTask) })
    }
}

private fun configureAssembleTask(build: MainBuild, generateBuildScriptsTask: Any) {
    build.assembleTask.configure {
        group = "build"
        description = "Runs 'clean' and 'assemble' targets of the '${build.name}' build."
        dependsOn(build.generateTask)
        dependsOn(generateBuildScriptsTask)
        dependsOn(build.dependencies.map { it.map(MainBuild::assembleTask) })

        buildFile.set(build.buildFile)
        targets.set(listOf("clean", "assemble"))

        pathProperties.put("build.layout", build.buildArtifactsDirectory.asFile)
    }
}

private fun configureAssembleAndCheckTask(build: TestBuild, generateBuildScriptsTask: Any) {
    build.assembleAndCheckTask.configure {
        group = "build"
        description = "Runs 'clean' and 'check' targets of the '${build.name}' build."
        dependsOn(build.generateTask)
        dependsOn(generateBuildScriptsTask)
        dependsOn(build.dependencies.map { it.map(MainBuild::assembleTask) })

        buildFile.set(build.buildFile)
        targets.set(listOf("clean", "check"))

        pathProperties.put("build.layout", build.buildArtifactsDirectory.asFile)
    }
}
