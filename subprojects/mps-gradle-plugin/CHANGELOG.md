# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/), and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

### Added

- `embedded` configuration for MPS libraries that the package of the project contains. They are not published as its
  dependencies, see [Embedded dependencies](README.md#embedded-dependencies).
- MPS build scripts find dependencies without having to specify their location. This makes it possible to use transitive
  dependencies in MPS versions that contain the fix for
  [MPS-39543](https://youtrack.jetbrains.com/issue/MPS-39543/Build-language-allow-transitive-dependencies) (2026.1 and
  later).
- `RunAnt.artifactsDirectories`: artifacts directories of dependency build projects, each passed to Ant as an
  `artifacts.<directory name>` property. Only their paths are task inputs.
- `mps.buildsFromBuildSolutions(...)` (experimental): reads the MPS build models of the given build solution descriptors
  and populates `mps.builds` with `MainBuild` and `TestBuild` entries, their `mpsProjectDirectory`, `antBuildScript`,
  `artifactsDirectory`, and `dependencies` between MPS builds of the same Gradle project, leaving `mps.builds` open for
  overrides and manual builds.
- `mps.makeModulesSeparately()` (experimental): makes the modules of the main and test builds in separate, cacheable
  tasks instead of running the Ant `generate` step, in the order in which MPS makes them. Generators are made by tasks
  of their own, and Gradle projects that make modules separately expose per-module variants (with transitive forwarding
  across `api` and `embedded` Gradle project chains) so downstream make tasks (including `generateBuildScripts`, for
  build-language extensions) load only needed upstream modules directly without assembling upstream MPS builds, while
  Gradle project dependencies that generate with Ant fall back to artifacts directories. Make tasks check at execution
  time that every required external module ID is loaded. It needs a stricter project layout, see the requirements in
  [Making modules separately](README.md#making-modules-separately-experimental).
- `mps.makeModulesSeparately { extraOutputs { ... } }` (`MakeModulesSeparatelyOptions`, `ExtraOutputs`,
  `ExtraOutputDirectories`, experimental) and `MakeTask.extraOutputPathsByModule`: declare extra output directories by
  language or module (specified by module reference or module ID) for make tasks to delete before running, cache,
  forward across Gradle project dependencies, and clean in `cleanMpsGenerated`.
- `MakeTask`, `MakeModuleCycle` and `MakeBuildSolutions` (experimental): the types of the make tasks, to configure them
  by type, for example their `maxHeapSize`, with `MakeGeneratorOptions` for the generator options of `MakeModuleCycle`.
- `generate`: lifecycle task that generates the Ant build scripts and generates and compiles the modules of all MPS
  builds (`generateBuildScripts` and `generate<Name>` of every main and test build, including unpublished main builds).
- Parallel make workers: make tasks run concurrently across multiple make worker processes, capped across the Gradle
  build by a build service defaulting to `max(1, min(cpus / 4, (physicalMemory - 8 GiB) / 3 GiB))` (further limited by
  `--max-workers`) and overridable with the Gradle property `com.specificlanguages.mps.maxParallelMakeTasks`. Each make
  worker isolates its MPS configuration, system, and log files in a `worker-<n>` subdirectory under
  `MakeTask.workerDirectory`, cleaned when the worker starts.

### Changed

- **Breaking:** Unified plugin configuration under a single `mps` extension (`MpsExtension`), replacing the
  `mpsDefaults` (`MpsDefaultsExtension`), `mpsBuilds`, and `bundledDependencies` top-level extensions with `mps.builds`
  and `mps.bundledDependencies`, and renaming `mpsDefaults.mpsLibrariesDirectory` to `mps.externalLibrariesDirectory`.
- **Breaking:** Renamed `MpsBuild.buildFile` to `antBuildScript` and `MpsBuild.buildArtifactsDirectory` to
  `artifactsDirectory`.
- **Breaking:** `generateBuildScripts` makes the build solutions in an MPS worker process that Gradle keeps running,
  instead of starting `execute-generators` for each MPS project. Build solutions of other projects are loaded from their
  sources, so the other projects no longer need to be built first. Of the modules of the build solutions' own Gradle
  project, only the build solutions and the modules that generating them needs are loaded, instead of the whole MPS
  project. These modules are found from the module descriptors and the headers of their models, so their models must not
  use binary persistence, and their model roots must be of the `default` type or a stub type of MPS. The
  `GenerateBuildScripts` task type and the `executeGenerators` configuration are removed; the `mpsMakeWorker`
  configuration provides the project-loader that the worker uses. See
  [Generating build scripts](README.md#generating-build-scripts).
- **Breaking:** `generate<Name>` is now a lifecycle task, and `MpsBuild.generateTask` is a `TaskProvider<Task>`. The Ant
  `generate` target runs in the new `antGenerate<Name>` task, which `generate<Name>` depends on unless the build makes
  its modules separately.
- **Breaking:** `setup` no longer builds the other projects of the build that a project depends on. Their sources are
  expected to be added to the MPS project as project libraries.
- **Breaking:** Other projects of the build that a project depends on are no longer extracted into `build/dependencies`.
  MPS build scripts use their artifacts directories instead, see
  [Internal dependencies](README.md#internal-dependencies-on-other-projects).
- `RunAnt` passes `pathProperties` and `valueProperties` to Ant in a property file written to the task's temporary
  directory instead of as `-D` options, so the Ant command line no longer grows with the number of properties and stays
  within operating system limits.
- MPS and JBR are extracted by default into `build/mps-platform-cache` under the settings directory, which no longer
  follows a root project whose `buildDirectory` is changed. See [MPS and JBR caching](README.md#mps-and-jbr-caching).
- The published zip carries the attribute `com.specificlanguages.mps.contents` with the value `artifacts` in the Gradle
  module metadata, instead of `org.gradle.usage` with the value `java-api`. Consumers of the published zip resolve it as
  before, whether they ask for a usage or not.
- **Breaking:** A Gradle project of the same Gradle build that depends on a Gradle project with the plugin and does not
  apply the plugin itself has to ask for the zip, for example with the artifact type `zip`. Otherwise Gradle cannot
  choose between the zip and the artifacts directories, which `apiElements` also offers.

### Fixed

- `assemble` (and therefore `build`) now depends on `assemble<Name>` for all main MPS builds, including unpublished ones
  (`published = false`), while `zip` and variants for other Gradle projects continue to include only published main MPS
  builds.
- `mps-model-parser`: `BuildProjects.read` now resolves the Ant build script path of an MPS build project in its
  `scriptsDir` when set, instead of always under `internalBaseDirectory`.
- `mps-model-parser`: `generatorOutputPath` and generated `<classes>` paths referencing path variables other than
  `${module}` are now ignored when planning module output directories.
- Applying the plugin no longer emits a deprecation warning about the `by registering` property delegate syntax, which
  Gradle 10 removes.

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
