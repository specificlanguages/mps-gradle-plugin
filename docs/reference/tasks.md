# Tasks reference

Public task types in package `com.specificlanguages.mps`, the tasks registered by
[`com.specificlanguages.mps`](extension.md#comspecificlanguagesmps), and the task dependency graph.

## RunAnt

`@Incubating`. Forks Ant to run an Ant file with the configured targets.

```kotlin
@DisableCachingByDefault(because = "Needs additional information about inputs and outputs")
@Incubating
abstract class RunAnt : DefaultTask() {
    abstract val javaLauncher: Property<JavaLauncher>
    abstract val classpath: ConfigurableFileCollection
    abstract val buildFile: RegularFileProperty
    abstract val targets: ListProperty<String>
    abstract val pathProperties: MapProperty<String, File>
    abstract val artifactsDirectories: ConfigurableFileCollection
    abstract val valueProperties: MapProperty<String, String>
    abstract val options: ListProperty<String>
    abstract val jvmArguments: ListProperty<String>
    abstract val environment: MapProperty<String, String>
    abstract val workingDirectory: DirectoryProperty
    abstract val preserveWorkingDirectory: Property<Boolean>

    @TaskAction
    fun build()
}
```

### Properties

- `buildFile` – Ant file passed via `-buildfile`.
- `targets` – Ant targets to run in order. No default.
- `classpath` – Ant classpath. When [`com.specificlanguages.mps`](extension.md#comspecificlanguagesmps) is applied,
  defaults to `mps.antClasspath`. Call `from(...)` to append extra JARs to the default, or `setFrom(...)` to replace it.
- `javaLauncher` – JVM used to fork Ant. Defaults to `mps.javaLauncher` when
  [`com.specificlanguages.mps`](extension.md#comspecificlanguagesmps) is applied, or the current Gradle build's
  toolchain otherwise.
- `pathProperties` – path-valued Ant properties written to `-propertyfile`. Not task inputs. Pre-configured with
  `mps_home`, `mps.home`, `build.jna.library.path`, `build.mps.config.path`, `build.mps.system.path`, `mps.log.dir`, and
  all entries of `mps.pathVariables`.
- `valueProperties` – string-valued Ant properties written to `-propertyfile`. Task inputs. Pre-configured with
  `version` (lazily evaluated from `project.version.toString()`).
- `artifactsDirectories` – artifacts directories of dependency MPS build projects. Each directory `X` is written as
  `artifacts.X`. Only directory paths are task inputs (not contents); the task depends on the tasks that produce the
  directories. For MPS build tasks, pre-configured with the artifacts directories of transitive MPS build project
  dependencies, published main builds of Gradle project dependencies, and top-level directories of extracted external
  libraries.
- `options` – extra Ant command-line options (such as `-silent` or `-verbose`). Task inputs.
- `jvmArguments` – JVM arguments passed to the forked Ant process.
- `environment` – environment variables for the forked process. Defaults to the current process environment.
- `workingDirectory` – working directory of the forked process. Defaults to the `work` subdirectory of the task's
  temporary directory.
- `preserveWorkingDirectory` – whether to preserve `workingDirectory` before running. Defaults to `false` for the
  default working directory (deleted and recreated before each run) and `true` when `workingDirectory` is set to another
  path.
- `build()` – prepares `workingDirectory`, writes `ant.properties` into the task's temporary directory, and forks Ant
  with `targets`.

Properties are written into `ant.properties` in the task's temporary directory and passed via `-propertyfile` in
increasing precedence: `artifactsDirectories`, then `pathProperties`, then `valueProperties`.

The plugin attaches [`MpsExtension.parallelismService`](extension.md#mpsextension) to `antGenerate<Name>` and
`check<Name>` tasks, but not to `assemble<Name>` or user-registered `RunAnt` tasks; call
`usesService(mps.parallelismService)` on custom `RunAnt` tasks that launch MPS.

`RunAnt` declares no outputs by default and is `@DisableCachingByDefault`, so standalone tasks always run unless you
configure `inputs`, `outputs`, and optionally `outputs.cacheIf { true }` yourself. When
[`MpsExtension.makeModulesSeparately`](extension.md#mpsextension) is enabled, the plugin declares incremental inputs and
outputs on `assemble<Name>` and `check<Name>` so unchanged tasks are marked `UP-TO-DATE` (while keeping caching off by
default).

**Learn:** [Running arbitrary Ant targets](../learn/05-build-lifecycle.md#running-arbitrary-ant-targets),
[Limiting parallel MPS tasks](../learn/05-build-lifecycle.md#limiting-parallel-mps-tasks),
[Incremental assemble and check tasks](../learn/06-making-modules-separately.md#incremental-assemble-and-check-tasks),
[Run a custom Ant target](../guides/run-custom-ant-targets.md#opting-a-runant-task-into-up-to-date-checks-or-caching).

## MakeTask

`@Incubating`. Abstract base class of [`MakeBuildSolutions`](#makebuildsolutions) and
[`MakeModuleCycle`](#makemodulecycle). Gradle builds should not create or subclass `MakeTask` directly; configure
existing tasks with `tasks.withType<MakeTask>().configureEach { ... }`.

```kotlin
@DisableCachingByDefault(because = "Subclasses decide whether they are cacheable")
@Incubating
abstract class MakeTask : DefaultTask() {
    // User-configurable worker JVM properties (with plugin conventions)
    abstract val javaLauncher: Property<JavaLauncher>
    abstract val maxHeapSize: Property<String>
    abstract val workerDirectory: DirectoryProperty

    // Plugin-managed inputs and outputs
    abstract val modulesToLoad: ConfigurableFileCollection
    abstract val moduleIds: ListProperty<String>
    abstract val externalModuleIds: ListProperty<String>
    abstract val moduleSources: ConfigurableFileCollection
    abstract val dependencySources: ConfigurableFileCollection
    abstract val dependencyOutputs: ConfigurableFileCollection
    abstract val outputDirectories: ConfigurableFileCollection
    abstract val extraOutputPathsByModule: MapProperty<String, List<String>>
    abstract val mpsHome: DirectoryProperty
    abstract val mpsDistribution: ConfigurableFileCollection
    abstract val artifactRoots: ConfigurableFileCollection
    abstract val pathVariables: MapProperty<String, File>
    abstract val workerClasspath: ConfigurableFileCollection
}
```

### User-configurable properties

- `javaLauncher` – JVM of the make worker. Defaults to `mps.javaLauncher`.
- `maxHeapSize` – maximum heap size of the make worker (`-Xmx` format). Defaults to `"2g"`.
- `workerDirectory` – base directory under which each make worker process acquires an isolated `worker-<n>` subdirectory
  for MPS configuration, system, and log files (cleaned on worker start). Defaults to `build/tmp/mpsMakeWorker`.

Keep `javaLauncher`, `maxHeapSize`, and `workerDirectory` uniform across `MakeTask` instances so tasks share the same
make worker processes.

### Plugin-managed properties

- `modulesToLoad` – descriptors of modules loaded into the make worker.
- `moduleIds` – module IDs of the own modules to make.
- `externalModuleIds` – module IDs of external modules verified as loaded at execution time (set when
  [`MpsExtension.makeModulesSeparately`](extension.md#mpsextension) is enabled).
- `moduleSources` – model roots and Java libraries of the modules being made.
- `dependencySources` – model roots and Java libraries of loaded modules that are not being made.
- `dependencyOutputs` – generated outputs of loaded own modules and per-module variant files from opted-in Gradle
  project dependencies.
- `outputDirectories` – directories written by MPS for the target modules, deleted before making.
- `extraOutputPathsByModule` – sorted relative extra output paths per target module ID (selective cache key).
- `mpsHome` – MPS home directory (`@Internal`, fingerprinted by `mpsDistribution`; if overridden per task, replace
  `mpsDistribution` with `setFrom` to match).
- `mpsDistribution` – MPS distribution archive (or `lib/**`, `plugins/**`, `languages/**` when `mpsHome` is overridden)
  used to fingerprint MPS.
- `artifactRoots` – artifact roots scanned recursively by the make worker for packaged modules.
- `pathVariables` – path variables from `mps.pathVariables`.
- `workerClasspath` – plugin worker code and `mpsMakeWorker` (`project-loader`).

All file inputs use relative path sensitivity; see
[Build caching and relocatability](../learn/06-making-modules-separately.md#build-caching-and-relocatability) for
caching scope and relocatability caveats.

All `MakeTask` tasks automatically use [`MpsExtension.parallelismService`](extension.md#mpsextension).

**Learn:** [Generating Ant build scripts](../learn/05-build-lifecycle.md#generating-ant-build-scripts),
[Limiting parallel MPS tasks](../learn/05-build-lifecycle.md#limiting-parallel-mps-tasks),
[Parallel make workers](../learn/06-making-modules-separately.md#parallel-make-workers).

## MakeBuildSolutions

`@Incubating`, `@CacheableTask`. Subtype of [`MakeTask`](#maketask) used for the `generateBuildScripts` task.

```kotlin
@CacheableTask
@Incubating
abstract class MakeBuildSolutions : MakeTask() {
    abstract val useExecuteGenerators: Property<Boolean>
    abstract val buildSolutionDescriptorsByProject: MapProperty<Directory, List<RegularFile>>
    abstract val generateBackendClasspath: ConfigurableFileCollection
    abstract val environment: MapProperty<String, String>
    abstract val missingDepsFiles: ListProperty<File>
    abstract val listedModuleDescriptors: ConfigurableFileCollection
    abstract val antBuildScripts: ConfigurableFileCollection

    @TaskAction
    fun make()
}
```

- `useExecuteGenerators` – when `true` (the default without
  [`MpsExtension.makeModulesSeparately`](extension.md#mpsextension)), generates Ant build scripts with
  `execute-generators` without task state tracking (requiring no `.deps.json` files unless
  [`MpsExtension.buildsFromBuildSolutions`](extension.md#mpsextension) is used). When `false`, runs in the cacheable
  make worker.
- `buildSolutionDescriptorsByProject` – build solution descriptors grouped by MPS project directory, used in
  `execute-generators` mode.
- `generateBackendClasspath` – `execute-generators` backend classpath (populated from the `executeGenerators`
  configuration in `execute-generators` mode).
- `environment` – environment variables passed to `execute-generators`. Defaults to the current process environment.
- `missingDepsFiles` – missing `<descriptor>.deps.json` files detected during configuration; when non-empty, `make()`
  fails immediately directing the user to run `updateModuleDeps`.
- `listedModuleDescriptors` – descriptors of listed modules read by MPS when generating Ant build scripts. Set by the
  plugin when [`MpsExtension.makeModulesSeparately`](extension.md#mpsextension) is enabled.
- `antBuildScripts` – Ant build scripts written by MPS. Declared as outputs only when
  [`MpsExtension.makeModulesSeparately`](extension.md#mpsextension) is enabled; otherwise the task does not track state
  and runs every time.
- `make()` – fails if `missingDepsFiles` is non-empty, otherwise generates Ant build scripts via `execute-generators` or
  the make worker.

**Learn:** [Generating Ant build scripts](../learn/05-build-lifecycle.md#generating-ant-build-scripts).

## MakeModuleCycle

`@Incubating`, `@CacheableTask`. Subtype of [`MakeTask`](#maketask) used for `make_<module>` and `make_<module>_cycle`
tasks.

```kotlin
@CacheableTask
@Incubating
abstract class MakeModuleCycle : MakeTask() {
    abstract val generatorOptions: MakeGeneratorOptions
    abstract val javaLevel: Property<String>

    @TaskAction
    fun make()
}
```

- `generatorOptions` – [`MakeGeneratorOptions`](#makegeneratoroptions) read from the owning MPS build project.
- `javaLevel` – Java language level read from the owning MPS build project's Java options (`@Optional`).
- `make()` – deletes `outputDirectories` and runs the make request in a make worker.

**Learn:** [Make tasks and module cycles](../learn/06-making-modules-separately.md#make-tasks-and-module-cycles).

## MakeGeneratorOptions

`@Incubating`. Nested input of [`MakeModuleCycle`](#makemodulecycle), populated by the plugin from
`BuildMps_GeneratorOptions` in the MPS build project (or MPS build-language defaults when omitted).

```kotlin
@Incubating
abstract class MakeGeneratorOptions {
    abstract val strict: Property<Boolean>
    abstract val parallelThreads: Property<Int>
    abstract val inplace: Property<Boolean>
    abstract val hideWarnings: Property<Boolean>
    abstract val createStaticRefs: Property<Boolean>
}
```

- `strict` – whether the generator runs in strict mode. Defaults to `true`.
- `parallelThreads` – number of generator threads (parallel generation is active when `> 1` and `strict` is `true`).
  Defaults to `8`.
- `inplace` – whether transformations run in place. Defaults to `false`.
- `hideWarnings` – whether warnings about children in a wrong role are hidden. Defaults to `false`.
- `createStaticRefs` – whether static references are created instead of dynamic references. Defaults to `true`.

**Learn:** [Make tasks and module cycles](../learn/06-making-modules-separately.md#make-tasks-and-module-cycles).

## ExtractModuleDeps

`@Incubating`. Extracts or verifies checked-in `<descriptor>.deps.json` files for one or more MPS projects using MPS's
own APIs in `EnvironmentKind.MPS`. Used for the `updateModuleDeps` and `checkModuleDeps` tasks.

```kotlin
@DisableCachingByDefault(because = "Modifies or checks checked-in source-tree .deps.json files")
@Incubating
abstract class ExtractModuleDeps : DefaultTask() {
    abstract val mpsProjectDirectories: ListProperty<File>
    abstract val checkOnly: Property<Boolean>
    abstract val mpsHome: DirectoryProperty
    abstract val artifactRoots: ConfigurableFileCollection
    abstract val pathVariables: MapProperty<String, File>
    abstract val workerClasspath: ConfigurableFileCollection
    abstract val javaLauncher: Property<JavaLauncher>
    abstract val maxHeapSize: Property<String>
    abstract val workerDirectory: DirectoryProperty

    @TaskAction
    fun run()
}
```

- `mpsProjectDirectories` – MPS project directories to open and extract. Defaults to the MPS project directories of
  `mps.builds` and build solutions passed to [`MpsExtension.buildsFromBuildSolutions`](extension.md#mpsextension) (or
  the Gradle project directory if it contains `.mps/`). Project library entries declared in each MPS project's
  `.mps/libraries.xml` are also loaded alongside `artifactRoots`.
- `checkOnly` – `false` for `updateModuleDeps` (writes updated `.deps.json` files), `true` for `checkModuleDeps` (fails
  with a diff if any `.deps.json` file is missing or out of date).
- `mpsHome`, `artifactRoots`, `pathVariables`, `workerClasspath`, `javaLauncher`, `maxHeapSize`, `workerDirectory` –
  worker configuration matching [`MakeTask`](#maketask) (default `workerDirectory` is `build/tmp/mpsModuleDepsWorker`).
- `run()` – opens each directory in `mpsProjectDirectories` inside an `EnvironmentKind.MPS` worker (using a fresh
  classloader per invocation) and either writes changed `.deps.json` files (`checkOnly = false`) or fails with a
  line-level diff if any file is missing or differs from disk (`checkOnly = true`). Does no work (`didWork = false`)
  when `mpsProjectDirectories` resolves to no existing directories.

All `ExtractModuleDeps` tasks automatically use [`MpsExtension.parallelismService`](extension.md#mpsextension).

**Learn:**
[Checked-in module dependency files](../learn/06-making-modules-separately.md#checked-in-module-dependency-files-depsjson),
[Limiting parallel MPS tasks](../learn/05-build-lifecycle.md#limiting-parallel-mps-tasks).

## Registered tasks

### Project-wide tasks

| Task                   | Type                                        | Group          | Purpose                                                                                                                                                                                                                                                                                   |
| ---------------------- | ------------------------------------------- | -------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `setup`                | Lifecycle                                   | `build setup`  | Runs the tasks producing `mps.externalLibraryDirectories` (`resolveMpsLibraries` by default), every `resolve<Name>` task, and `:setup` of direct Gradle project dependencies.                                                                                                             |
| `resolveMpsLibraries`  | `Sync`                                      | `build setup`  | Downloads and extracts external libraries into `build/dependencies` by default. Configure it as a Gradle `Sync` task (e.g. `into(...)`, `exclude(...)`) to change its destination or filter archive entries.                                                                              |
| `updateModuleDeps`     | [`ExtractModuleDeps`](#extractmoduledeps)   | `build setup`  | Depends on `setup`. Extracts and writes checked-in `<descriptor>.deps.json` files for the Gradle project's MPS projects.                                                                                                                                                                  |
| `checkModuleDeps`      | [`ExtractModuleDeps`](#extractmoduledeps)   | `verification` | Depends on `setup` and runs after `updateModuleDeps` when both are scheduled. Verifies that checked-in `<descriptor>.deps.json` files match the MPS projects, failing with a diff on drift.                                                                                               |
| `generateBuildScripts` | [`MakeBuildSolutions`](#makebuildsolutions) | `build`        | Generates Ant build scripts from the build solutions (via `execute-generators` by default, or in a cacheable make worker when making modules separately).                                                                                                                                 |
| `generate`             | Lifecycle                                   | `build`        | Depends on `generateBuildScripts` and `generate<Name>` of every MPS build.                                                                                                                                                                                                                |
| `zip`                  | `Zip`                                       | `build`        | Packages artifacts directories of all published [`MainBuild`](builds.md#mainbuild) entries into a zip archive.                                                                                                                                                                            |
| `assemble`             | Lifecycle (`base`)                          | `build`        | Depends on `assemble<Name>` of all [`MainBuild`](builds.md#mainbuild) entries (published and unpublished).                                                                                                                                                                                |
| `test`                 | Lifecycle                                   | `verification` | Depends on `check<Name>` of all [`TestBuild`](builds.md#testbuild) entries.                                                                                                                                                                                                               |
| `check`                | Lifecycle (`base`)                          | `verification` | Depends on `test`.                                                                                                                                                                                                                                                                        |
| `cleanMpsGenerated`    | `DefaultTask`                               | `build`        | Deletes `source_gen`, `source_gen.caches`, `classes_gen`, `test_gen`, and `test_gen.caches` under each MPS build's `mpsProjectDirectory`, plus planned extra output directories when making modules separately. Skips symlinks, hidden directories, the build directory, and subprojects. |
| `clean`                | `Delete` (`base`)                           | `build`        | Depends on `cleanMpsGenerated`.                                                                                                                                                                                                                                                           |

### Per-entry tasks

- `resolve<Name>` (`Sync`, group `build setup`) – one per [`BundledDependency`](builds.md#bundleddependency) in
  `mps.bundledDependencies`. Syncs resolved artifacts into `destinationDir` with versions stripped.
- `generate<Name>` (lifecycle, group `build`) – one per [`MpsBuild`](builds.md#mpsbuild). Depends on `antGenerate<Name>`
  by default, or on `generateBuildScripts` and the MPS build's `make_*` tasks when making modules separately.
- `antGenerate<Name>` ([`RunAnt`](#runant)) – one per [`MpsBuild`](builds.md#mpsbuild). Runs the Ant `generate` target.
- `assemble<Name>` ([`RunAnt`](#runant), group `build`) – one per [`MainBuild`](builds.md#mainbuild). Runs Ant `clean`
  and `assemble`.
- `check<Name>` ([`RunAnt`](#runant), group `build`) – one per [`TestBuild`](builds.md#testbuild). Runs Ant `clean` and
  `check`.
- `make_<module>` / `make_<module>_cycle` ([`MakeModuleCycle`](#makemodulecycle), group `mps make`) – registered by
  [`MpsExtension.makeModulesSeparately`](extension.md#mpsextension), one per made listed module or module cycle.

**Learn:** [Preparing for design time](../learn/05-build-lifecycle.md#preparing-for-design-time),
[Generating, assembling, and testing](../learn/05-build-lifecycle.md#generating-assembling-and-testing),
[Make tasks and module cycles](../learn/06-making-modules-separately.md#make-tasks-and-module-cycles).

## Task dependency graph

With a bundled dependency `commonsLang`, a [`MainBuild`](builds.md#mainbuild) named `foo`, and a
[`TestBuild`](builds.md#testbuild) named `tests` that depends on `foo`, the standard Ant-based task graph is:

```mermaid
flowchart RL
    setup["`_setup_`"] --> resolveCommonsLang
    setup --> resolveMpsLibraries
    generateBuildScripts --> setup
    generateFoo["`_generateFoo_`"] --> antGenerateFoo
    antGenerateFoo --> generateBuildScripts
    assembleFoo --> generateFoo
    assembleFoo --> generateBuildScripts
    generateTests["`_generateTests_`"] --> antGenerateTests
    antGenerateTests --> assembleFoo
    antGenerateTests --> generateBuildScripts
    checkTests --> generateTests
    checkTests --> assembleFoo
    checkTests --> generateBuildScripts
    generate["`_generate_`"] --> generateBuildScripts
    generate --> generateFoo
    generate --> generateTests
    zip --> assembleFoo
    assemble["`_assemble_`"] --> assembleFoo
    test["`_test_`"] --> checkTests
    check["`_check_`"] --> test
```

When [`MpsExtension.makeModulesSeparately`](extension.md#mpsextension) is called, `generateFoo` and `generateTests`
depend on `generateBuildScripts` and their `make_<module>` / `make_<module>_cycle` tasks instead of `antGenerateFoo` and
`antGenerateTests`. The make tasks of `tests` depend directly on the make tasks of the modules they need from `foo`,
while `checkTests` still depends on `assembleFoo`.

**Learn:** [Generating, assembling, and testing](../learn/05-build-lifecycle.md#generating-assembling-and-testing),
[Why make modules separately](../learn/06-making-modules-separately.md#why-make-modules-separately).
