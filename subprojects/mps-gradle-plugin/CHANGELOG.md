# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/), and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

This major release unifies plugin configuration under a single `mps` extension (`MpsExtension`), streamlines
multi-project and transitive dependency handling (including the new `embedded` configuration), and adds experimental
support for checked-in `<descriptor>.deps.json` module dependency files (`updateModuleDeps`, `checkModuleDeps`),
deriving MPS builds from build solutions (`mps.buildsFromBuildSolutions(...)`), and replacing the monolithic Ant
generate step with cacheable, parallel per-module make tasks (`mps.makeModulesSeparately()`), including devkit
generation plans.

For step-by-step upgrade instructions and a full before/after checklist, see
[Migrate from 2.x to 3.0](../../docs/guides/migrate-from-2-to-3.md).

### Added

- `embedded` configuration for embedded dependencies whose packaged modules are included in this Gradle project's zip
  and omitted from published dependencies. See
  [Embedded dependencies](../../docs/learn/04-dependencies.md#embedded-dependencies).
- Automatic discovery of dependency artifacts directories by Ant build scripts without manual path variables or
  build-model locations, enabling transitive MPS build project dependencies on MPS versions with
  [MPS-39543](https://youtrack.jetbrains.com/issue/MPS-39543/Build-language-allow-transitive-dependencies) (2026.1 and
  later).
- `MpsExtension.environment`: additional environment variables merged on top of the current process environment for
  processes started by `RunAnt`, `MakeTask`s, `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, and
  `checkModuleDeps`.
- `MpsExtension.maxHeapSize`: maximum heap size (`-Xmx`, default `"2g"`) for MPS processes started by `MakeTask`s,
  `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, and `checkModuleDeps` (excluding `RunAnt`).
- `MpsExtension.mpsProjectDirectories` (experimental): `ConfigurableFileCollection` of MPS project directories extracted
  or verified by `updateModuleDeps` and `checkModuleDeps`, and cleaned by `cleanMpsGenerated` (defaults to the distinct
  `MpsBuild.mpsProjectDirectory` directories of `mps.builds`, or the Gradle project directory if `.mps/` exists;
  supports `from(...)` and `setFrom(...)`).
- `RunAnt.artifactsDirectories`: passes each dependency artifacts directory `X` to Ant as `artifacts.X`, tracking only
  directory paths as task inputs.
- `generate`: lifecycle task depending on `generateAntBuildScripts` and `generate<Name>` of every MPS build (published
  and unpublished main builds, and test builds).
- `updateModuleDeps` and `checkModuleDeps` (experimental): extract and verify checked-in per-module
  `<descriptor>.deps.json` files using MPS's own APIs in `EnvironmentKind.MPS`, including devkit `<generation-plan>`
  dependencies (plan modules, required languages, and required generators).
- `mps.buildsFromBuildSolutions(...)` (experimental): reads the given build solution descriptors and their XML build
  models (`.mps` or file-per-root `.model`/`*.mpsr`) and populates `mps.builds` with `MainBuild` and `TestBuild`
  entries, conventions (`mpsProjectDirectory`, `antBuildScript`, `artifactsDirectory`), and `dependsOn` edges between
  derived MPS builds of the same Gradle project (including across multiple calls in either order), coexisting with
  manually declared MPS builds and leaving `mps.builds` open for overrides and manual MPS builds. See
  [Deriving MPS builds from build solutions](../../docs/learn/03-mps-builds.md#deriving-mps-builds-from-build-solutions).
- `mps.makeModulesSeparately()` (experimental): reads checked-in `<descriptor>.deps.json` files (failing fast during
  configuration if any are missing; pass `-Pmps.makeModulesSeparately=false` to disable cleanly for bootstrapping
  `updateModuleDeps` or falling back to Ant) to replace the Ant generate step of main and test builds with cacheable
  per-module and per-cycle make tasks (`make_<module>`, `make_<module>_cycle`) in MPS make order (with separate tasks
  for generators) and switches `generateAntBuildScripts` from `makeBuildSolutionsUsingBackend` to the cacheable
  `makeBuildSolutionsUsingWorker` task running in a long-lived MPS make worker. Locks `mps.builds` and snapshotted
  properties (`pathVariables`, `buildSolutionDescriptor`, `antBuildScript`, `MainBuild.published`, and `mps.caching`
  rules) against further changes. Opted-in Gradle projects expose per-module variants (with transitive forwarding across
  `api` and `embedded` Gradle project dependencies) so downstream make tasks load only needed upstream modules without
  assembling upstream MPS builds, falling back to artifacts directories for Ant-generated Gradle project dependencies.
  Make tasks verify required external module IDs and directly imported devkit generation plans at execution time. See
  [Making modules separately](../../docs/learn/06-making-modules-separately.md).
- `mps.caching { extraOutputs { ... } }` (`CachingOptions`, `ExtraOutputs`, `ExtraOutputDirectories`, experimental):
  declare extra output directories by language, devkit, or module (additively across repeated calls before
  `makeModulesSeparately()`) for make tasks to delete before running, cache, forward across Gradle project dependencies,
  and clean in `cleanMpsGenerated`. See
  [Extra output directories](../../docs/learn/06-making-modules-separately.md#extra-output-directories).
- Incremental `UP-TO-DATE` tracking for `assemble<Name>` and `check<Name>` when `mps.makeModulesSeparately()` is enabled
  (while keeping `RunAnt` `@DisableCachingByDefault`): `assemble<Name>` declares `artifactsDirectory` as its output
  (enabling `from(build.assembleTask)` and keeping `zip` and unchanged upstream MPS builds `UP-TO-DATE`), `check<Name>`
  declares individual JUnit XML report files extracted from `BuildAspect_MpsTestModules`, and both track the MPS
  distribution, `artifactsDirectories` contents, listed module sources and non-cache make task outputs, and file inputs
  extracted into `<descriptor>.deps.json` from the MPS build project. Unrecognized build-language concepts emit a
  one-time warning and can be silenced with `mps.caching { ignoreBuildConcepts(...) }`
  (`CachingOptions.ignoreBuildConcepts`, experimental). See
  [Incremental assemble and check tasks](../../docs/learn/06-making-modules-separately.md#incremental-assemble-and-check-tasks).
- `MakeTask` (experimental): public task interface extending `Task` implemented by `makeBuildSolutionsUsingWorker` and
  all `make_<module>` / `make_<module>_cycle` tasks, for targeting all make tasks at once with
  `tasks.withType<MakeTask>()`. Worker JVM settings (`javaLauncher`, `maxHeapSize`, `environment`) are configured once
  on `MpsExtension` so make tasks share make worker processes uniformly.
- `MpsAttributes`: public Gradle attribute constants (`CONTENTS`, `CONTENTS_ARTIFACTS`, `CONTENTS_BUILD_SOLUTIONS`) for
  selecting MPS variants of `apiElements` in custom configurations and artifact views. See
  [Configurations, component, and Gradle properties](../../docs/reference/configurations-and-properties.md#attributes).
- Shared MPS task parallelism service (`MpsExtension.parallelismService`, experimental): a build-wide Gradle
  `BuildService` caps concurrent MPS-running tasks across the Gradle build to
  `max(1, min(cpus / 4, (physicalMemory - 8 GiB) / 3 GiB))` (further limited by `--max-workers`) and is overridable with
  `com.specificlanguages.mps.maxParallelMpsTasks`. Wired automatically onto `MakeTask`s
  (`makeBuildSolutionsUsingWorker`, `make_*`), `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, `checkModuleDeps`,
  MPS-spawning `RunAnt` tasks (`antGenerate<Name>`, `check<Name>`), and mbeddr plugin tasks (`MpsCheck`, `MpsExecute`,
  `MpsGenerate`, `MpsMigrate`, `Remigrate`), while leaving `assemble<Name>` and custom `RunAnt` tasks uncapped unless
  they call `usesService(mps.parallelismService)`. Make tasks run concurrently across isolated `worker-<n>` processes
  under `<settingsDir>/.gradle/mps-make-worker` (sharing make workers across subprojects with matching settings). See
  [Limiting parallel MPS tasks](../../docs/learn/05-build-lifecycle.md#limiting-parallel-mps-tasks) and
  [Parallel make workers](../../docs/learn/06-making-modules-separately.md#parallel-make-workers).
- `BundledDependency` now implements Gradle's `Dependencies` interface, allowing `dependency(project(":..."))` directly
  in `mps.bundledDependencies`. See [Bundled dependencies](../../docs/learn/04-dependencies.md#bundled-dependencies).

### Changed

- **Breaking:** Unified plugin configuration under a single `mps` extension (`MpsExtension`), replacing the top-level
  `mpsDefaults` (`MpsDefaultsExtension`), `mpsBuilds`, and `bundledDependencies` extensions with `mps.builds` and
  `mps.bundledDependencies`, and replacing `mpsDefaults.mpsLibrariesDirectory` with `mps.externalLibraryDirectories`
  (`ConfigurableFileCollection`, defaulting to the output of `resolveMpsLibraries` in `build/dependencies`). Customize
  `resolveMpsLibraries` directly as a `Sync` task to move or filter its extraction, or override
  `mps.externalLibraryDirectories` to share externally-managed external library directories across Gradle projects
  without running `resolveMpsLibraries`.
- **Breaking:** Renamed `MpsBuild.buildFile` to `antBuildScript` and `MpsBuild.buildArtifactsDirectory` to
  `artifactsDirectory`.
- **Breaking:** Removed `GenerateBuildScripts` and replaced `generateBuildScripts` with the `generateAntBuildScripts`
  lifecycle task (`Task`), moving `GenerateBuildScripts.environment` to `MpsExtension.environment` and JVM heap
  configuration to `MpsExtension.maxHeapSize`. By default `generateAntBuildScripts` delegates to
  `makeBuildSolutionsUsingBackend` (using the `executeGenerators` configuration) as in 2.x without requiring
  `.deps.json` files; when `mps.makeModulesSeparately()` is enabled, it delegates to the cacheable
  `makeBuildSolutionsUsingWorker` task (`MakeTask`, using the `mpsMakeWorker` configuration for `project-loader`),
  loading only the modules needed to generate the build solutions. See
  [Generating Ant build scripts](../../docs/learn/05-build-lifecycle.md#generating-ant-build-scripts).
- **Breaking:** `generate<Name>` is now a lifecycle task (`MpsBuild.generateTask` is `TaskProvider<Task>`). The Ant
  `generate` target runs in `antGenerate<Name>`, which `generate<Name>` depends on unless the Gradle project makes
  modules separately.
- **Breaking:** `setup` no longer builds Gradle project dependencies or extracts them into `build/dependencies`. Add
  their sources as project library entries at design time; Ant build scripts use their artifacts directories directly.
  See [Gradle project dependencies](../../docs/learn/04-dependencies.md#gradle-project-dependencies).
- **Breaking:** The published zip carries `com.specificlanguages.mps.contents = "artifacts"` instead of
  `org.gradle.usage = "java-api"`. Published consumers resolve it as before, but a Gradle project in the same Gradle
  build that does not apply `com.specificlanguages.mps` must request `com.specificlanguages.mps.contents = "artifacts"`
  and `ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE = ArtifactTypeDefinition.ZIP_TYPE` on its configuration to
  disambiguate the zip from `artifactDirectories`. See
  [Consuming from a Gradle project without the plugin](../../docs/learn/07-publishing.md#consuming-from-a-gradle-project-without-the-plugin).
- **Breaking:** The plugin no longer configures Gradle's legacy `default` configuration (previously extending
  `apiElements` and carrying the `zip` artifact). Consumers in the same Gradle build that do not apply
  `com.specificlanguages.mps` should select the zip via attributes (`com.specificlanguages.mps.contents = "artifacts"`
  and `ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE = ArtifactTypeDefinition.ZIP_TYPE`) instead of
  `configuration = "default"`. See
  [Consuming from a Gradle project without the plugin](../../docs/learn/07-publishing.md#consuming-from-a-gradle-project-without-the-plugin).
- **Breaking:** `assemble` (and therefore `build`) no longer depends on `zip`. It depends on `assemble<Name>` for all
  main MPS builds, including unpublished ones (`published = false`). Run `zip` directly or publish via
  `components["mps"]` to create the distribution archive; `zip` and variants for other Gradle projects continue to
  include only published main MPS builds.
- `RunAnt` passes `pathProperties` and `valueProperties` to Ant via `-propertyfile` in the task's temporary directory
  instead of `-D` options, keeping Ant command lines within operating system limits.
- MPS and JBR are extracted by default into `build/mps-platform-cache` under the Gradle settings directory, which no
  longer follows a root Gradle project whose `buildDirectory` is changed. See
  [Caching MPS and JBR distributions](../../docs/learn/02-mps-and-jbr.md#caching-mps-and-jbr-distributions).

### Fixed

- Applying the plugin no longer emits a deprecation warning about the `by registering` property delegate syntax removed
  in Gradle 10.
- `BundledDependency.resolveTask` leaves filenames outside `configuration` unchanged during version stripping, so adding
  extra `from(...)` sources or custom `rename(...)` rules to `resolveTask` no longer throws a `NullPointerException`.
- Mbeddr `JavaExec` tasks (`MpsCheck`, `MpsExecute`, `MpsGenerate`, `Remigrate`) now inherit `mps.javaLauncher` by
  default instead of keeping the toolchain value set by `MpsBackendBuilder` in their constructors, while still allowing
  per-task overrides.

### Dependency updates

- jbr-toolchain 1.4.0
- mps-platform-cache 1.1.0

## 2.1.2

### Fixed

- MPS-generated directories are deleted from `test_gen` and `test_gen.caches` instead of `tests_gen` and
  `tests_gen.caches`, which MPS does not create.
- MPS-generated directories are searched for when `clean` runs instead of at configuration time, so the files of the
  project no longer invalidate the configuration cache.
- `RunAnt` deletes and recreates its default working directory before each run. Previously the working directory was
  preserved, and a task running after `clean` in the same build failed with the configuration cache enabled because the
  directory did not exist.
- `RunAnt` tasks run after `clean` and `cleanMpsGenerated` when they are scheduled in the same build.

### Changed

- MPS-generated directories are deleted by a new `cleanMpsGenerated` task, which `clean` depends on. The task searches
  only the `mpsProjectDirectory` of each MPS build instead of the whole project directory, and does not follow symbolic
  links or search hidden directories, the build directory, or the directories of subprojects. A project without MPS
  builds no longer has its generated directories deleted.
- The default working directory of `RunAnt` is the `work` subdirectory of the task's temporary directory, so deleting it
  keeps the MPS config, system, and log directories. A working directory set to another path is preserved unless
  `preserveWorkingDirectory` is set to `false`.

### Dependency updates

- jbr-toolchain 1.3.0
- mps-platform-cache 1.0.4
- Gradle 9.9.3. The plugin is built with this Gradle version and may not work with older ones.
- de.itemis.mps.build-backends:launcher 2.9.2.239.aeb5185

## 2.1.1

### Fixed

- `assemble` and `check` tasks run Ant `clean` before building to prevent stale compiled classes and removed artifacts
  from being packaged.

### Dependency updates

- jbr-toolchain 1.2.1
- mps-platform-cache 1.0.3

## 2.1.0

### Added

- Integration with the [mbeddr Gradle plugin](https://github.com/mbeddr/mps-gradle-plugin): when
  `de.itemis.mps.gradle.common` is applied to the same project, its tasks (`MpsCheck`, `MpsExecute`, `MpsGenerate`,
  `MpsMigrate`, `Remigrate`) use `mpsDefaults` for `mpsHome` and `javaLauncher`, and are configured with the MPS plugins
  directory as a plugin root and with `mpsDefaults.pathVariables` as macros.

### Changed

- Gradle version updated to 9.6.1.

### Fixed

- Added annotations on task inputs as required by Gradle 9.

## 2.0.1

### Changed

- `assemble` task now depends on `zip`: according to the documentation of Gradle
  [Base Plugin](https://docs.gradle.org/9.2.1/userguide/base_plugin.html) plugins should attach tasks that produce
  distributions and other consumable artifacts to `assemble`.

### Fixed

- A few cases of incompatibility with the Gradle configuration cache.
- `assemble` no longer depends on assembling non-published build scripts (such as sandboxes).

## 2.0.0

This new major version changes the approach to MPS builds. Build scripts are no longer detected automatically but have
to be explicitly added to the `mpsBuilds` container. In return, one Gradle project can now contain multiple build
scripts and even MPS projects.

In the area of dependency management, 2.0.0 adds support for test-only dependencies. The `generation` configuration has
been replaced with `api` for production-scope dependencies and `testImplementation` for test-scope dependencies.

Some tasks and properties have been renamed to better match their purpose.

Further changes are listed below.

### Added

- Path variables can be specified in `mpsDefaults` and will be passed to both MPS and Ant tasks.
- Improved isolation of MPS instances to help with parallel runs. Each task that launches MPS is configured to put the
  MPS cache and logs into a separate directory from other tasks.

### 🚨Breaking changes

- Some classes, extensions and tasks were moved around and renamed.
- The plugin no longer applies the `java-base` plugin.
- The plugin now applies the `jbr-toolchain` plugin and uses the runtime specified by the `jbr` configuration to run Ant
  and MPS.
- `setup` task is no longer a `Sync` but a default (lifecycle) task.
- `com.specificlanguages.RunAntScript` task replaced with `com.specificlanguages.mps.RunAnt` which uses modern Gradle
  features: lazy properties and `JavaLauncher` for specifying the JVM to use.

### 🚨Removed

- `mpsDefaults.javaExecutable` (previously deprecated in favor of `mpsDefaults.javaLauncher`).

## 1.9.0

### Added

- `mpsDefaults.javaLauncher` to specify the Java executable for MPS in a more modern way and support the
  `com.specificlanguages.jbr-toolchain` plugin.

### Deprecated

- The `javaExecutable` property added in the previous version is deprecated in favor of the new `javaLauncher` property.

## 1.8.0

### Added

- Support for specifying the default Java executable for running Ant (and MPS).

### Changed

- `generateBuildscripts` task now runs under MPS environment rather than IDEA to improve speed.

## 1.7.0

### Added

- Support for MPS 2022.3 and above. Needs a new dependency, `de.itemis.mps.build-backends:launcher`, available from the
  [itemis Nexus](https://artifacts.itemis.cloud/repository/maven-mps), as well as from
  [GitHub Packages](https://github.com/mbeddr/mps-build-backends/packages/1947539).

## 1.6.0

### Added

- Methods on `StubConfiguration` to create, add, and configure a project dependency.

### Changed

- Corrected types of `StubConfiguration#dependency()` overloads.

## 1.5.0

### Added

- Officially expose and document the `com.specificlanguages.RunAntScript` task.
- Add `mpsDefaults` extension (`com.specificlanguages.MpsDefaultsExtension`) to make some previously hardcoded settings
  configurable.

### Changed

- The Ant classpath now uses an explicitly named configuration (`ant`) to support customizing it.
- Hide unintentionally public but undocumented classes and functions.

### Fixed

- Task inputs for `generateBuildscript` and `assemble` previously included files under the project build directory.
  These files are now correctly excluded.

## 1.4.0

### Changed

- Use Gradle artifact transforms for downloading and unzipping the MPS distribution to enable its sharing among multiple
  projects.

## 1.3.0

### Changed

- Use mps-build-backends to support MPS 2021.1.4 and above.
