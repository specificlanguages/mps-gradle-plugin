package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.MpsBuildProjects
import com.specificlanguages.mps.internal.populateMpsBuildsFromBuildSolutions
import java.io.File
import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Incubating
import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.PolymorphicDomainObjectContainer
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.ProjectLayout
import org.gradle.api.logging.Logger
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.jvm.toolchain.JavaLauncher

/** Configuration and builds of MPS in this Gradle project, registered as the `mps` extension. */
interface MpsExtension {
    /** The home directory of MPS. Defaults to the MPS distribution extracted from the `mps` configuration. */
    val mpsHome: DirectoryProperty

    /**
     * The external libraries directory into which external libraries are extracted. Defaults to
     * `$buildDir/dependencies`.
     */
    val externalLibrariesDirectory: DirectoryProperty

    /**
     * The Java executable that [RunAnt] and [MakeTask] will use by default. By default, the launcher provided by the
     * `jbr-toolchain` plugin will be used.
     */
    val javaLauncher: Property<JavaLauncher>

    /** Path variables/folder macros, added to [RunAnt.pathProperties] and passed to the make worker. */
    val pathVariables: MapProperty<String, File>

    /** Ant classpath to use for [RunAnt]. The default is `[mpsHome]/lib/ant/lib/\*.jar`, excluding `ant-mps.jar`. */
    val antClasspath: ConfigurableFileCollection

    /** The MPS builds of this Gradle project. */
    val builds: PolymorphicDomainObjectContainer<MpsBuild>

    /** Configures the [builds] container. */
    fun builds(action: Action<in PolymorphicDomainObjectContainer<MpsBuild>>)

    /**
     * Reads the MPS build models of each given build solution descriptor (resolved as by `Project.files`) and populates
     * [builds] with one [MpsBuild] per MPS build project root under its verbatim name: [TestBuild] when the MPS build
     * project applies `jetbrains.mps.build.mps.tests`, otherwise [MainBuild].
     *
     * Must be called while [builds] is empty and before [makeModulesSeparately]. Leaves [builds] open so the derived
     * entries can be adjusted or additional builds created afterwards.
     */
    @Incubating fun buildsFromBuildSolutions(vararg descriptors: Any)

    /** External JAR or resource dependencies bundled into the source tree. */
    val bundledDependencies: NamedDomainObjectContainer<BundledDependency>

    /** Configures the [bundledDependencies] container. */
    fun bundledDependencies(action: Action<in NamedDomainObjectContainer<BundledDependency>>)

    /**
     * Replaces the Ant `generate` step of the main and test builds of this project with one task per MPS module (or
     * module cycle), named `make_<module name>`. Each task makes (generates and compiles) its modules in a long-lived
     * worker process running MPS. The `generate<Name>` task of each build then depends on the make tasks of the build
     * and on `generateBuildScripts`, which makes the build solutions.
     *
     * Call it after all [MpsBuild]s of the project have been created; afterwards no further builds can be created. It
     * reads the build models and module descriptors of the builds when it is called.
     */
    @Incubating fun makeModulesSeparately()
}

internal abstract class DefaultMpsExtension
@Inject
constructor(
    override val builds: PolymorphicDomainObjectContainer<MpsBuild>,
    override val bundledDependencies: NamedDomainObjectContainer<BundledDependency>,
    private val makeModulesSeparatelyOptIn: MakeModulesSeparatelyOptIn,
    private val layout: ProjectLayout,
    private val mpsBuildProjects: MpsBuildProjects,
    private val logger: Logger,
) : MpsExtension {
    override fun builds(action: Action<in PolymorphicDomainObjectContainer<MpsBuild>>) = action.execute(builds)

    override fun buildsFromBuildSolutions(vararg descriptors: Any) =
        populateMpsBuildsFromBuildSolutions(
            builds,
            makeModulesSeparatelyOptIn,
            descriptors,
            layout,
            mpsBuildProjects,
            logger,
        )

    override fun bundledDependencies(action: Action<in NamedDomainObjectContainer<BundledDependency>>) =
        action.execute(bundledDependencies)

    override fun makeModulesSeparately() = makeModulesSeparatelyOptIn.request()
}

/** Whether the project makes its modules separately, and what to do once it opts in. */
internal class MakeModulesSeparatelyOptIn {
    var requested = false
        private set

    private val actions = mutableListOf<() -> Unit>()

    fun request() {
        if (requested) throw GradleException("mps.makeModulesSeparately() was already called.")
        requested = true
        actions.forEach { it() }
    }

    /** Runs [action] when the project opts in, or right away if it already has. */
    fun whenRequested(action: () -> Unit) {
        actions.add(action)
        if (requested) action()
    }
}
