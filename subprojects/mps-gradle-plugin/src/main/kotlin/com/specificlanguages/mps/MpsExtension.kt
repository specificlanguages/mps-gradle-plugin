package com.specificlanguages.mps

import java.io.File
import org.gradle.api.Action
import org.gradle.api.Incubating
import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.PolymorphicDomainObjectContainer
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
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
     * `resolveMpsLibraries`). All configured directories are wired into `setup`, MPS build [RunAnt] tasks, [MakeTask]s,
     * `updateModuleDeps`, and `checkModuleDeps`.
     */
    val externalLibraryDirectories: ConfigurableFileCollection

    /**
     * The Java executable that [RunAnt], [MakeTask]s, `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, and
     * `checkModuleDeps` will use by default. By default, the launcher provided by the `jbr-toolchain` plugin will be
     * used.
     */
    val javaLauncher: Property<JavaLauncher>

    /**
     * The maximum heap size (`-Xmx`) for MPS processes started by this plugin's tasks ([MakeTask]s,
     * `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, and `checkModuleDeps`), excluding [RunAnt]. Defaults to
     * `"2g"`.
     */
    val maxHeapSize: Property<String>

    /**
     * MPS project directories (each containing `.mps/`) whose project modules are extracted or verified by
     * `updateModuleDeps` and `checkModuleDeps`, and whose generated directories are deleted by `cleanMpsGenerated`.
     * Defaults to the distinct [MpsBuild.mpsProjectDirectory] directories of [builds], or the Gradle project directory
     * if [builds] is empty and it contains a `.mps` directory.
     *
     * Call `from(...)` to append additional MPS project directories to the default, or `setFrom(...)` to replace it.
     */
    @get:Incubating val mpsProjectDirectories: ConfigurableFileCollection

    /** Path variables and build project macros, added to [RunAnt.pathProperties] and passed to the make worker. */
    val pathVariables: MapProperty<String, File>

    /**
     * Additional environment variables merged on top of the current process environment for processes started by this
     * plugin's tasks ([RunAnt], [MakeTask]s, `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, and
     * `checkModuleDeps`). Empty by default.
     */
    val environment: MapProperty<String, String>

    /**
     * Ant classpath to use for [RunAnt]. Defaults to `[mpsHome]/lib/ant/lib/\*.jar`, excluding `ant-mps.jar`. Call
     * `from(...)` to append extra JARs to the default, or `setFrom(...)` to replace it.
     */
    val antClasspath: ConfigurableFileCollection

    /**
     * Shared build service capping concurrent MPS-running tasks across the Gradle build (configured via the
     * `com.specificlanguages.mps.maxParallelMpsTasks` Gradle property).
     *
     * Automatically attached to [MakeTask]s (`makeBuildSolutionsUsingWorker`, `make_*`),
     * `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, `checkModuleDeps`, MPS-spawning [RunAnt] tasks
     * (`antGenerate<Name>`, `check<Name>`), and mbeddr plugin tasks (`MpsCheck`, `MpsExecute`, `MpsGenerate`,
     * `MpsMigrate`, `Remigrate`). Attach it with `usesService(mps.parallelismService)` to any custom task that starts
     * an MPS JVM so it shares the same concurrency cap.
     */
    @get:Incubating val parallelismService: Provider<out BuildService<*>>

    /** The MPS builds of this Gradle project. */
    val builds: PolymorphicDomainObjectContainer<MpsBuild>

    /** Configures the [builds] container. */
    fun builds(action: Action<in PolymorphicDomainObjectContainer<MpsBuild>>)

    /**
     * Reads each given build solution descriptor (resolved as by `Project.files`) and its XML build models (`.mps` or
     * file-per-root `.model`/`*.mpsr`), and populates [builds] with one [MpsBuild] per MPS build project root under its
     * verbatim name: [TestBuild] when the MPS build project applies `jetbrains.mps.build.mps.tests`, otherwise
     * [MainBuild].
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
     * Settings that describe MPS module inputs, outputs, and caching boundaries beyond what module descriptors record
     * (for example [CachingOptions.extraOutputs] and [CachingOptions.ignoreBuildConcepts]).
     */
    @get:Incubating val caching: CachingOptions

    /** Configures [caching]. Repeated calls add to earlier configuration. */
    @Incubating fun caching(action: Action<in CachingOptions>)

    /**
     * Replaces the Ant `generate` step of the main and test MPS builds of this Gradle project with one task per MPS
     * module (or module cycle), named `make_<module name>`, switches `generateAntBuildScripts` from
     * `makeBuildSolutionsUsingBackend` to the cacheable `makeBuildSolutionsUsingWorker` make task, and enables
     * incremental `UP-TO-DATE` tracking on `assemble<Name>` and `check<Name>`. Each make task makes (generates and
     * compiles) its modules in a long-lived worker process running MPS. The `generate<Name>` task of each MPS build
     * then depends on the make tasks of the MPS build and on `generateAntBuildScripts`.
     *
     * Call it after all [MpsBuild]s, [caching] rules, and [pathVariables] of the Gradle project have been configured;
     * afterwards MPS builds cannot be added or removed, [caching] rules are frozen, and snapshotted properties
     * ([pathVariables], each MPS build's [MpsBuild.buildSolutionDescriptor] and [MpsBuild.antBuildScript], and each
     * [MainBuild.published]) are locked against further changes. It reads checked-in `<descriptor>.deps.json` files of
     * the MPS builds when it is called and fails configuration if any required `.deps.json` file is missing. Pass
     * `-Pmps.makeModulesSeparately=false` to disable it cleanly (for example to bootstrap `.deps.json` files with
     * `updateModuleDeps` or fall back to Ant).
     */
    @Incubating fun makeModulesSeparately()
}

/**
 * Settings that describe MPS module inputs, outputs, and caching boundaries beyond what module descriptors record.
 *
 * This type is experimental, like [MpsExtension.makeModulesSeparately]: its methods may change in minor releases.
 */
@Incubating
interface CachingOptions {
    /**
     * Declares extra output directories of make tasks by used or engaged language, used devkit, or module, for outputs
     * written by MPS make facets or generators that module descriptors do not record. Repeated calls before
     * [MpsExtension.makeModulesSeparately] add to earlier rules; rules have no effect unless
     * [MpsExtension.makeModulesSeparately] is called.
     */
    fun extraOutputs(configure: Action<in ExtraOutputs>)

    /**
     * Silences the one-time warning emitted when an unrecognized MPS build-language concept is encountered while
     * tracking inputs of `assemble<Name>` or `check<Name>` tasks. Each entry is the qualified concept name as logged in
     * the warning (for example `"com.example.build.structure.CustomPlugin"`). Repeated calls before
     * [MpsExtension.makeModulesSeparately] add to earlier entries; entries have no effect unless
     * [MpsExtension.makeModulesSeparately] is called.
     */
    fun ignoreBuildConcepts(vararg concepts: String)
}
