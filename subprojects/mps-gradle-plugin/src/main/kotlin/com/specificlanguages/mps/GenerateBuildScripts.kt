package com.specificlanguages.mps

import com.specificlanguages.mps.internal.ParsingResult
import com.specificlanguages.mps.internal.readSolutionName
import de.itemis.mps.gradle.launcher.MpsBackendLauncher
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.file.RegularFile
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.process.ExecOperations
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import org.gradle.workers.WorkerExecutor
import java.io.File
import javax.inject.Inject

@UntrackedTask(because = "needs more information")
abstract class GenerateBuildScripts : DefaultTask() {

    @get:Internal("TODO")
    abstract val mpsHome: DirectoryProperty

    /**
     * Maps a project directory to a collection of build solution descriptors.
     */
    @get:Internal
    abstract val buildSolutionDescriptorsByProject: MapProperty<Directory, List<RegularFile>>

    @get:Classpath
    abstract val generateBackendClasspath: ConfigurableFileCollection

    @get:Nested
    abstract val javaLauncher: Property<JavaLauncher>

    @get:Internal("not considered inputs")
    abstract val pathVariables: MapProperty<String, File>

    /**
     * Environment variables for the forked JVM. Defaults to the environment of the current process.
     */
    @get:Internal
    abstract val environment: MapProperty<String, String>

    init {
        environment.putAll(project.providers.environmentVariablesPrefixedBy(""))
    }

    @get:Inject
    protected abstract val workerExecutor: WorkerExecutor

    /**
     * Runs MPS in a work item that the task doesn't wait for, so that Gradle can run other tasks of the project, such
     * as module makes, at the same time.
     */
    @TaskAction
    fun make() {
        temporaryDir.deleteRecursively()

        val modulesByProject = buildSolutionDescriptorsByProject.get().entries.associate { (projectDirectory, descriptors) ->
            projectDirectory.asFile.path to descriptors.map { file ->
                when (val name = readSolutionName(file.asFile)) {
                    is ParsingResult.Error -> throw GradleException("Could not read build solution name from $file: ${name.message}")
                    is ParsingResult.Value -> name.value
                }
            }
        }

        workerExecutor.noIsolation().submit(GenerateBuildScriptsAction::class.java) {
            this.modulesByProject.set(modulesByProject)
            macros.set(pathVariables.get().mapValues { it.value.path })
            mpsHome.set(this@GenerateBuildScripts.mpsHome.get().asFile.path)
            classpath.from(generateBackendClasspath)
            environment.set(this@GenerateBuildScripts.environment)
            javaExecutable.set(javaLauncher.get().executablePath.asFile.path)
            temporaryDirectory.set(temporaryDir.path)
        }
    }
}

internal interface GenerateBuildScriptsParameters : WorkParameters {
    /** Module names of the build solutions to generate, by MPS project directory. */
    val modulesByProject: MapProperty<String, List<String>>
    val macros: MapProperty<String, String>
    val mpsHome: Property<String>
    val classpath: ConfigurableFileCollection
    val environment: MapProperty<String, String>
    val javaExecutable: Property<String>
    val temporaryDirectory: Property<String>
}

internal abstract class GenerateBuildScriptsAction : WorkAction<GenerateBuildScriptsParameters> {
    @get:Inject
    protected abstract val execOperations: ExecOperations

    @get:Inject
    protected abstract val objects: ObjectFactory

    override fun execute() {
        val mpsHome = File(parameters.mpsHome.get())
        for ((projectDirectory, moduleNames) in parameters.modulesByProject.get()) {
            execOperations.javaexec {
                args("--project=${projectDirectory}", "--environment=MPS")

                for (moduleName in moduleNames) {
                    args("--module=${Regex.escape(moduleName)}")
                }

                for ((name, path) in parameters.macros.get()) {
                    args("--macro=${name}::${path}")
                }

                classpath(objects.fileTree().from(mpsHome).include("lib/**/*.jar"))
                classpath(parameters.classpath)

                environment = parameters.environment.get()

                mainClass.set("de.itemis.mps.gradle.generate.MainKt")

                MpsBackendLauncher(objects).builder()
                    .withJavaExecutable(parameters.javaExecutable)
                    .withMpsHome(mpsHome)
                    .withTemporaryDirectory(File(parameters.temporaryDirectory.get()))
                    .configure(this)
            }
        }
    }
}
