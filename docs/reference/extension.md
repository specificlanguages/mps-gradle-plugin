# Extension and plugin reference

Plugin and extension reference for `com.specificlanguages.mps`.

## com.specificlanguages.mps

```kotlin
// build.gradle.kts
plugins {
    id("com.specificlanguages.mps") version "3.0.0"
}
```

Applies the Gradle `base` plugin, [mps-platform-cache](../../subprojects/mps-platform-cache/README.md), and
[jbr-toolchain](../../subprojects/jbr-toolchain/README.md) to the Gradle project. Registers:

- the `mps` extension of type [`MpsExtension`](#mpsextension);
- the Gradle configurations in [Configurations](configurations-and-properties.md#configurations);
- the Gradle tasks in [Registered tasks](tasks.md#registered-tasks);
- the `mps` software component in [Software component](configurations-and-properties.md#software-component).

When `de.itemis.mps.gradle.common` is also applied to the same Gradle project, the plugin wires `mpsHome`,
`javaLauncher`, `$mpsHome/plugins`, `mps.pathVariables`, and `mps.parallelismService` onto mbeddr tasks (see
[Integrating with the mbeddr Gradle plugin](../learn/08-mbeddr-integration.md#integrating-with-the-mbeddr-gradle-plugin)).

**Learn:** [Why use mps-gradle-plugin](../learn/01-why-mps-gradle-plugin.md#why-use-mps-gradle-plugin),
[Integrating with the mbeddr Gradle plugin](../learn/08-mbeddr-integration.md#integrating-with-the-mbeddr-gradle-plugin).

## MpsExtension

Registered on the Gradle project as the `mps` extension.

```kotlin
interface MpsExtension {
    val mpsHome: DirectoryProperty
    val externalLibraryDirectories: ConfigurableFileCollection
    val javaLauncher: Property<JavaLauncher>
    val maxHeapSize: Property<String>

    @get:Incubating
    val mpsProjectDirectories: ConfigurableFileCollection

    val pathVariables: MapProperty<String, File>
    val environment: MapProperty<String, String>
    val antClasspath: ConfigurableFileCollection

    @get:Incubating
    val parallelismService: Provider<out BuildService<*>>

    val builds: PolymorphicDomainObjectContainer<MpsBuild>
    fun builds(action: Action<in PolymorphicDomainObjectContainer<MpsBuild>>)

    @Incubating
    fun buildsFromBuildSolutions(vararg descriptors: Any)

    val bundledDependencies: NamedDomainObjectContainer<BundledDependency>
    fun bundledDependencies(action: Action<in NamedDomainObjectContainer<BundledDependency>>)

    @get:Incubating
    val caching: CachingOptions

    @Incubating
    fun caching(action: Action<in CachingOptions>)

    @Incubating
    fun makeModulesSeparately()
}
```

### Properties

- `mpsHome` – home directory of MPS. Defaults to the MPS distribution extracted from the `mps` configuration by
  `mps-platform-cache`. Override to use an MPS installation obtained another way.
- `externalLibraryDirectories` – directories of extracted external libraries (each an artifact root whose immediate
  subdirectories are the artifacts directories of external libraries). Defaults to the output of `resolveMpsLibraries`
  (`build/dependencies`). Call `from(...)` to append additional directories to the default, or `setFrom(...)` to replace
  it (for example with a shared directory or another Gradle project's task or configuration output, bypassing
  `resolveMpsLibraries`). All configured directories are wired into `setup`, MPS build [`RunAnt`](tasks.md#runant)
  tasks, [`MakeTask`](tasks.md#maketask)s, `updateModuleDeps`, and `checkModuleDeps`.
- `javaLauncher` – JVM used by [`RunAnt`](tasks.md#runant), [`MakeTask`](tasks.md#maketask)s,
  `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, and `checkModuleDeps` by default. Defaults to
  `jbrToolchain.javaLauncher` from the `jbr` configuration.
- `maxHeapSize` – maximum heap size (`-Xmx`) for MPS processes started by [`MakeTask`](tasks.md#maketask)s,
  `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, and `checkModuleDeps` (excluding [`RunAnt`](tasks.md#runant)).
  Defaults to `"2g"`.
- `mpsProjectDirectories` (`@Incubating`) – MPS project directories (each containing `.mps/`) extracted or verified by
  `updateModuleDeps` and `checkModuleDeps`, and cleaned by `cleanMpsGenerated`. Defaults to the distinct
  `mpsProjectDirectory` directories of `builds`, or the Gradle project directory if `builds` is empty and it contains
  `.mps/`. Call `from(...)` to append additional MPS project directories to the default, or `setFrom(...)` to replace
  it.
- `pathVariables` – path variables passed to the make worker and as Ant properties (`pathProperties`) to all
  [`RunAnt`](tasks.md#runant) tasks. Empty by default.
- `environment` – additional environment variables merged on top of the current process environment for processes
  started by this plugin's tasks ([`RunAnt`](tasks.md#runant), [`MakeTask`](tasks.md#maketask)s,
  `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, and `checkModuleDeps`). Empty by default. Not a build-cache
  input.
- `antClasspath` – Ant classpath used by [`RunAnt`](tasks.md#runant) by default. Defaults to
  `$mpsHome/lib/ant/lib/*.jar`, excluding `ant-mps.jar`. Call `from(...)` to append extra JARs to the default, or
  `setFrom(...)` to replace it.
- `parallelismService` (`@Incubating`) – shared Gradle `BuildService` provider capping concurrent MPS-running tasks
  across the Gradle build, configured via
  [`com.specificlanguages.mps.maxParallelMpsTasks`](configurations-and-properties.md#comspecificlanguagesmpsmaxparallelmpstasks).
  Automatically attached to [`MakeTask`](tasks.md#maketask)s (`makeBuildSolutionsUsingWorker`, `make_*`),
  `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, `checkModuleDeps`, MPS-spawning [`RunAnt`](tasks.md#runant)
  tasks (`antGenerate<Name>`, `check<Name>`), and mbeddr plugin tasks (`MpsCheck`, `MpsExecute`, `MpsGenerate`,
  `MpsMigrate`, `Remigrate`). Not attached to `assemble<Name>` or user-registered [`RunAnt`](tasks.md#runant) tasks by
  default; call `usesService(mps.parallelismService)` on custom MPS-spawning tasks to share the same cap.
- `builds` – container of [`MpsBuild`](builds.md#mpsbuild) entries ([`MainBuild`](builds.md#mainbuild) and
  [`TestBuild`](builds.md#testbuild)) for the MPS builds of the Gradle project.
- `bundledDependencies` – container of [`BundledDependency`](builds.md#bundleddependency) entries synced into the source
  tree.
- `caching` (`@Incubating`) – [`CachingOptions`](#cachingoptions) describing MPS module inputs, outputs, and caching
  boundaries beyond what module descriptors record (for example [`extraOutputs`](#cachingoptions) and
  [`ignoreBuildConcepts`](#cachingoptions)).

### Methods

- `builds(action)` – configures `builds`.
- `bundledDependencies(action)` – configures `bundledDependencies`.
- `caching(action)` (`@Incubating`) – configures `caching`. Repeated calls add to earlier configuration.
- `buildsFromBuildSolutions(vararg descriptors)` (`@Incubating`) – reads each build solution descriptor (resolved as by
  `Project.files`, canonicalized, and deduplicated within each call) and its XML build models (`.mps` or file-per-root
  `.model`/`*.mpsr`) and creates one [`MpsBuild`](builds.md#mpsbuild) per MPS build project root under its verbatim
  name: [`TestBuild`](builds.md#testbuild) if it applies `jetbrains.mps.build.mps.tests`, otherwise
  [`MainBuild`](builds.md#mainbuild). Applies conventions for:
  - `mpsProjectDirectory` – nearest ancestor of the build solution inside the Gradle settings directory containing
    `.mps/` (leaving `layout.projectDirectory` if none exists);
  - `buildSolutionDescriptor` – the descriptor file passed in;
  - `antBuildScript` – the script location declared by the MPS build project (`fileName`, defaulting to `build.xml`,
    under `internalBaseDirectory` relative to the build solution directory, or under
    `internalBaseDirectory`/`scriptsDir` when `scriptsDir` is set);
  - `artifactsDirectory` – `build/artifacts/<BuildProject.name>`.

  Wires `dependsOn` edges between derived MPS builds of the same Gradle project matching `BuildProjectDependency`
  targets across all calls in either order (external targets and manually declared MPS builds are not wired
  automatically). May be called more than once, before or after manually declared MPS builds, and before configuring
  `pathVariables`. Leaves `builds` open for later adjustments (`named(...)`) or manual entries.
  - **Errors:** fails configuration if `makeModulesSeparately()` was already called, if zero descriptors are resolved,
    if a path is missing or not a file or not a `<solution>` descriptor, if a build solution contains a binary model
    (`.mpb`) or malformed/non-v9 XML model, if two MPS build projects share a name or node reference (including across
    calls or against a manually declared MPS build), or if an MPS build project depends on itself or on a
    [`TestBuild`](builds.md#testbuild). Logs a warning if a build solution contains zero MPS build projects.

- `makeModulesSeparately()` (`@Incubating`) – reads checked-in `<descriptor>.deps.json` files to replace the generate
  step of every MPS build of the Gradle project with cacheable [`MakeTask`](tasks.md#maketask)s (`make_<module>` /
  `make_<module>_cycle`), switches `generateAntBuildScripts` from `makeBuildSolutionsUsingBackend` to the cacheable
  `makeBuildSolutionsUsingWorker` make task, and declares incremental inputs and outputs on `assemble<Name>` and
  `check<Name>` so unchanged tasks are marked `UP-TO-DATE`. Locks `builds` against additions and removals, freezes
  [`caching`](#cachingoptions) rules, and finalizes snapshotted properties (`pathVariables`, each MPS build's
  `buildSolutionDescriptor` and `antBuildScript`, and each `MainBuild`'s `published`) against further changes. When the
  [`mps.makeModulesSeparately`](configurations-and-properties.md#mpsmakemodulesseparately) Gradle property is set to
  `false`, the call is a no-op, leaving the Gradle project in Ant mode (for bootstrapping `updateModuleDeps` or falling
  back to Ant).
  - **Errors:** fails configuration if the `mps.makeModulesSeparately` Gradle property is neither `true` nor `false`, if
    called more than once, if any required `<descriptor>.deps.json` file is missing (listing all missing files and
    instructing `./gradlew updateModuleDeps -Pmps.makeModulesSeparately=false`), if an MPS build is added or removed
    afterwards, if snapshotted properties or `caching` rules are mutated afterwards, or if the MPS project layout
    violates any requirement: duplicate listed modules, a build solution or listed module descriptor missing on disk, a
    module cycle spanning two MPS builds, overlapping output directories or source/output overlap, missing
    `antBuildScript`, or no MPS build project matching an MPS build's `antBuildScript`.

**Learn:** [Pinning MPS and the JetBrains Runtime](../learn/02-mps-and-jbr.md#pinning-mps-and-the-jetbrains-runtime),
[Declaring MPS builds](../learn/03-mps-builds.md#declaring-mps-builds),
[Deriving MPS builds from build solutions](../learn/03-mps-builds.md#deriving-mps-builds-from-build-solutions),
[Bundled dependencies](../learn/04-dependencies.md#bundled-dependencies),
[Path variables and build project macros](../learn/05-build-lifecycle.md#path-variables-and-build-project-macros),
[Limiting parallel MPS tasks](../learn/05-build-lifecycle.md#limiting-parallel-mps-tasks),
[Why make modules separately](../learn/06-making-modules-separately.md#why-make-modules-separately).

## CachingOptions

`@Incubating`. Accessed through [`MpsExtension.caching`](#mpsextension).

```kotlin
@Incubating
interface CachingOptions {
    fun extraOutputs(configure: Action<in ExtraOutputs>)
    fun ignoreBuildConcepts(vararg concepts: String)
}
```

- `extraOutputs(configure)` – adds extra output directory rules through [`ExtraOutputs`](#extraoutputs). Repeated calls
  before [`makeModulesSeparately()`](#mpsextension) add to earlier rules (for example across a convention plugin and a
  subproject's Gradle build script). Rules have no effect unless [`makeModulesSeparately()`](#mpsextension) is called.
  - **Errors:** fails configuration if called after [`makeModulesSeparately()`](#mpsextension) has been called.
- `ignoreBuildConcepts(vararg concepts)` – silences the one-time warning emitted when an unrecognized MPS build-language
  concept is recorded in `<descriptor>.deps.json` while tracking inputs of `assemble<Name>` or `check<Name>`. Each
  argument is the qualified concept name as logged in the warning (for example
  `"com.example.build.structure.CustomPlugin"`). Repeated calls before [`makeModulesSeparately()`](#mpsextension) add to
  earlier entries (for example across a convention plugin and a subproject's Gradle build script). Entries have no
  effect unless [`makeModulesSeparately()`](#mpsextension) is called.
  - **Errors:** fails configuration if any concept name is blank or if called after
    [`makeModulesSeparately()`](#mpsextension) has been called.

**Learn:** [Extra output directories](../learn/06-making-modules-separately.md#extra-output-directories),
[Incremental assemble and check tasks](../learn/06-making-modules-separately.md#incremental-assemble-and-check-tasks).

## ExtraOutputs

`@Incubating`. Configured inside [`CachingOptions.extraOutputs`](#cachingoptions).

```kotlin
@Incubating
interface ExtraOutputs {
    fun language(moduleReference: String, configure: Action<in ExtraOutputDirectories>)
    fun devkit(moduleReference: String, configure: Action<in ExtraOutputDirectories>)
    fun module(moduleReference: String, configure: Action<in ExtraOutputDirectories>)
}
```

- `language(moduleReference, configure)` – declares extra output directories via
  [`ExtraOutputDirectories`](#extraoutputdirectories) for every made own module (including build solutions) whose models
  import the language directly, import an own devkit that exports it (directly or through extended own devkits) or
  requires it via an associated generation plan, or engage it on generation. External devkits are not expanded at
  configuration time; use `devkit(...)` to match modules that import an external devkit. Unmatched rules are ignored.
- `devkit(moduleReference, configure)` – declares extra output directories for every made own module (including build
  solutions) whose models import the devkit directly or import an own devkit that extends it (directly or through
  extended own devkits). External devkits are not expanded at configuration time. Unmatched rules are ignored.
- `module(moduleReference, configure)` – declares extra output directories for the own module identified by
  `moduleReference`. Unmatched rules are ignored.
- `moduleReference` accepts an MPS module reference (`<uuid>(<name>)` or `~<foreignId>(<name>)`) or a bare module ID
  (`<uuid>` or `~<foreignId>`).
- **Errors:** fails configuration on an invalid module reference or if called after
  [`makeModulesSeparately()`](#mpsextension) has been called.

**Learn:** [Extra output directories](../learn/06-making-modules-separately.md#extra-output-directories).

## ExtraOutputDirectories

`@Incubating`. Configured inside [`ExtraOutputs.language`](#extraoutputs), [`ExtraOutputs.devkit`](#extraoutputs), or
[`ExtraOutputs.module`](#extraoutputs).

```kotlin
@Incubating
interface ExtraOutputDirectories {
    fun directory(path: String)
}
```

- `directory(path)` – declares an output directory at `path` relative to the parent of each matched module's output root
  (the module directory for standard languages and solutions; `<module>/generator` for nested generators). If a custom
  make facet also writes a `.caches` sibling directory, declare it explicitly with a second `directory("<dir>.caches")`
  call.
- **Errors:** fails configuration if `path` is blank, contains `${...}` path variables, starts with `/` or `\` or a
  Windows drive prefix, has leading/trailing whitespace in a path segment, resolves to `.`, or escapes the base
  directory via `..`; also fails if called after [`makeModulesSeparately()`](#mpsextension) has been called, or if a
  matched module's output root is the module directory itself, or if the extra output overlaps sources or another output
  directory.

**Learn:** [Extra output directories](../learn/06-making-modules-separately.md#extra-output-directories).
