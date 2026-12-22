package com.specificlanguages.mps

import com.specificlanguages.mps.internal.DerivedBuildRegistry
import com.specificlanguages.mps.internal.MpsLibraries
import com.specificlanguages.mps.internal.enableMakingModulesSeparatelyInPublication
import com.specificlanguages.mps.internal.make.ModuleDepsReader
import com.specificlanguages.mps.internal.make.enableMakingModulesSeparatelyInMakeTasks
import com.specificlanguages.mps.internal.make.planMakeTasks
import com.specificlanguages.mps.internal.make.resolvedMpsBuilds
import com.specificlanguages.mps.internal.populateMpsBuildsFromBuildSolutions
import java.io.File
import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Incubating
import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.PolymorphicDomainObjectContainer
import org.gradle.api.Project
import org.gradle.api.artifacts.ConsumableConfiguration
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.jvm.toolchain.JavaLauncher

/** Configuration and builds of MPS in this Gradle project, registered as the `mps` extension. */
interface MpsExtension {
    /** The home directory of MPS. Defaults to the MPS distribution extracted from the `mps` configuration. */
    val mpsHome: DirectoryProperty

    /**
     * Directories of extracted external libraries (each an artifact root whose immediate subdirectories are the
     * artifacts directories of external libraries). Defaults to the output of `resolveMpsLibraries`
     * (`$buildDir/dependencies`).
     *
     * Call `from(...)` to append additional directories to the default, or `setFrom(...)` to replace it (for example
     * with a shared directory or another Gradle project's task or configuration output, bypassing
     * `resolveMpsLibraries`). All configured directories are wired into `setup`, MPS build `RunAnt` tasks, `MakeTask`,
     * and `ExtractModuleDeps`.
     */
    val externalLibraryDirectories: ConfigurableFileCollection

    /**
     * The Java executable that [RunAnt] and [MakeTask] will use by default. By default, the launcher provided by the
     * `jbr-toolchain` plugin will be used.
     */
    val javaLauncher: Property<JavaLauncher>

    /** Path variables/folder macros, added to [RunAnt.pathProperties] and passed to the make worker. */
    val pathVariables: MapProperty<String, File>

    /**
     * Ant classpath to use for [RunAnt]. Defaults to `[mpsHome]/lib/ant/lib/\*.jar`, excluding `ant-mps.jar`. Call
     * `from(...)` to append extra JARs to the default, or `setFrom(...)` to replace it.
     */
    val antClasspath: ConfigurableFileCollection

    /**
     * Shared build service capping concurrent MPS-running tasks across the Gradle build (configured via the
     * `com.specificlanguages.mps.maxParallelMpsTasks` Gradle property).
     *
     * Automatically attached to [MakeTask] (`generateBuildScripts`, `make_*`), [ExtractModuleDeps] (`updateModuleDeps`,
     * `checkModuleDeps`), MPS-spawning [RunAnt] tasks (`antGenerate<Name>`, `check<Name>`), and mbeddr plugin tasks
     * (`MpsCheck`, `MpsExecute`, `MpsGenerate`, `MpsMigrate`, `Remigrate`). Attach it with
     * `usesService(mps.parallelismService)` to any custom task that starts an MPS JVM so it shares the same concurrency
     * cap.
     */
    @get:Incubating val parallelismService: Provider<out BuildService<*>>

    /** The MPS builds of this Gradle project. */
    val builds: PolymorphicDomainObjectContainer<MpsBuild>

    /** Configures the [builds] container. */
    fun builds(action: Action<in PolymorphicDomainObjectContainer<MpsBuild>>)

    /**
     * Reads checked-in `<descriptor>.deps.json` files of each given build solution descriptor (resolved as by
     * `Project.files`) and populates [builds] with one [MpsBuild] per MPS build project root under its verbatim name:
     * [TestBuild] when the MPS build project applies `jetbrains.mps.build.mps.tests`, otherwise [MainBuild].
     *
     * Must be called before [makeModulesSeparately]. May be called more than once and alongside manually declared MPS
     * builds; dependencies between MPS build projects derived across calls are wired automatically, and [builds] stays
     * open so the derived entries can be adjusted or additional MPS builds created afterwards.
     */
    @Incubating fun buildsFromBuildSolutions(vararg descriptors: Any)

    /** External JAR or resource dependencies bundled into the source tree. */
    val bundledDependencies: NamedDomainObjectContainer<BundledDependency>

    /** Configures the [bundledDependencies] container. */
    fun bundledDependencies(action: Action<in NamedDomainObjectContainer<BundledDependency>>)

    /**
     * Replaces the Ant `generate` step of the main and test MPS builds of this Gradle project with one task per MPS
     * module (or module cycle), named `make_<module name>`. Each task makes (generates and compiles) its modules in a
     * long-lived worker process running MPS. The `generate<Name>` task of each MPS build then depends on the make tasks
     * of the MPS build and on `generateBuildScripts`, which makes the build solutions.
     *
     * Call it after all [MpsBuild]s of the Gradle project have been created; afterwards no further MPS builds can be
     * created. It reads checked-in `<descriptor>.deps.json` files of the MPS builds when it is called.
     */
    @Incubating fun makeModulesSeparately()

    /**
     * Replaces the Ant `generate` step of the main and test MPS builds of this Gradle project with one task per MPS
     * module (or module cycle), configuring [MakeModulesSeparatelyOptions] such as
     * [MakeModulesSeparatelyOptions.extraOutputs] in [configure].
     *
     * Call it after all [MpsBuild]s of the Gradle project have been created; afterwards no further MPS builds can be
     * created. It reads checked-in `<descriptor>.deps.json` files of the MPS builds when it is called.
     */
    @Incubating fun makeModulesSeparately(configure: Action<in MakeModulesSeparatelyOptions>)
}

/**
 * Options for making MPS modules separately, configured inside [MpsExtension.makeModulesSeparately].
 *
 * This type is experimental, like [MpsExtension.makeModulesSeparately]: its methods may change in minor releases.
 */
@Incubating
interface MakeModulesSeparatelyOptions {
    /**
     * Declares extra output directories of make tasks by used or engaged language, used devkit, or module, for outputs
     * written by MPS make facets or generators that module descriptors do not record. Repeated calls within the
     * `makeModulesSeparately` block add to earlier rules.
     */
    fun extraOutputs(configure: Action<in ExtraOutputs>)
}

internal abstract class DefaultMpsExtension
@Inject
constructor(
    override val externalLibraryDirectories: ConfigurableFileCollection,
    override val builds: PolymorphicDomainObjectContainer<MpsBuild>,
    override val bundledDependencies: NamedDomainObjectContainer<BundledDependency>,
    override val parallelismService: Provider<out BuildService<*>>,
    private val project: Project,
    private val libraries: MpsLibraries,
    private val apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    private val cleanMpsGeneratedExtraOutputs: ListProperty<File>,
    private val moduleDepsReader: ModuleDepsReader,
    private val discoveredMpsProjects: MutableSet<File>,
) : MpsExtension {
    @get:Inject protected abstract val objects: ObjectFactory

    private val derivedBuildRegistry = DerivedBuildRegistry()

    internal var makesModulesSeparately = false
        private set

    private var optInInProgress = false

    private val isOptInLocked: Boolean
        get() = makesModulesSeparately || optInInProgress

    init {
        builds.whenObjectAdded {
            if (isOptInLocked) {
                throw GradleException("MPS build $name cannot be created after mps.makeModulesSeparately() was called.")
            }
        }
        builds.whenObjectRemoved { derivedBuildRegistry.remove(this) }
    }

    override fun builds(action: Action<in PolymorphicDomainObjectContainer<MpsBuild>>) = action.execute(builds)

    override fun buildsFromBuildSolutions(vararg descriptors: Any) {
        if (isOptInLocked) {
            throw GradleException("mps.buildsFromBuildSolutions() must be called before mps.makeModulesSeparately().")
        }
        populateMpsBuildsFromBuildSolutions(
            builds,
            derivedBuildRegistry,
            descriptors,
            project.layout,
            moduleDepsReader,
            discoveredMpsProjects,
            project.logger,
        )
    }

    override fun bundledDependencies(action: Action<in NamedDomainObjectContainer<BundledDependency>>) =
        action.execute(bundledDependencies)

    override fun makeModulesSeparately() = requestMakeModulesSeparately {}

    override fun makeModulesSeparately(configure: Action<in MakeModulesSeparatelyOptions>) =
        requestMakeModulesSeparately { rules ->
            configure.execute(objects.newInstance(DefaultMakeModulesSeparatelyOptions::class.java, rules))
        }

    private fun requestMakeModulesSeparately(configure: (MutableExtraOutputRules) -> Unit) {
        if (isOptInLocked) {
            throw GradleException("mps.makeModulesSeparately() was already called.")
        }
        optInInProgress = true
        val rules = MutableExtraOutputRules()
        val snapshot =
            try {
                configure(rules)
                rules.snapshot()
            } finally {
                rules.freeze()
                optInInProgress = false
            }
        makesModulesSeparately = true
        val plan = planMakeTasks(resolvedMpsBuilds(builds), pathVariables.get(), moduleDepsReader, snapshot)
        project.enableMakingModulesSeparatelyInMakeTasks(plan, this, libraries)
        cleanMpsGeneratedExtraOutputs.set(plan.extraOutputDirectories)
        project.enableMakingModulesSeparatelyInPublication(apiElements, plan, builds, libraries, bundledDependencies)
    }
}

internal abstract class DefaultMakeModulesSeparatelyOptions
@Inject
constructor(private val rules: MutableExtraOutputRules) : MakeModulesSeparatelyOptions {
    @get:Inject protected abstract val objects: ObjectFactory

    override fun extraOutputs(configure: Action<in ExtraOutputs>) {
        rules.checkMutable()
        configure.execute(objects.newInstance(DefaultExtraOutputs::class.java, rules))
    }
}
