package com.specificlanguages.mps.internal.make

import de.itemis.mps.gradle.launcher.MpsBackendLauncher
import java.io.File
import javax.inject.Inject
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.process.ExecOperations

/**
 * Generates the Ant build scripts of all MPS builds by making their build solutions using the `execute-generators`
 * backend when the Gradle project does not opt into `mps.makeModulesSeparately()`.
 */
@UntrackedTask(because = "Runs execute-generators against MPS projects without declared Gradle inputs or outputs")
internal abstract class MakeBuildSolutionsUsingBackend : DefaultTask() {
    @get:Inject protected abstract val execOperations: ExecOperations

    @get:Inject protected abstract val objects: ObjectFactory

    /** The MPS home directory. Set by the plugin from `mps.mpsHome`. */
    @get:Internal abstract val mpsHome: DirectoryProperty

    /** The JVM used to launch `execute-generators`. Set by the plugin from `mps.javaLauncher`. */
    @get:Nested abstract val javaLauncher: Property<JavaLauncher>

    /** The maximum heap size of the `execute-generators` JVM (`-Xmx`). Set by the plugin from `mps.maxHeapSize`. */
    @get:Internal abstract val maxHeapSize: Property<String>

    /** Path variables passed to `execute-generators` as `--macro` arguments. */
    @get:Internal abstract val pathVariables: MapProperty<String, File>

    /** Additional environment variables merged on top of the current process environment. */
    @get:Internal abstract val environment: MapProperty<String, String>

    /** Maps each MPS project directory to its build solution descriptors. */
    @get:Internal abstract val buildSolutionDescriptorsByProject: MapProperty<Directory, List<RegularFile>>

    /** Classpath of the `execute-generators` backend. */
    @get:Classpath abstract val generateBackendClasspath: ConfigurableFileCollection

    @TaskAction
    fun generate() {
        val byProject = buildSolutionDescriptorsByProject.get()
        if (byProject.isEmpty()) {
            didWork = false
            return
        }
        temporaryDir.deleteRecursively()
        val mpsHomeDir = mpsHome.get().asFile
        val extraEnvironment = environment.get()
        for ((projectDirectory, buildSolutionDescriptors) in byProject) {
            val moduleNames = buildSolutionDescriptors.map { readSolutionName(it.asFile) }.distinct()
            if (moduleNames.isEmpty()) continue
            execOperations.javaexec {
                maxHeapSize = this@MakeBuildSolutionsUsingBackend.maxHeapSize.get()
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
