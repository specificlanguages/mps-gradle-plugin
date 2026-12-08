package com.specificlanguages.mps

import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.jvm.toolchain.JavaLauncher
import java.io.File
import javax.inject.Inject

/**
 * MPS defaults, registered with the project as an extension named `mps`.
 */
interface MpsDefaultsExtension {
    /**
     * The home directory of MPS. Defaults to the single directory in the `mpsHome` configuration.
     */
    val mpsHome: DirectoryProperty

    /**
     * The library directory into which the external libraries are extracted. Defaults to `$buildDir/dependencies`.
     */
    val mpsLibrariesDirectory: DirectoryProperty

    /**
     * The Java executable that [RunAnt] will use by default to run Ant. By default, the launcher provided by
     * the `jbr-toolchain` plugin will be used.
     */
    val javaLauncher: Property<JavaLauncher>

    /**
     * Path variables/folder macros, added to [RunAnt.pathProperties] and passed to the make worker.
     */
    val pathVariables: MapProperty<String, File>

    /**
     * Ant classpath to use for [RunAnt]. The default is `[mpsHome]/lib/ant/lib/\*.jar`, excluding `ant-mps.jar`.
     */
     val antClasspath: ConfigurableFileCollection

    /**
     * Replaces the Ant `generate` step of the main and test builds of this project with one task per MPS module (or
     * module cycle), named `make_<module name>`. Each task makes (generates and compiles) its modules in a long-lived
     * worker process running MPS. The `generate<Name>` task of each build then depends on the make tasks of the build
     * and on `generateBuildScripts`, which makes the build solutions.
     *
     * Call it after all [MpsBuild]s of the project have been created; afterwards no further builds can be created.
     * It reads the build models and module descriptors of the builds when it is called.
     */
    fun makeModulesSeparately()
}

internal abstract class DefaultMpsDefaultsExtension @Inject constructor(
    private val makeModulesSeparatelyOptIn: MakeModulesSeparatelyOptIn,
) : MpsDefaultsExtension {
    override fun makeModulesSeparately() = makeModulesSeparatelyOptIn.request()
}

/** Whether the project makes its modules separately, and what to do once it opts in. */
internal class MakeModulesSeparatelyOptIn {
    var requested = false
        private set
    private val actions = mutableListOf<() -> Unit>()

    fun request() {
        if (requested) throw GradleException("mpsDefaults.makeModulesSeparately() was already called.")
        requested = true
        actions.forEach { it() }
    }

    /** Runs [action] when the project opts in, or right away if it already has. */
    fun whenRequested(action: () -> Unit) {
        actions.add(action)
        if (requested) action()
    }
}
