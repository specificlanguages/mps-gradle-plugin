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
- `environment` – environment variables for the forked process. Defaults to the current process environment, overlaid
  with [`MpsExtension.environment`](extension.md#mpsextension) when
  [`com.specificlanguages.mps`](extension.md#comspecificlanguagesmps) is applied.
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

`@Incubating`. Public task interface extending Gradle's `Task`, implemented by the cacheable (`@CacheableTask`)
`makeBuildSolutionsUsingWorker` and `make_<module>` / `make_<module>_cycle` tasks registered when
[`MpsExtension.makeModulesSeparately`](extension.md#mpsextension) is enabled. Target all make tasks at once with
`tasks.withType<MakeTask>().configureEach { ... }`; the plugin manages all task registration, worker configuration, and
internal wiring.

```kotlin
@Incubating
interface MakeTask : Task
```

Worker JVM settings ([`MpsExtension.javaLauncher`](extension.md#mpsextension),
[`MpsExtension.maxHeapSize`](extension.md#mpsextension), and [`MpsExtension.environment`](extension.md#mpsextension))
are configured once on [`MpsExtension`](extension.md#mpsextension) so make tasks share make worker processes uniformly.
Each make worker process acquires an isolated `worker-<n>` subdirectory under `<settingsDir>/.gradle/mps-make-worker`
(wiped on worker start), allowing Gradle projects in the same Gradle build with matching settings to share make worker
processes automatically.

### Plugin-managed inputs and outputs

The plugin wires all make-worker inputs and outputs internally from [`MpsExtension`](extension.md#mpsextension) and
checked-in `<descriptor>.deps.json` files:

- **Inputs:** descriptors of loaded modules, module IDs to make, required external module IDs, model roots and Java
  libraries of target and dependency modules, generated outputs of loaded own modules and per-module variants of
  opted-in Gradle project dependencies, configured extra output directory rules per target module, the MPS distribution
  (the cached archive when extracted by `mps-platform-cache`, or `lib/**`, `plugins/**`, `languages/**` when `mpsHome`
  is overridden), artifact roots (`mps.externalLibraryDirectories` and non-opted-in Gradle project dependency artifacts
  directories), and the worker classpath (`mpsMakeWorker`). `makeBuildSolutionsUsingWorker` additionally tracks listed
  module descriptors as inputs and generated Ant build scripts as outputs; `make_<module>` / `make_<module>_cycle` tasks
  also track the generator options (`BuildMps_GeneratorOptions`, or MPS build-language defaults when omitted) and Java
  language level read from their owning MPS build project.
- **Outputs:** the directories written by MPS for the target modules (deleted before making).
- **Non-input configuration:** `mps.mpsHome`, `mps.maxHeapSize`, `mps.pathVariables`, and `mps.environment`.

All file inputs use relative path sensitivity; see
[Build caching and relocatability](../learn/06-making-modules-separately.md#build-caching-and-relocatability) for
caching scope and relocatability caveats.

All `MakeTask` tasks automatically use [`MpsExtension.parallelismService`](extension.md#mpsextension).

**Learn:** [Generating Ant build scripts](../learn/05-build-lifecycle.md#generating-ant-build-scripts),
[Limiting parallel MPS tasks](../learn/05-build-lifecycle.md#limiting-parallel-mps-tasks),
[Make tasks and module cycles](../learn/06-making-modules-separately.md#make-tasks-and-module-cycles),
[Parallel make workers](../learn/06-making-modules-separately.md#parallel-make-workers).

## Registered tasks

### Project-wide tasks

| Task                             | Type                        | Group          | Purpose                                                                                                                                                                                                                                                                                                                                                |
| -------------------------------- | --------------------------- | -------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `setup`                          | Lifecycle                   | `build setup`  | Runs the tasks producing `mps.externalLibraryDirectories` (`resolveMpsLibraries` by default), every `resolve<Name>` task, and `:setup` of direct Gradle project dependencies.                                                                                                                                                                          |
| `resolveMpsLibraries`            | `Sync`                      | `build setup`  | Downloads and extracts external libraries into `build/dependencies` by default. Configure it as a Gradle `Sync` task (e.g. `into(...)`, `exclude(...)`) to change its destination or filter archive entries.                                                                                                                                           |
| `updateModuleDeps`               | Internal worker task        | `build setup`  | Depends on `setup`. Opens each directory in [`mps.mpsProjectDirectories`](extension.md#mpsextension) in an `EnvironmentKind.MPS` worker (under `<settingsDir>/.gradle/mps-module-deps-worker`) and writes checked-in `<descriptor>.deps.json` files.                                                                                                   |
| `checkModuleDeps`                | Internal worker task        | `verification` | Depends on `setup` and runs after `updateModuleDeps` when both are scheduled. Verifies that checked-in `<descriptor>.deps.json` files match [`mps.mpsProjectDirectories`](extension.md#mpsextension), failing with a line-level diff on drift.                                                                                                         |
| `makeBuildSolutionsUsingBackend` | Internal (`@UntrackedTask`) | —              | Depends on `setup`. Runs `execute-generators` (`executeGenerators` configuration) against each MPS project to generate Ant build scripts without requiring `.deps.json` files.                                                                                                                                                                         |
| `makeBuildSolutionsUsingWorker`  | [`MakeTask`](#maketask)     | —              | Registered by [`mps.makeModulesSeparately()`](extension.md#mpsextension). Depends on `setup`. Makes the build solutions in the cacheable make worker to generate Ant build scripts.                                                                                                                                                                    |
| `generateAntBuildScripts`        | Lifecycle                   | `build`        | Depends on `makeBuildSolutionsUsingBackend` by default, or on `makeBuildSolutionsUsingWorker` when [`mps.makeModulesSeparately()`](extension.md#mpsextension) is enabled.                                                                                                                                                                              |
| `generate`                       | Lifecycle                   | `build`        | Depends on `generateAntBuildScripts` and `generate<Name>` of every MPS build.                                                                                                                                                                                                                                                                          |
| `zip`                            | `Zip`                       | `build`        | Packages artifacts directories of all published [`MainBuild`](builds.md#mainbuild) entries into a zip archive.                                                                                                                                                                                                                                         |
| `assemble`                       | Lifecycle (`base`)          | `build`        | Depends on `assemble<Name>` of all [`MainBuild`](builds.md#mainbuild) entries (published and unpublished).                                                                                                                                                                                                                                             |
| `test`                           | Lifecycle                   | `verification` | Depends on `check<Name>` of all [`TestBuild`](builds.md#testbuild) entries.                                                                                                                                                                                                                                                                            |
| `check`                          | Lifecycle (`base`)          | `verification` | Depends on `test`.                                                                                                                                                                                                                                                                                                                                     |
| `cleanMpsGenerated`              | `DefaultTask`               | `build`        | Deletes `source_gen`, `source_gen.caches`, `classes_gen`, `test_gen`, and `test_gen.caches` under each MPS build's `mpsProjectDirectory` and [`mps.mpsProjectDirectories`](extension.md#mpsextension), plus planned extra output directories when making modules separately. Skips symlinks, hidden directories, the build directory, and subprojects. |
| `clean`                          | `Delete` (`base`)           | `build`        | Depends on `cleanMpsGenerated`.                                                                                                                                                                                                                                                                                                                        |

### Per-entry tasks

- `resolve<Name>` (`Sync`, group `build setup`) – one per [`BundledDependency`](builds.md#bundleddependency) in
  `mps.bundledDependencies`. Syncs resolved artifacts into `destinationDir` with versions stripped.
- `generate<Name>` (lifecycle, group `build`) – one per [`MpsBuild`](builds.md#mpsbuild). Depends on `antGenerate<Name>`
  by default, or on `generateAntBuildScripts` and the MPS build's `make_*` tasks when making modules separately.
- `antGenerate<Name>` ([`RunAnt`](#runant)) – one per [`MpsBuild`](builds.md#mpsbuild). Runs the Ant `generate` target.
- `assemble<Name>` ([`RunAnt`](#runant), group `build`) – one per [`MainBuild`](builds.md#mainbuild). Runs Ant `clean`
  and `assemble`.
- `check<Name>` ([`RunAnt`](#runant), group `build`) – one per [`TestBuild`](builds.md#testbuild). Runs Ant `clean` and
  `check`.
- `make_<module>` / `make_<module>_cycle` ([`MakeTask`](#maketask), group `mps make`) – registered by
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
    makeBuildSolutionsUsingBackend --> setup
    generateAntBuildScripts["`_generateAntBuildScripts_`"] --> makeBuildSolutionsUsingBackend
    generateFoo["`_generateFoo_`"] --> antGenerateFoo
    antGenerateFoo --> generateAntBuildScripts
    assembleFoo --> generateFoo
    assembleFoo --> generateAntBuildScripts
    generateTests["`_generateTests_`"] --> antGenerateTests
    antGenerateTests --> assembleFoo
    antGenerateTests --> generateAntBuildScripts
    checkTests --> generateTests
    checkTests --> assembleFoo
    checkTests --> generateAntBuildScripts
    generate["`_generate_`"] --> generateAntBuildScripts
    generate --> generateFoo
    generate --> generateTests
    zip --> assembleFoo
    assemble["`_assemble_`"] --> assembleFoo
    test["`_test_`"] --> checkTests
    check["`_check_`"] --> test
```

When [`MpsExtension.makeModulesSeparately`](extension.md#mpsextension) is called, `generateAntBuildScripts` depends on
`makeBuildSolutionsUsingWorker` instead of `makeBuildSolutionsUsingBackend`, and `generateFoo` and `generateTests`
depend on `generateAntBuildScripts` and their `make_<module>` / `make_<module>_cycle` tasks instead of `antGenerateFoo`
and `antGenerateTests`. The make tasks of `tests` depend directly on the make tasks of the modules they need from `foo`,
while `checkTests` still depends on `assembleFoo`.

**Learn:** [Generating, assembling, and testing](../learn/05-build-lifecycle.md#generating-assembling-and-testing),
[Why make modules separately](../learn/06-making-modules-separately.md#why-make-modules-separately).
