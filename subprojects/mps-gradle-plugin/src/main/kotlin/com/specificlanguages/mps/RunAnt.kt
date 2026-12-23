package com.specificlanguages.mps

import java.io.File
import java.nio.file.Files
import java.util.Properties
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.Incubating
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault

/**
 * Forks Ant to run [buildFile] with [targets].
 *
 * [pathProperties] and [valueProperties] are written into a property file in the temporary directory of the task and
 * passed to Ant with `-propertyfile`, so that the Ant command line stays short regardless of the number of properties.
 */
@DisableCachingByDefault(because = "Needs additional information about inputs and outputs")
@Incubating
abstract class RunAnt : DefaultTask() {

    @get:Inject protected abstract val execOperations: ExecOperations

    @get:Inject protected abstract val fileSystemOperations: FileSystemOperations

    @get:Inject protected abstract val toolchains: JavaToolchainService

    @get:Nested abstract val javaLauncher: Property<JavaLauncher>

    /**
     * Ant classpath for the forked Ant process. When `com.specificlanguages.mps` is applied, defaults to
     * [MpsExtension.antClasspath]. Call `from(...)` to append extra JARs to the default, or `setFrom(...)` to replace
     * it.
     */
    @get:Classpath abstract val classpath: ConfigurableFileCollection

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val buildFile: RegularFileProperty

    @get:Input abstract val targets: ListProperty<String>

    /**
     * Path-valued properties (e.g. MPS home, dependencies location, etc.). Not considered task inputs, i.e. the task
     * will not be re-run if a property is added, changed, or removed.
     */
    @get:Internal("not considered inputs") abstract val pathProperties: MapProperty<String, File>

    /**
     * Artifacts directories of the MPS build projects that the Ant build script depends on. Each directory `X` is
     * passed to Ant as the property `artifacts.X`, which is where MPS-generated Ant build scripts look for the
     * artifacts of a dependency MPS build project named `X`. The name of each directory must therefore match the name
     * of its MPS build project. All other properties take precedence over these.
     *
     * The contents of the directories are not considered task inputs, only their paths are. The task depends on the
     * tasks that produce the directories.
     */
    @get:Internal("only the paths are considered inputs, see artifactsDirectoriesPaths")
    abstract val artifactsDirectories: ConfigurableFileCollection

    /**
     * Paths of [artifactsDirectories], as task inputs.
     *
     * A plain value rather than a provider mapped from `artifactsDirectories.elements`: Gradle refuses to compute such
     * a provider when a task producing one of the directories has not run, e.g. because it was excluded with `-x`.
     */
    @get:Input
    protected val artifactsDirectoriesPaths: List<String>
        get() = artifactsDirectories.files.map { it.path }

    /** Value properties (e.g. build numbers, version numbers, etc.). Considered task inputs. */
    @get:Input abstract val valueProperties: MapProperty<String, String>

    /** Extra Ant options, e.g. `-silent`, `-verbose` and the like. */
    @get:Input abstract val options: ListProperty<String>

    /** Arguments for the forked JVM. */
    @get:Internal abstract val jvmArguments: ListProperty<String>

    /**
     * Environment variables for the forked JVM. Defaults to the environment of the current process, overlaid with
     * [MpsExtension.environment] when `com.specificlanguages.mps` is applied.
     */
    @get:Internal abstract val environment: MapProperty<String, String>

    /**
     * Working directory for the forked JVM. Default is the `work` subdirectory of the Gradle-provided temporary
     * directory of the task.
     *
     * The default working directory is deleted before each run in order to ensure clean execution. This is controlled
     * by [preserveWorkingDirectory].
     */
    @get:Internal abstract val workingDirectory: DirectoryProperty

    /**
     * Indicates whether to preserve working directory. By default, only the default working directory is deleted, a
     * working directory set to any other path is preserved.
     */
    @get:Internal abstract val preserveWorkingDirectory: Property<Boolean>

    init {
        javaLauncher.convention(
            toolchains.launcherFor {
                // "A specification without a language version, in most cases, would be treated as a one that selects
                // the toolchain of the current build."
                //
                // https://docs.gradle.org/current/userguide/toolchains.html#sec:configuring_toolchain_specifications
            }
        )

        environment.putAll(project.providers.environmentVariablesPrefixedBy(""))

        val defaultWorkingDirectory = project.layout.dir(project.provider { temporaryDir.resolve("work") })
        workingDirectory.convention(defaultWorkingDirectory)

        dependsOn(artifactsDirectories)

        preserveWorkingDirectory.convention(
            workingDirectory.zip(defaultWorkingDirectory) { wd, default ->
                wd.asFile != default.asFile
            }
        )
    }

    @TaskAction
    fun build() {
        val dir = workingDirectory.get().asFile
        if (!preserveWorkingDirectory.get()) {
            fileSystemOperations.delete { delete(dir) }
            Files.createDirectories(dir.toPath())
        }

        execOperations.javaexec {
            workingDir = dir
            executable = this@RunAnt.javaLauncher.get().executablePath.toString()

            @Suppress("USELESS_CAST")
            environment = this@RunAnt.environment.get() as Map<String, Any>

            jvmArgs = this@RunAnt.jvmArguments.get()
            classpath = this@RunAnt.classpath

            mainClass.set("org.apache.tools.ant.launch.Launcher")
            args = this@RunAnt.buildAntArguments()
        }
    }

    private fun buildAntArguments(): List<String> = buildList {
        add("-propertyfile")
        add(writeAntProperties().path)

        addAll(options.get())

        add("-buildfile")
        add(buildFile.get().toString())
        addAll(targets.get())
    }

    /**
     * Writes the properties from [artifactsDirectories], [pathProperties] and [valueProperties] into a single property
     * file, in increasing order of precedence.
     */
    private fun writeAntProperties(): File {
        val properties = Properties()
        artifactsDirectories.files.forEach { properties.setProperty("artifacts.${it.name}", it.path) }
        pathProperties.get().forEach { (name, file) -> properties.setProperty(name, file.path) }
        valueProperties.get().forEach { (name, value) -> properties.setProperty(name, value) }

        val file = temporaryDir.resolve("ant.properties")
        file.outputStream().use { properties.store(it, null) }
        logger.info("Ant properties written to {}", file)
        return file
    }
}
