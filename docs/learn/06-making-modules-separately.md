# 6. Making modules separately (experimental)

## Why make modules separately

In the default Ant-based build, the generate step (`antGenerate<Name>`) generates and compiles every module of an MPS
build project in one uncached Ant invocation. Editing a single model regenerates every module in the MPS build from
scratch, downstream Gradle projects must wait for upstream `assemble<Name>` tasks to finish, and Gradle cannot cache or
parallelize individual modules across local runs and CI.

Calling [`MpsExtension.makeModulesSeparately`](../reference/extension.md#mpsextension) replaces the generate step of
every [`MainBuild`](../reference/builds.md#mainbuild) and [`TestBuild`](../reference/builds.md#testbuild) in the Gradle
project with one cacheable Gradle make task per module (or module cycle):

```kotlin
mps {
    // Declare or derive all MPS builds first, then opt in:
    makeModulesSeparately()
}
```

`assemble<Name>` and `check<Name>` still package and test the generated results with Ant. Making modules separately is
tested with MPS 2025.1.6 and targets MPS 2026.1 and later. Call
[`makeModulesSeparately()`](../reference/extension.md#mpsextension) once, after all entries in
[`MpsExtension.builds`](../reference/extension.md#mpsextension), their `published` flags, `pathVariables`, and
[`MpsExtension.caching`](../reference/extension.md#mpsextension) rules are configured — calling it locks those
snapshotted properties against further changes. In a convention plugin whose subprojects configure MPS builds,
`published`, `pathVariables`, or extra `caching` rules afterwards, either let each subproject call
`mps.makeModulesSeparately()` at the end or wrap the call in `afterEvaluate { mps.makeModulesSeparately() }` inside the
convention plugin.

## Checked-in module dependency files (`.deps.json`)

To plan make tasks and track inputs accurately without downloading or starting MPS at configuration time, the plugin
reads checked-in `<descriptor>.deps.json` files placed next to each module descriptor (`.mpl`, `.msd`, `.devkit`).

Generate or refresh these files with `updateModuleDeps` and check them into Git:

```shell
./gradlew updateModuleDeps
```

When setting up a Gradle project for the first time, run `./gradlew updateModuleDeps` before enabling
[`makeModulesSeparately()`](../reference/extension.md#mpsextension) — or, if `makeModulesSeparately()` is already
enabled in `build.gradle.kts`, pass
[`-Pmps.makeModulesSeparately=false`](../reference/configurations-and-properties.md#mpsmakemodulesseparately) to
bootstrap:

```shell
./gradlew updateModuleDeps -Pmps.makeModulesSeparately=false
```

`updateModuleDeps` opens the Gradle project's MPS projects in a lightweight `EnvironmentKind.MPS` worker and uses MPS's
own APIs to extract each module's descriptor dependencies, model language/devkit/engaged imports, devkit
`<generation-plan>` dependencies (including included plans), facet output directories, and MPS build projects. Verify in
CI that checked-in `.deps.json` files stay in sync with your MPS sources using:

```shell
./gradlew checkModuleDeps
```

If any required `.deps.json` file is missing when [`makeModulesSeparately()`](../reference/extension.md#mpsextension)
runs, Gradle fails fast during configuration listing the missing file(s) and instructing you to run
`./gradlew updateModuleDeps -Pmps.makeModulesSeparately=false`.

## Requirements

Making modules separately enforces a stricter MPS project layout than Ant. Configuration fails unless:

- each MPS build's `antBuildScript` matches an MPS build project in its build solution;
- each listed module descriptor exists on disk and is listed by one MPS build project only;
- no module cycle spans two different MPS builds;
- no two made modules write outputs into overlapping directories, and no model root or Java library overlaps an output
  directory.

A listed module does not need to be a project module (listed in `.mps/modules.xml`), though `updateModuleDeps` extracts
modules from the configured MPS projects
([`MpsExtension.mpsProjectDirectories`](../reference/extension.md#mpsextension)).

## Make tasks and module cycles

Generating modules in the wrong order breaks compilation, while re-reading every model body on every Gradle build would
break Gradle's configuration cache.

When [`makeModulesSeparately()`](../reference/extension.md#mpsextension) runs at configuration time, the plugin reads
the checked-in `<descriptor>.deps.json` files of the build solutions and their listed modules (so editing a non-build
model—or any model when `mps.builds` is declared manually—invalidates Gradle's configuration cache only when its
`.deps.json` changes; when [`buildsFromBuildSolutions(...)`](../reference/extension.md#mpsextension) is used, editing a
build solution's `.msd` or XML build models invalidates it directly).

From that graph, the plugin registers:

- `make_<module>` ([`MakeTask`](../reference/tasks.md#maketask)) for each made module (languages and their generators
  get separate tasks);
- `make_<module>_cycle` ([`MakeTask`](../reference/tasks.md#maketask)) for each module cycle (named after its
  alphabetically first module);
- `makeBuildSolutionsUsingWorker` ([`MakeTask`](../reference/tasks.md#maketask)), which makes the build solutions in the
  cacheable make worker and backs the `generateAntBuildScripts` lifecycle task.

Modules that MPS does not generate (such as devkits and `compile="ext"` modules) get no make task.

<details>
<summary>What modules makeBuildSolutionsUsingWorker loads and how to debug failures</summary>

Before making the build solutions, `makeBuildSolutionsUsingWorker` deletes each build solution's declared output
directories (its output root, `.caches` sibling, `classes_gen` when compiled by MPS, and any matching extra output
directories). Existing Ant build scripts stay on disk until MPS overwrites them, so a failed run does not delete tracked
scripts.

`makeBuildSolutionsUsingWorker` loads the build solutions as source modules alongside the listed modules of this Gradle
project that generating the build solutions needs: their declared dependencies, imported devkits (with exported
solutions and generation plans), and used or engaged languages (with generators and runtimes).

Build solutions of opted-in Gradle project dependencies are loaded as source modules; build solutions of Ant-generated
Gradle project dependencies are loaded as packaged modules from their artifacts directories; build solutions of external
libraries are always loaded as packaged modules from
[`MpsExtension.externalLibraryDirectories`](../reference/extension.md#mpsextension).

When making fails, `makeBuildSolutionsUsingWorker` prints MPS's errors and points to the worker's `idea.log` under
`<settingsDir>/.gradle/mps-make-worker/worker-<n>/system/log` (also logged at `--info` on success).

The make worker uses `project-loader` from [mps-build-backends](https://github.com/mbeddr/mps-build-backends), resolved
through the `mpsMakeWorker` [configuration](../reference/configurations-and-properties.md#configurations). Declare a
dependency in `mpsMakeWorker` to override its version.

</details>

Each make task depends on the make tasks of modules that MPS must make before it. It runs with the generator options
(`BuildMps_GeneratorOptions`, or MPS build-language defaults) and Java level of its owning MPS build project and loads
only the modules in its generation closure.

## Cross-project per-module variants

In a multi-project Gradle build, waiting for an upstream Gradle project to run `assemble<Name>` serializes the Gradle
build even when a downstream module only needs one upstream language.

How a make task loads modules from a Gradle project dependency depends on whether the upstream Gradle project also calls
[`MpsExtension.makeModulesSeparately`](../reference/extension.md#mpsextension):

- **Upstream opts in:** each module listed in a published [`MainBuild`](../reference/builds.md#mainbuild) is exposed
  through a per-module variant of
  [`apiElements`](../reference/configurations-and-properties.md#resolvable-and-consumable-configurations) (including
  transitive forwarding across `api` and `embedded` Gradle project dependency chains). Downstream make tasks (and
  `makeBuildSolutionsUsingWorker`, for build-language extensions) load only the needed upstream modules from their
  sources and make outputs without running upstream `assemble<Name>`. Modules in unpublished
  [`MainBuild`](../reference/builds.md#mainbuild)s (`published = false`) or
  [`TestBuild`](../reference/builds.md#testbuild)s are not exposed directly, though a published module pulls any
  unpublished helper modules it depends on transitively.
- **Upstream uses the Ant generate step:** make tasks load the upstream Gradle project's packaged modules from its
  artifacts directories (built by its `assemble<Name>` tasks).

Modules of external libraries are loaded from
[`MpsExtension.externalLibraryDirectories`](../reference/extension.md#mpsextension). At execution time, every make task
verifies that all required external module IDs and directly imported devkits (along with their associated generation
plan models) are present in the repository and fails naming any missing module or devkit. Gradle included builds
(composite builds) are not supported for per-module variants in this version.

## Build caching and relocatability

Re-making unchanged modules wastes CI and local build time, while stale `classes_gen` files can cause MPS to skip needed
recompilation.

Every [`MakeTask`](../reference/tasks.md#maketask) (`make_<module>`, `make_<module>_cycle`, and
`makeBuildSolutionsUsingWorker`) is `@CacheableTask`. Before running, each make task deletes its declared output
directories, then caches the directories that MPS writes for its modules (the output root—`source_gen` by
default—`classes_gen`, `test_gen`, plain-text and documentation facet directories, their `.caches` siblings, and any
declared extra output directories).

All file inputs use relative path sensitivity, so build-cache entries are relocatable across checkouts at different
paths for Java-only modules. Modules compiled with Kotlin are not relocatable (MPS writes absolute paths into
`kotlin_compiled_cache.xml`), and generated LaTeX documentation embeds absolute paths. Files outside model roots that
models reference (such as icons or module resources) are not declared as inputs. See
[`MakeTask`](../reference/tasks.md#maketask) for what inputs make tasks track.

## Incremental assemble and check tasks

Without state tracking on `assemble<Name>` and `check<Name>`, Gradle re-runs Ant packaging and tests on every Gradle
build (including unchanged upstream Gradle projects in multi-project Gradle builds), and downstream tasks cannot consume
`build.assembleTask` directly via `from(build.assembleTask)`.

When [`MpsExtension.makeModulesSeparately`](../reference/extension.md#mpsextension) is enabled, the plugin declares
incremental inputs and outputs on `assemble<Name>` and `check<Name>` so unchanged tasks are marked `UP-TO-DATE` (while
keeping [`RunAnt`](../reference/tasks.md#runant) `@DisableCachingByDefault`, so build caching stays off unless opted in
per task):

- **Inputs** (on top of `RunAnt`'s built-in inputs): the MPS distribution, the contents of `artifactsDirectories`
  (upstream MPS builds and extracted external libraries), listed module descriptors and sources, non-cache make task
  outputs (the output root—`source_gen` by default—`test_gen`, plain-text, documentation, and configured `extraOutputs`,
  plus `classes_gen` only when the MPS build project enables `useMakeTask`), and file/fileset inputs extracted into
  `<descriptor>.deps.json` from the MPS build project's parts and layout (such as module resources, hand-written Java
  sources, JAR dependencies, and layout `file`/`files`/`copy` entries, honoring `include`/`exclude` selectors).
- **Outputs of `assemble<Name>`** ([`MainBuild`](../reference/builds.md#mainbuild)): `build.artifactsDirectory`, which
  lets downstream tasks wire `from(build.assembleTask)` directly and keeps `zip` `UP-TO-DATE` when nothing changed.
- **Outputs of `check<Name>`** ([`TestBuild`](../reference/builds.md#testbuild)): the individual JUnit XML report files
  extracted from each `test modules` aspect in the MPS build project (`TEST-junit-jupiter-<buildProjectName>.xml` and
  `TEST-junit-vintage-<buildProjectName>.xml` in `reportsDir`, or the MPS build project's base directory when
  `reportsDir` is unset; `open-test-report.xml` when `openTestReport` is `true`; or all three when `openTestReport`
  references a build project macro or property). Declaring individual files avoids overlapping outputs when multiple
  test builds share a report directory; `artifactsDirectory` is not declared as an output on test builds, and test
  builds with no `test modules` aspect stay untracked.

If an MPS build project contains a concept from a custom build-language extension that `updateModuleDeps` does not
recognize, it records the concept name in `<descriptor>.deps.json` (without traversing its children), and the plugin
emits a warning the first time it sees it while still tracking the task. If the concept reads extra files on disk,
declare them with Gradle's standard `inputs.files(...)` on `assembleTask` or `assembleAndCheckTask` (and declare any
custom outputs such as coverage reports with `outputs.dir(...)`). Silence warnings for concepts you have accounted for
with [`CachingOptions.ignoreBuildConcepts`](../reference/extension.md#cachingoptions) inside
[`MpsExtension.caching`](../reference/extension.md#mpsextension):

```kotlin
mps {
    caching {
        ignoreBuildConcepts("com.example.build.structure.CustomPlugin")
    }

    makeModulesSeparately()
}
```

## Extra output directories

Custom MPS make facets and generators can write generated files to directories that module descriptors do not declare
(for example, `doc_gen` written by `com.mbeddr.doc`). Without declaring them, Gradle would neither delete stale files
before making nor cache or forward those directories.

Declare them inside [`MpsExtension.caching`](../reference/extension.md#mpsextension) using
[`CachingOptions.extraOutputs`](../reference/extension.md#cachingoptions),
[`ExtraOutputs`](../reference/extension.md#extraoutputs), and
[`ExtraOutputDirectories`](../reference/extension.md#extraoutputdirectories):

```kotlin
mps {
    caching {
        extraOutputs {
            language("2374bc90-7e37-41f1-a9c4-c2e35194c36a(com.mbeddr.doc)") { directory("doc_gen") }
            devkit("b7c4d190-5e2a-4c8f-9a13-8e4f6b2c1d0a(com.example.base.devkit)") { directory("xml_gen") }
            module("4078ebaa-02fd-430a-ab03-975592a2372c(com.mbeddr.doc.test.documents)") { directory("custom_out") }
        }
    }

    makeModulesSeparately()
}
```

Repeated `mps.caching { extraOutputs { ... } }` calls merge additively before
[`makeModulesSeparately()`](../reference/extension.md#mpsextension), so a convention plugin can declare shared rules
while individual subprojects add subproject-specific ones. Rules have no effect if
[`makeModulesSeparately()`](../reference/extension.md#mpsextension) is not called.

Matched directories become part of the make task's outputs, selective cache key, downstream make task inputs and
per-module variants, and `cleanMpsGenerated`. See [`ExtraOutputs`](../reference/extension.md#extraoutputs) for matching
rules (including own-devkit expansion and external devkit caveats) and
[`ExtraOutputDirectories`](../reference/extension.md#extraoutputdirectories) for path resolution, `.caches` siblings,
and validation errors.

## Parallel make workers

Running make tasks one at a time leaves CPU cores idle, while starting an unlimited number of MPS JVMs exhausts RAM.

Make tasks run concurrently across multiple make worker processes. Each worker isolates its MPS configuration, system,
and log files in a locked `worker-<n>` subdirectory under `<settingsDir>/.gradle/mps-make-worker`, wiped when the worker
starts. Because that directory is shared across the Gradle build, subprojects with matching
`externalLibraryDirectories`, `pathVariables`, `javaLauncher`, `maxHeapSize`, and `environment` automatically reuse the
same make worker processes.

All [`MakeTask`](../reference/tasks.md#maketask)s, `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, and
`checkModuleDeps` tasks automatically share the Gradle build's
[parallel MPS task limit](05-build-lifecycle.md#limiting-parallel-mps-tasks) via
[`MpsExtension.parallelismService`](../reference/extension.md#mpsextension) (overridable with
[`com.specificlanguages.mps.maxParallelMpsTasks`](../reference/configurations-and-properties.md#comspecificlanguagesmpsmaxparallelmpstasks)).

Configure worker JVM heap size once on [`MpsExtension.maxHeapSize`](../reference/extension.md#mpsextension) so all make
tasks, `makeBuildSolutionsUsingBackend`, `updateModuleDeps`, and `checkModuleDeps` share uniform JVM settings:

```kotlin
mps {
    maxHeapSize = "4g"
}
```

## Falling back to an Ant-based build

For a release build, you may want to bypass per-module make tasks and build caching—analogous to running Gradle with
`--no-build-cache`—so Ant runs the generate step directly.

Pass [`-Pmps.makeModulesSeparately=false`](../reference/configurations-and-properties.md#mpsmakemodulesseparately) (or
skip calling [`MpsExtension.makeModulesSeparately`](../reference/extension.md#mpsextension)) to return the generate step
of every MPS build to Ant (`generate<Name>` → `antGenerate<Name>`), omit per-module make tasks and per-module
cross-project variants, and run `generateAntBuildScripts` uncached via `execute-generators`. Neither manual
`builds { ... }` declarations nor [`buildsFromBuildSolutions(...)`](../reference/extension.md#mpsextension) require
`.deps.json` files in Ant mode. `assemble<Name>` and `check<Name>` continue running through Ant as usual.

See [Make modules separately (experimental)](../guides/make-modules-separately.md) for the complete setup and fallback
commands.

**Next:** [7. Publishing](07-publishing.md) covers layout prerequisites, Maven publication, and non-plugin consumers.
