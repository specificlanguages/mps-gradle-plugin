package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MakeBuildSolutions
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import de.itemis.mps.gradle.launcher.MpsBackendLauncher
import java.io.File
import javax.inject.Inject
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

/**
 * Internal implementation of [MakeBuildSolutions] (`generateBuildScripts`), supporting both the default
 * `execute-generators` backend and the cacheable make worker enabled by `mps.makeModulesSeparately()`.
 */
@CacheableTask
internal abstract class DefaultMakeBuildSolutions : DefaultMakeTask(), MakeBuildSolutions {
    @get:Inject protected abstract val execOperations: ExecOperations

    /**
     * Descriptors of the listed modules of the MPS build projects, which MPS reads when it generates the Ant build
     * scripts. Set when `makeModulesSeparately()` is called.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val listedModuleDescriptors: ConfigurableFileCollection

    /** The Ant build scripts that the task writes. Set when `makeModulesSeparately()` is called. */
    @get:OutputFiles abstract val antBuildScripts: ConfigurableFileCollection

    /**
     * Whether to use the `execute-generators` backend (non-opted-in Gradle projects) instead of the make worker
     * (opted-in Gradle projects).
     */
    @get:Internal abstract val useExecuteGenerators: Property<Boolean>

    /** Maps each MPS project directory to its build solution descriptors for `execute-generators`. */
    @get:Internal abstract val buildSolutionDescriptorsByProject: MapProperty<Directory, List<RegularFile>>

    /** Classpath of the `execute-generators` backend (non-opted-in Gradle projects). */
    @get:Classpath abstract val generateBackendClasspath: ConfigurableFileCollection

    /** Whether `doNotTrackState` was called on this task when it was realized before `makeModulesSeparately()`. */
    @get:Internal internal var stateTrackingDisabled = false

    @TaskAction
    fun make() {
        if (useExecuteGenerators.get()) {
            makeWithExecuteGenerators()
            return
        }
        make(GeneratorOptions.DEFAULTS, javaLevel = null)
    }

    private fun makeWithExecuteGenerators() {
        val byProject = buildSolutionDescriptorsByProject.get()
        if (byProject.isEmpty()) {
            didWork = false
            return
        }
        temporaryDir.deleteRecursively()
        val mpsHomeDir = mpsHome.get().asFile
        val extraEnvironment = this@DefaultMakeBuildSolutions.environment.get()
        for ((projectDirectory, buildSolutionDescriptors) in byProject) {
            val moduleNames = buildSolutionDescriptors.map { readSolutionName(it.asFile) }.distinct()
            if (moduleNames.isEmpty()) continue
            execOperations.javaexec {
                maxHeapSize = this@DefaultMakeBuildSolutions.maxHeapSize.get()
                args("--project=${projectDirectory.asFile}", "--environment=MPS")
                for (moduleName in moduleNames) {
                    args("--module=${Regex.escape(moduleName)}")
                }
                for ((name, value) in pathVariables.get()) {
                    args("--macro=$name::$value")
                }

                classpath(objects.fileTree().from(mpsHomeDir).include("lib/**/*.jar"))
                classpath(generateBackendClasspath)
                if (extraEnvironment.isNotEmpty()) {
                    environment(extraEnvironment)
                }
                mainClass.set("de.itemis.mps.gradle.generate.MainKt")

                MpsBackendLauncher(objects)
                    .builder()
                    .withJavaLauncher(javaLauncher)
                    .withMpsHome(mpsHomeDir)
                    .withTemporaryDirectory(temporaryDir)
                    .configure(this)
            }
        }
    }
}

private fun readSolutionName(descriptor: File): String {
    if (!descriptor.isFile) {
        throw GradleException("Build solution descriptor $descriptor does not exist.")
    }
    val factory =
        DocumentBuilderFactory.newInstance().apply {
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
    val root = factory.newDocumentBuilder().parse(descriptor).documentElement
    val name = root.getAttribute("name")
    val error =
        when {
            root.tagName != "solution" -> "$descriptor is not a solution descriptor (root element <${root.tagName}>)."
            name.isBlank() -> "Solution descriptor $descriptor has no name attribute."
            else -> null
        }
    if (error != null) throw GradleException(error)
    return name
}
