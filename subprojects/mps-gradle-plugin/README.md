# MPS Gradle plugin

A Gradle plugin to package and publish MPS libraries. Use it if you have developed a library of plugins in MPS and you
want to make it easy for other developers to use your library in their projects.

This plugin does not cover publishing to the JetBrains Plugins Repository.
[I recommend against publishing most plugin libraries to the JetBrains Plugins Repository.](https://specificlanguages.com/posts/2022-01/24-two-kinds-of-plugins/)

## Compatibility

The plugin has been tested with Gradle 9.2.1.

## Overview

The plugin adds an `mps` extension (`MpsExtension`) to the Gradle project. The build author uses it to describe the MPS
project, mainly specifying its MPS builds and what the dependencies between them are. The plugin then uses this
information to create Gradle tasks to build the project.

## Prerequisites

The production build scripts of the project should not put the produced plugins into a zip file since the zip file will
be created by the plugin (`zip` task). It is enough to place the plugins directly in the top-level directory.

Example:

```text
default layout:
module com.mbeddr.mpsutil.common
module com.mbeddr.mpsutil.common.build
...
```

or

```text

... default layout: plugin com.mbeddr.mpsutil.common [auto packaging] &lt;empty&gt;

```

## Applying the plugin

Apply the plugin in `build.gradle.kts`:

```kotlin
// build.gradle.kts
plugins {
    id("com.specificlanguages.mps") version "2.0.0"
}
```

You will also need to add the itemis Nexus (or its mirror) as both a plugin repository and a project repository:

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        maven("https://artifacts.itemis.cloud/repository/maven-mps")

        // Gradle plugin portal must be added explicitly when using non-default repositories
        gradlePluginPortal()
    }
}

// build.gradle.kts
repositories {
    maven("https://artifacts.itemis.cloud/repository/maven-mps")
    mavenCentral()
}
```

As a plugin repository, the itemis repository is necessary to download the dependencies of this plugin, including MPS
launcher, a library used to provide parameters necessary to launch each MPS version. (The launcher is part of
[mps-build-backends](https://github.com/mbeddr/mps-build-backends).)

As a project repository, the itemis repository provides MPS, the JBR, and a small "backend" program to launch MPS from
the command line (also part of mps-build-backends). The Maven Central repository contains the dependencies of the
backend.

## Specifying the versions of MPS and JBR to use

The plugin registers two configurations, `mps` and `jbr`, for specifying the versions of MPS and JBR to use. Each
configuration should contain exactly one dependency (to be resolved to one file). Example:

```kotlin
dependencies {
    mps("com.jetbrains:mps:2025.1.1")
    jbr("com.jetbrains.jdk:jbr_jcef:21.0.6-b895.109") // OS/architecture classifier will be added at run time by the plugin
}
```

The plugin will download the specified MPS distribution and the distribution of the JBR for the current platform. The
specified JBR and not the Gradle JVM will be used to run all MPS build tasks.

## Specifying external MPS dependencies

The `api` configuration (analogously to the
[`java-library` Gradle plugin](https://docs.gradle.org/current/userguide/java_library_plugin.html)) specifies the
dependencies of the project:

```kotlin
dependencies {
    api("de.itemis.mps:extensions:2025.1.+")
}
```

Add test-only dependencies to `testImplementation` configuration:

```kotlin
dependencies {
    testImplementation("org.mpsqa:all-in-one:2025.1.+")
}
```

Test-only dependencies will not be listed in the published POM file.

There is no `implementation` configuration because MPS cannot hide implementation dependencies from consumers: to
generate and compile a consumer, MPS loads every module that its modules depend on, directly or indirectly, so the
consumer needs the artifacts of every library in the dependency graph.

External libraries are extracted into `mps.externalLibrariesDirectory` (`build/dependencies` by default).

MPS build scripts find the extracted libraries and the other projects they depend on without additional configuration:
there is no need to define path variables for them or to specify their location in the build model. With MPS versions
that contain the fix for
[MPS-39543](https://youtrack.jetbrains.com/issue/MPS-39543/Build-language-allow-transitive-dependencies) (2026.1 and
later), build models may also leave out the build projects that they only reach through other dependencies. To use a
different location for the artifacts of a dependency build project `X`, set `artifacts.X` in `mps.pathVariables`.

### Internal dependencies (on other projects)

A dependency can also point at another project of the same Gradle build (e.g. `api(project(":other"))`, also known as a
_project dependency_). The plugin recognizes such dependencies and treats them specially in the following ways:

- `setup` does not build project dependencies: it assumes that the consuming project has the sources of the other
  project added as a project library, so that it can be opened without building that project first.
- `setup` does extract the external libraries of the whole dependency graph (including transitive dependencies), and
  runs `setup` of each project listed directly in `api`, `testImplementation`, or `embedded` (to download and extract
  bundled JARs).
- MPS build scripts do require the dependencies to be built. Tasks that run those scripts with Ant depend on assembling
  the published main builds of the other projects, and the scripts use their artifacts directly from their
  `artifactsDirectory`.

### Embedded dependencies

A library is embedded in this project when the packaged artifacts of this project contain its modules, for example when
an all-in-one distribution bundles the modules of other projects. Add such libraries to the `embedded` configuration:

```kotlin
dependencies {
    embedded(project(":other"))
}
```

Embedded libraries are used to build the project like `api` libraries, but they are not published as dependencies of
this project, so the consumers of this project do not download them in addition to the package that already contains
their modules. The dependencies of embedded libraries are not published either. Add those that the consumers of this
project need to `api`.

## Describing MPS build scripts

You can either derive `mps.builds` entries automatically from your **build solutions** or declare them manually.

### Deriving builds from build solutions (experimental)

```kotlin
mps {
    buildsFromBuildSolutions(
        layout.projectDirectory.file("solutions/my.library.build/my.library.build.msd"),
        layout.projectDirectory.file("solutions/my.tests.build/my.tests.build.msd"),
    )

    builds {
        named<MainBuild>("my.sandboxes") {
            published = false
        }
    }
}
```

`buildsFromBuildSolutions(...)` reads the MPS build models of each given build solution descriptor (resolved as by
`Project.files`) and creates one `MpsBuild` per `BuildProject` root under its verbatim `BuildProject.name`: a
`TestBuild` if it applies the `jetbrains.mps.build.mps.tests` plugin, otherwise a `MainBuild`.

For each derived build, the plugin configures conventions for:

- `mpsProjectDirectory` – nearest ancestor directory of the build solution inside the Gradle settings directory
  containing `.mps/` (leaving the default `layout.projectDirectory` if none exists),
- `buildSolutionDescriptor` – the build solution descriptor passed in,
- `antBuildScript` – the script location declared by the MPS build project (`fileName`, defaulting to `build.xml`,
  inside `scriptsDir` if set, else `internalBaseDirectory`),
- `artifactsDirectory` – `build/artifacts/<BuildProject.name>`,
- `dependencies` – `dependsOn` edges between MPS builds of the same Gradle project matching `BuildProjectDependency`
  targets among the derived builds (external targets are ignored).

Call `buildsFromBuildSolutions(...)` while `mps.builds` is empty and before `makeModulesSeparately()`. It works with and
without `makeModulesSeparately()`, may be called before `mps.pathVariables` is configured, and leaves `mps.builds` open
afterwards so you can adjust derived entries with `named(...)` or add manual builds.

### Manual build configuration

Example:

```kotlin
mps {
    builds {
        val languages = create<MainBuild>("languages") {
            mpsProjectDirectory = layout.projectDirectory.dir("code") // defaults to layout.projectDirectory
            artifactsDirectory =
                layout.buildDirectory.dir("artifacts/my.languages") // usually `build/artifacts/<MPS-build-project-name>`
            buildSolutionDescriptor = layout.projectDirectory.file("solutions/my.library.build/my.library.build.msd")
            antBuildScript = layout.buildDirectory.file("generated/build-main.xml")
        }

        create<TestBuild>("tests") {
            dependsOn(languages)
            mpsProjectDirectory = layout.projectDirectory.dir("code") // defaults to layout.projectDirectory
            artifactsDirectory =
                layout.buildDirectory.dir("artifacts/my.tests") // usually `build/artifacts/<MPS-build-project-name>`
            buildSolutionDescriptor = layout.projectDirectory.file("solutions/my.tests.build/my.tests.build.msd")
            antBuildScript = layout.buildDirectory.file("generated/build-tests.xml")
        }
    }
}
```

For each MPS build project that you have in your project, add an entry to the `mps.builds` container. Main (production)
builds are represented by an object of class `MainBuild`, test builds are represented by `TestBuild` objects.

For each MPS build (`BuildProject` MPS root), specify:

- `mpsProjectDirectory` – the MPS project directory (if different from the Gradle project directory).
- `artifactsDirectory` – the directory where the MPS build places (or should place) its artifacts. It has to be
  specified explicitly for manually configured builds (MPS's own default is `build/artifacts/<BuildProject.name>`, where
  `BuildProject.name` is the name of the MPS build project root node; `buildsFromBuildSolutions(...)` sets this
  convention automatically). The name of the directory must match the name of the MPS build project because Ant build
  scripts that depend on this MPS build find its artifacts by that name. Ant property `build.layout` will be set to this
  directory when the corresponding Ant build script is executed.
- `buildSolutionDescriptor` – the path to the descriptor of the build solution (the `.msd` file).
- `antBuildScript` – the path to the Ant build script generated from the MPS build project.

`MainBuild` objects have an additional property:

- `published` – whether the artifacts produced by the build are to be published externally. Publishing is enabled by
  default for all main builds but can be disabled for sandbox builds, for example.

### Dependencies between build scripts

Use the `dependsOn()` method specify that a particular build script depends on another build script (such as `tests`
depending on `languages` in the example above). A script (test or main) may only depend on a main build script.

### Custom configuration of tasks

`MainBuild` and `TestBuild` objects give access to the tasks that will be generated for the builds (see [Tasks](#tasks)
below). Use `generateTask`, `assembleTask` (`MainBuild` only), and `assembleAndCheckTask` (`TestBuild` only) properties
to add custom configuration to the tasks, for example.

### Making modules separately (experimental)

```kotlin
mps {
    makeModulesSeparately()
}
```

With `makeModulesSeparately()`, the `generate` step of each main and test build no longer runs the Ant `generate`
target. Instead, the plugin makes each module in a cacheable make task of its own, in the make worker that also
generates the Ant build scripts. The `assemble<Name>` and `check<Name>` tasks package and test the results with Ant as
before. Call `makeModulesSeparately()` after describing all MPS builds of the Gradle project, optionally with a
configuration block (for example to declare [extra output directories](#extra-output-directories)).

#### Requirements

Making modules separately needs a stricter MPS project layout than the Ant build. Configuration fails unless:

- models are in `.mps` files or in file-per-root persistence, not in binary persistence (`.mpb` files);
- the models of build solutions are in `.mps` files;
- each module is listed by one MPS build project only;
- no two modules write generated files into the same directories.

A module of an MPS build need not be a project module of the MPS project (listed in `.mps/modules.xml`).

#### Make tasks

When the Gradle project is configured, the plugin reads the MPS build project of each MPS build (the one that MPS
generates its `antBuildScript` from), the module descriptors, and the languages and devkits that models use or engage on
generation, from their headers, to find the modules to make and the order to make them in. Build project macros take
their values from `mps.pathVariables`. Editing a model invalidates the configuration cache only if the edit changes the
languages or devkits that the model uses or engages.

Each module gets a `make_<module>` task, and each group of modules that depend on each other cyclically a
`make_<module>_cycle` task. A language and its generators are made by separate tasks. Modules that MPS doesn't generate,
such as devkits and `ext` modules, get no make task, and build solutions are made by `generateBuildScripts` (see
[Generating build scripts](#generating-build-scripts)). A module is made with the generator options and Java level of
its MPS build.

Modules are made in the order in which MPS makes them, as far as it follows from the module descriptors and model
headers of the Gradle project. A make task depends on the make tasks of the modules that are made before its own, and
loads those modules and the modules that generating its own needs.

Modules of other Gradle projects in the same Gradle build are loaded according to whether the Gradle project dependency
calls `makeModulesSeparately()`:

- When the Gradle project dependency also calls `makeModulesSeparately()`, each module listed in a published `MainBuild`
  (and its export closure, including transitive dependencies forwarded across intermediate `api` or `embedded` Gradle
  project dependencies) is exposed through per-module variants and loaded directly from its sources and make outputs.
  Only the needed upstream make tasks and `mps.bundledDependencies` resolve tasks run, without assembling the upstream
  MPS build. Modules in unpublished `MainBuild`s (`published = false`) or `TestBuild`s are not exposed directly, though
  a published module pulls any modules in unpublished helper MPS builds that it depends on transitively.
- When the Gradle project dependency does not call `makeModulesSeparately()`, make tasks load its packaged modules from
  its artifacts directories instead (built by its `assemble<Name>` tasks).

Modules of external libraries are loaded from the extracted libraries. Make tasks verify at execution time that every
required external module ID is loaded (from loaded descriptors or artifact roots) and fail naming the missing module if
not. Make tasks run concurrently across multiple make workers, capped across the Gradle build by
`max(1, min(cpus / 4, (physicalMemory - 8 GiB) / 3 GiB))` (further limited by Gradle's `--max-workers`) and overridable
via the Gradle property `com.specificlanguages.mps.maxParallelMakeTasks` (a positive integer in the root
`gradle.properties`, `~/.gradle/gradle.properties`, or `-Pcom.specificlanguages.mps.maxParallelMakeTasks=<n>`).

#### Caching

The make tasks are cacheable. Their inputs are the sources of the modules they make and load, the outputs and sources of
the make tasks and modules of Gradle project dependencies that they depend on, the artifacts directories of Gradle
project dependencies that generate with Ant, the extracted external libraries, the MPS distribution, the JDK and the
worker code, the configured extra output directory paths for each task (`extraOutputPathsByModule`), and the generator
options and Java level. Files are compared by their paths relative to their roots, so a checkout at another location can
take make tasks from the build cache. Files outside model roots that models refer to, such as icons and other resources,
are not inputs.

Each make task caches the directories that MPS writes for its modules, where the module descriptors put them
(`source_gen`, `classes_gen`, `test_gen`, …, with their `.caches` siblings, plus any configured extra output
directories), and deletes them before it runs.

#### Extra output directories

Custom make facets and generators can write generated files to directories that module descriptors do not record (such
as `doc_gen` written by `com.mbeddr.doc`). Declare those directories inside
`mps.makeModulesSeparately { extraOutputs { ... } }`:

```kotlin
mps {
    makeModulesSeparately {
        extraOutputs {
            language("2374bc90-7e37-41f1-a9c4-c2e35194c36a(com.mbeddr.doc)") { directory("doc_gen") }
            module("4078ebaa-02fd-430a-ab03-975592a2372c(com.mbeddr.doc.test.documents)") { directory("custom_out") }
        }
    }
}
```

- `language(moduleReference)` and `module(moduleReference)` accept an MPS module reference (as copied by _Copy Module
  Reference_ in MPS) or a bare module ID (a UUID or `~<name>`). Repeated `extraOutputs` blocks inside
  `makeModulesSeparately { ... }` add to earlier rules; configuring extra outputs outside that block fails
  configuration. Unmatched rules are ignored.
- `language(...)` matches own modules (including build solutions) whose models import the language directly, import an
  own devkit that exports it (directly or through extended own devkits), or engage the language on generation. External
  devkits are not expanded at configuration time; target affected modules with `module(...)` if needed.
- `directory(path)` takes a relative path inside the base directory (no `.`, `..` escape, leading separator, or `${...}`
  path variables). Paths resolve relative to the parent of the module's output root (the module directory for standard
  languages and solutions, and `<module>/generator` for nested generators).
- Extra outputs are skipped for modules without make tasks (devkits, `ext` modules, or modules without generation
  targets) and when a module's output root is missing or outside the module directory. Configuration fails if an extra
  output matches a module whose output root is the module directory itself, or if it overlaps sources or another output
  directory.
- Matched directories become part of the make task's outputs, selective `extraOutputPathsByModule` cache key, downstream
  `dependencyOutputs` and per-module variants, and `cleanMpsGenerated`.

#### Task types

The make tasks are of type `MakeModuleCycle` (the `make_<module>` and `make_<module>_cycle` tasks) and
`MakeBuildSolutions` (`generateBuildScripts`), both subtypes of `MakeTask`. Like `makeModulesSeparately()`, these types
are experimental, and their properties may change in minor releases. The plugin sets their inputs and outputs; a Gradle
build can configure the JVM of the make worker through `javaLauncher` (by default `mps.javaLauncher`), `maxHeapSize` (by
default `2g`) and `workerDirectory`, the base directory under which each make worker process gets an isolated
`worker-<n>` subdirectory for MPS's configuration, system, and log files (by default `build/tmp/mpsMakeWorker`).
Configure them on `MakeTask` to keep them the same for all make tasks, which then share the same make workers:

```kotlin
import com.specificlanguages.mps.MakeTask

tasks.withType<MakeTask>().configureEach {
    maxHeapSize = "4g"
}
```

## Generating build scripts

`generateBuildScripts` generates the Ant build scripts of all MPS builds of the Gradle project by making their build
solutions. MPS makes them in a make worker: MPS in a worker process that Gradle keeps running until the end of the
build.

`generateBuildScripts` loads the build solutions as source modules, together with those modules listed by the builds of
the Gradle project that generating the build solutions needs: the modules that they depend on, the devkits that their
models use with the solutions those export, the languages that their models use or engage on generation with their
generators and runtimes, each with the modules that it needs in turn. Dependencies and runtimes come from the module
descriptors, the languages and devkits that models use or engage from the headers of the models. The modules are not
built. A language that a build solution uses must therefore not come from the same Gradle project.

Build solutions of other Gradle projects that the build solutions depend on are loaded as source modules from those
projects (except from Gradle project dependencies that generate with Ant when this Gradle project makes modules
separately), together with the modules of those projects that loading them needs: the modules that they depend on and
the runtimes of the languages that they use, and the solutions exported by the devkits that their models use. External
modules that generating the build solutions needs (such as build-language extensions) are also loaded from Gradle
project dependencies that make modules separately through their per-module variants. When this Gradle project makes
modules separately, Gradle project dependencies that generate with Ant are instead loaded in packaged form from their
artifacts directories, so their build solutions and build-language extensions must be packaged inside an IDEA plugin
(just like external libraries). Build solutions of external libraries are loaded in packaged form from the extracted
libraries.

Before making the build solutions, `generateBuildScripts` deletes the `source_gen`, `source_gen.caches` and
`classes_gen` directories of the build solutions. Existing Ant build scripts are kept on disk until MPS overwrites them,
so a failing run does not leave tracked scripts deleted.

In a Gradle project that makes modules separately (`makeModulesSeparately()`), `generateBuildScripts` is cacheable like
the `make_<module>` tasks. Its inputs are the descriptors and model roots of the build solutions, the descriptors of the
modules that their MPS build projects list (MPS reads them when it generates the Ant build scripts), the model roots of
the modules it loads, including build solutions of Gradle project dependencies that make modules separately, the outputs
and sources of external modules loaded from those Gradle project dependencies, the artifacts directories of Gradle
project dependencies that generate with Ant, and the same MPS distribution, JDK and worker code as the `make_<module>`
tasks. Its outputs are the directories of the build solutions and the Ant build script of each MPS build project in
their models. In Gradle projects that generate with Ant, `generateBuildScripts` runs every time.

When MPS fails to make the build solutions, the task shows the errors that MPS reported. MPS writes its other messages
to the `idea.log` of the worker in `build/tmp/mpsMakeWorker/worker-<n>/system/log`. The task names that file when making
fails, and with `--info` also when it succeeds.

The worker uses project-loader from [mps-build-backends](https://github.com/mbeddr/mps-build-backends), which the
`mpsMakeWorker` configuration resolves. Declare a dependency in that configuration to use a different version.

## Describing bundled dependencies

Add an entry to the `mps.bundledDependencies` container to have Gradle download external libraries and place them in a
specific directory inside the source tree. This is most commonly used for external jars to be used in MPS via stub
solutions, but can also be used for bundling external executables or resources.

Example:

```kotlin
mps {
    bundledDependencies {
        create("commonsLang") {
            destinationDir = layout.projectDirectory.dir("solutions/commons.lang/lib")

            configuration {
                isTransitive = false
            }

            dependency("org.apache.commons:commons-lang3:3.19.0")
        }
    }
}
```

Each entry has the following properties:

- `destinationDir` – the directory where downloaded files should be placed. Each entry must specify a unique destination
  directory.
- `configuration` (read-only) – the Gradle dependency configuration for the entry. The configuration can be customized
  to be non-transitive or request a particular attribute, etc.
- `dependency` – the Gradle dependency collector for the configuration. Can be invoked as a function to add a dependency
  to the configuration.

For each bundled dependency a `resolve<Name>` task of type `Sync` is registered. The task will resolve the configuration
and put the resolved files into `destinationDir` while stripping version numbers.

Version numbers are stripped from the downloaded files to reduce the number of changes necessary for version updates.

## Tasks

Based on the above configuration, the plugin creates the following tasks:

- `generateBuildScripts` – generates the Ant build scripts of all builds by making their build solutions (see
  [Generating build scripts](#generating-build-scripts)).
- `generate` – generates the Ant build scripts and generates and compiles the modules of all MPS builds (published and
  unpublished main builds, and test builds). `generate` is a lifecycle task that does nothing on its own but depends on
  `generateBuildScripts` and on `generate<Name>` of every MPS build.
- `setup` – depends on tasks necessary to be able to open the project in MPS: downloading external MPS dependencies,
  bundled dependencies, and `setup` of other projects this project depends on (see
  [Internal dependencies](#internal-dependencies-on-other-projects)).
- `resolveMpsLibraries` – downloads external MPS libraries and extracts them into `mps.externalLibrariesDirectory`.
- `zip` – packages all artifacts of published main builds into a zip file.
- `cleanMpsGenerated` – deletes directories with MPS-generated files (`source_gen`, `source_gen.caches`, `classes_gen`,
  `test_gen`, `test_gen.caches`) found in the `mpsProjectDirectory` of any MPS build, plus any planned extra output
  directories configured in `makeModulesSeparately { extraOutputs { ... } }` in Gradle projects that make modules
  separately. Symbolic links, hidden directories, the build directory, and the directories of subprojects are not
  searched. `clean` depends on this task.
- `test` – runs tests in all test build scripts. `test` is a lifecycle task that does nothing on its own but depends on
  `check<Name>` tasks of all test build scripts.

For each entry in `mps.bundledDependencies` the following task is created:

- `resolve<Name>` – resolve the dependencies and put them in the destination directory, stripping version numbers (see
  [Describing bundled dependencies](#describing-bundled-dependencies)).

For each build in `mps.builds` the following tasks are created:

- `generate<Name>` – generates the modules of a single build script. A lifecycle task that depends on
  `antGenerate<Name>`, or on the make tasks of the build if the project makes modules separately (see
  [Making modules separately](#making-modules-separately-experimental)).
- `antGenerate<Name>` – runs the `generate` Ant target of a single build script. Depends on the `assemble` targets of
  its build script dependencies and on the `assemble<Name>` tasks of published main builds of other projects this
  project depends on (see [Internal dependencies](#internal-dependencies-on-other-projects)).
- `assemble<Name>` (main build scripts only) – runs the `clean` and `assemble` targets of the generated build script, in
  that order.
- `check<Name>` (test build scripts only) – runs the `clean` and `check` targets of the generated build script, in that
  order. In the build scripts generated by MPS the `check` target depends on `assemble`, thus `assemble` is always run
  together with `check`.

The Ant `clean` target removes temporary compilation outputs and the artifact layout before assembly, preventing stale
classes and removed artifacts from being packaged. It preserves generated sources; the separate `cleanSources` target is
not run. Ant Java compilation therefore runs from scratch for each assembly.

The plugin also applies the Gradle `base` plugin and adds dependencies to the base lifecycle tasks, `assemble` (assemble
all main build scripts) and `check` (depends on `test`).

The `check` and `test` tasks are currently equivalent but it is expected that `check` will be extended in the future to
perform additional checks such as model checks or migration checks, whereas `test` will continue to only run tests.

## Task dependency graph

Given a bundled dependency `commonsLang`, a `MainBuild` named `foo`, and a `TestBuild` named `tests` that depends on
`foo`, the registered tasks will look like this:

```mermaid
flowchart RL
    setup["`_setup_`"] --> resolveBundledDependencies
    resolveBundledDependencies --> resolveCommonsLang
    setup --> resolveMpsLibraries
    generateBuildScripts --> setup
    generateFoo --> antGenerateFoo
    antGenerateFoo --> generateBuildScripts
    assembleFoo --> generateFoo
    generateTests --> antGenerateTests
    antGenerateTests --> assembleFoo
    checkTests --> generateTests
    generate["`_generate_`"] --> generateBuildScripts
    generate --> generateFoo
    generate --> generateTests
    zip --> assembleFoo
    assemble["`_assemble_`"] --> assembleFoo
    test["`_test_`"] --> checkTests
    check["`_check_`"] --> test
```

### `RunAnt` task type

The plugin exposes a task type to run Ant scripts, named `com.specificlanguages.mps.RunAnt`. This task can be used to
run arbitrary targets of arbitrary Ant scripts. When the plugin is applied, all `RunAnt` tasks are pre-configured with
conventions for running MPS build scripts.

`RunAnt` writes `pathProperties` and `valueProperties` into a property file in the task's temporary directory and passes
it to Ant with `-propertyfile` rather than as `-D` options, so the Ant command line does not grow with the number of
properties. Ant treats properties loaded this way like `-D` options: they cannot be overridden by the build script and
are passed to `<ant>` and `<antcall>` even with `inheritall="false"`.

Each directory in `artifactsDirectories` becomes an `artifacts.<directory name>` property, which is where MPS-generated
build scripts look for the artifacts of a dependency build project, so the directory name must match the name of the
build project. All other properties take precedence over these. Only the paths of the directories are task inputs, not
their contents.

As an example, you can create a Gradle task to invoke `myBuild.xml` and call target `myTarget`:

```kotlin
// build.gradle.kts
val myTask by tasks.registering(RunAnt::class) {
    buildFile = file("myBuild.xml")
    classpath.from(configurations.named("myAnt")) // default: 'ant' configuration

    pathProperties.put("mps_home", file("/my/mps/home"))
    valueProperties.put("version", provider { project.version.toString() })
    artifactsDirectories.from(file("libs/my.library")) // becomes artifacts.my.library

    targets.set(listOf("myTarget")) // no default
}
```

Pre-configured conventions include:

- `javaLauncher` – set to `mps.javaLauncher` (see [Customizing conventions](#customizing-conventions)),
- `classpath` – set to `mps.antClasspath`,
- `valueProperties` – add `version` with the value of `project.version.toString()` (computed lazily by a provider)
- `pathProperties`:
  - add paths for `mps_home`, `mps.home`, `build.jna.library.path` properties, based on `mps.mpsHome`,
  - add properties to place MPS caches and logs underneath the task's temporary directory,
  - add all properties from `mps.pathVariables`
- `artifactsDirectories` – for the tasks of MPS builds: the artifacts directories of the builds that the build depends
  on, of the published main builds of the other projects that the project depends on, and the top-level directories of
  the extracted external libraries

## Publishing

To publish the artifact produced by `zip` task, use `from(components["mps"])` in a publication.

Example:

```kotlin
publications {
    create<MavenPublication>("library") {
        from(components["mps"])
    }
}
```

## Customizing conventions

The plugin specifies default values for the tools used and some locations. If necessary, these defaults can be
customized through the `mps` extension:

```kotlin
mps {
    // Custom MPS home directory
    mpsHome = file("/my/mps/home")

    // Custom directory for the extracted external libraries
    externalLibrariesDirectory = file("build/project-libraries")

    // Path variables/Ant macros
    pathVariables.put("xyz", file("some/path"))

    // A custom Java launcher
    javaLauncher = toolchains.launcherFor { ... }

    // A custom Ant classpath
    antClasspath.from(myCustomAntConfig)
}
```

The following properties can be customized:

- `mpsHome` – uses the unzipped MPS from the `mps` configuration by default. Override to use MPS obtained by other
  means.
- `javaLauncher` – uses the JVM from the `jbr` configuration by default. Override to use a different Java runtime.
- `antClasspath` – uses the Ant distribution bundled with MPS by default. Override to use a different Ant version.
- `externalLibrariesDirectory` – the external libraries directory where downloaded external MPS libraries from the
  `api`, `testImplementation`, and `embedded` configurations will be extracted.
- `pathVariables` – can be used to specify custom path variables. These are passed to the make worker and as Ant
  properties to all `RunAnt` tasks.

## Using the mbeddr Gradle plugin

If the [mbeddr Gradle plugin](https://github.com/mbeddr/mps-gradle-plugin) (`de.itemis.mps.gradle.common`) is applied to
the same project, its tasks are configured to use the same defaults as the tasks of this plugin:

```kotlin
plugins {
    id("com.specificlanguages.mps")
    id("de.itemis.mps.gradle.common")
}

tasks.register<MpsCheck>("checkModels") {
    // mpsHome, javaLauncher, plugin roots and macros are already configured.
}
```

`MpsCheck`, `MpsExecute`, `MpsGenerate`, `MpsMigrate` and `Remigrate` tasks get:

- `mpsHome` and `javaLauncher` conventions from `mps`, so they can be overridden per task if necessary,
- the MPS plugins directory (`$mpsHome/plugins`) as a plugin root,
- `mps.pathVariables` as macros.

## MPS and JBR caching

This plugin uses the [mps-platform-cache](../mps-platform-cache/README.md) plugin to cache MPS and JBR distributions. By
default, MPS and JBR are extracted into `build/mps-platform-cache` under the build's settings directory, but you can opt
in to share these distributions among all projects by setting `com.specificlanguages.mps-platform-cache.cacheRoot`
property in your user `gradle.properties` file. For more details, see
[mps-platform-cache](../mps-platform-cache/README.md).

## Sample projects

Projects using the plugin:

- [MPS-extensions](https://github.com/JetBrains/MPS-extensions)
