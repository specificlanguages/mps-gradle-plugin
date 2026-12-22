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
tested with MPS 2025.1.6 and targets MPS 2026.1 and later. Call `makeModulesSeparately()` once, after all entries in
[`MpsExtension.builds`](../reference/extension.md#mpsextension) are registered.

## Checked-in module dependency files (`.deps.json`)

To plan make tasks and track inputs accurately without downloading or starting MPS at configuration time, the plugin
reads checked-in `<descriptor>.deps.json` files placed next to each module descriptor (`.mpl`, `.msd`, `.devkit`).

Generate or refresh these files with `updateModuleDeps` (type
[`ExtractModuleDeps`](../reference/tasks.md#extractmoduledeps)) and check them into Git:

```shell
./gradlew updateModuleDeps
```

When setting up a Gradle project for the first time, run `./gradlew updateModuleDeps` and commit the generated
`.deps.json` files **before** switching `build.gradle.kts` to
[`MpsExtension.buildsFromBuildSolutions`](../reference/extension.md#mpsextension) or `makeModulesSeparately()` (so
derived builds exist before any `builds.named(...)` or task customizations run).

`updateModuleDeps` opens the Gradle project's MPS projects in a lightweight `EnvironmentKind.MPS` worker and uses MPS's
own APIs to extract each module's descriptor dependencies, model language/devkit/engaged imports, devkit
`<generation-plan>` dependencies (including included plans), facet output directories, and MPS build projects. Verify in
CI that checked-in `.deps.json` files stay in sync with your MPS sources using:

```shell
./gradlew checkModuleDeps
```

If `.deps.json` files are missing (for example on a fresh opt-in), Gradle configuration still succeeds so
`updateModuleDeps` can run, while lifecycle and make tasks fail at execution time pointing to the missing files.

## Requirements

Making modules separately enforces a stricter MPS project layout than Ant. Configuration fails unless:

- each MPS build's `antBuildScript` matches an MPS build project in its build solution;
- each listed module is listed by one MPS build project only;
- no two made modules write outputs into overlapping directories, and no model root or Java library overlaps an output
  directory.

A listed module does not need to be a project module (listed in `.mps/modules.xml`), though `updateModuleDeps` extracts
modules from the configured MPS projects (`ExtractModuleDeps.mpsProjectDirectories`).

## Make tasks and module cycles

Generating modules in the wrong order breaks compilation, while re-reading every model body on every build would break
Gradle's configuration cache.

When `makeModulesSeparately()` runs at configuration time, the plugin reads the checked-in `<descriptor>.deps.json`
files of the build solutions and their listed modules (so editing a model invalidates Gradle's configuration cache only
when its `.deps.json` changes).

From that graph, the plugin registers:

- `make_<module>` ([`MakeModuleCycle`](../reference/tasks.md#makemodulecycle)) for each made module (languages and their
  generators get separate tasks);
- `make_<module>_cycle` ([`MakeModuleCycle`](../reference/tasks.md#makemodulecycle)) for each module cycle (named after
  its alphabetically first module).

Modules that MPS does not generate (such as devkits and `compile="ext"` modules) get no make task. Build solutions are
made by `generateBuildScripts` ([`MakeBuildSolutions`](../reference/tasks.md#makebuildsolutions)), which also becomes
cacheable once `makeModulesSeparately()` is enabled.

Each make task depends on the make tasks of modules that MPS must make before it. It runs with the
[`MakeGeneratorOptions`](../reference/tasks.md#makegeneratoroptions) and Java level of its owning MPS build project and
loads only the modules in its generation closure.

## Cross-project per-module variants

In a multi-project Gradle build, waiting for an upstream Gradle project to run `assemble<Name>` serializes the build
even when a downstream module only needs one upstream language.

How a make task loads modules from a Gradle project dependency depends on whether the upstream Gradle project also calls
[`MpsExtension.makeModulesSeparately`](../reference/extension.md#mpsextension):

- **Upstream opts in:** each module listed in a published [`MainBuild`](../reference/builds.md#mainbuild) is exposed
  through a per-module variant of `apiElements` (including transitive forwarding across `api` and `embedded` Gradle
  project dependency chains). Downstream make tasks (and `generateBuildScripts`, for build-language extensions) load
  only the needed upstream modules from their sources and make outputs without running upstream `assemble<Name>`.
  Modules in unpublished [`MainBuild`](../reference/builds.md#mainbuild)s (`published = false`) or
  [`TestBuild`](../reference/builds.md#testbuild)s are not exposed directly, though a published module pulls any
  unpublished helper modules it depends on transitively.
- **Upstream uses the Ant generate step:** make tasks load the upstream Gradle project's packaged modules from its
  artifacts directories (built by its `assemble<Name>` tasks).

Modules of external libraries are loaded from the external libraries directory. At execution time, every make task
verifies that all required external module IDs and directly imported devkits (along with their associated generation
plan models) are present in the repository and fails naming any missing module or devkit. Gradle included builds
(composite builds) are not supported for per-module variants in this version.

## Build caching and relocatability

Re-making unchanged modules wastes CI and local build time, while stale `classes_gen` files can cause MPS to skip needed
recompilation.

Every [`MakeModuleCycle`](../reference/tasks.md#makemodulecycle) task (and `generateBuildScripts` when making modules
separately) is `@CacheableTask`. Before running, each make task deletes its declared output directories, then caches the
directories that MPS writes for its modules (the output root—`source_gen` by default—`classes_gen`, `test_gen`,
plain-text and documentation facet directories, their `.caches` siblings, and any declared extra output directories).

All file inputs use relative path sensitivity, so build-cache entries are relocatable across checkouts at different
paths for Java-only modules. Modules compiled with Kotlin are not relocatable (MPS writes absolute paths into
`kotlin_compiled_cache.xml`), and generated LaTeX documentation embeds absolute paths. Files outside model roots that
models reference (such as icons or module resources) are not declared as inputs. See
[`MakeTask`](../reference/tasks.md#maketask) for the full list of task inputs.

## Extra output directories

Custom MPS make facets and generators can write generated files to directories that module descriptors do not declare
(for example, `doc_gen` written by `com.mbeddr.doc`). Without declaring them, Gradle would neither delete stale files
before making nor cache or forward those directories.

Declare them inside [`MpsExtension.makeModulesSeparately`](../reference/extension.md#mpsextension) using
[`MakeModulesSeparatelyOptions.extraOutputs`](../reference/extension.md#makemodulesseparatelyoptions),
[`ExtraOutputs`](../reference/extension.md#extraoutputs), and
[`ExtraOutputDirectories`](../reference/extension.md#extraoutputdirectories):

```kotlin
mps {
    makeModulesSeparately {
        extraOutputs {
            language("2374bc90-7e37-41f1-a9c4-c2e35194c36a(com.mbeddr.doc)") { directory("doc_gen") }
            devkit("b7c4d190-5e2a-4c8f-9a13-8e4f6b2c1d0a(com.example.base.devkit)") { directory("xml_gen") }
            module("4078ebaa-02fd-430a-ab03-975592a2372c(com.mbeddr.doc.test.documents)") { directory("custom_out") }
        }
    }
}
```

- `language(...)` matches own modules (including build solutions) whose models import the language directly, import an
  own devkit exporting it (directly or through extended own devkits), or engage it on generation. External devkits are
  not expanded at configuration time; use `devkit(...)` (or `module(...)`) for modules affected through an external
  devkit.
- `devkit(...)` matches own modules (including build solutions) whose models import the devkit directly or import an own
  devkit that extends it (directly or through extended own devkits). This matches devkits from Gradle project
  dependencies and external libraries as well, provided the rule names the devkit imported by the model (or extended by
  an own devkit)—external devkits themselves are not expanded at configuration time.
- `module(...)` matches one own module. All three accept an MPS module reference (from _Copy Module Reference_ in MPS)
  or a bare module ID. Unmatched rules are ignored.
- `directory(path)` resolves relative to the parent of each matched module's output root (the module directory for
  standard languages and solutions; `<module>/generator` for nested generators). If a custom make facet also writes a
  `.caches` sibling directory, declare it explicitly with a second `directory("<dir>.caches")` call.
- Matched directories become part of the task's outputs, selective cache key (`extraOutputPathsByModule`), downstream
  `dependencyOutputs` and per-module variants, and `cleanMpsGenerated`.

Extra outputs are skipped for modules without make tasks (devkits, `compile="ext"` modules, or modules without
generation targets) and when a module's output root is missing or outside the module directory. See
[`ExtraOutputDirectories`](../reference/extension.md#extraoutputdirectories) for path validation and overlap error
rules.

## Parallel make workers

Running make tasks one at a time leaves CPU cores idle, while starting an unlimited number of MPS JVMs exhausts RAM.

Make tasks run concurrently across multiple make worker processes. Each worker isolates its MPS configuration, system,
and log files in a locked `worker-<n>` subdirectory under [`MakeTask.workerDirectory`](../reference/tasks.md#maketask)
(`build/tmp/mpsMakeWorker` by default), wiped when the worker starts.

A shared build service caps concurrent make tasks across the entire Gradle build based on host CPUs and physical memory
(further limited by Gradle's `--max-workers`). See
[`com.specificlanguages.mps.maxParallelMakeTasks`](../reference/configurations-and-properties.md#gradle-properties) for
the default formula and how to override it.

Configure JVM settings on [`MakeTask`](../reference/tasks.md#maketask) uniformly so tasks share the same worker pool:

```kotlin
import com.specificlanguages.mps.MakeTask

tasks.withType<MakeTask>().configureEach {
    maxHeapSize = "4g"
}
```

## Falling back to an Ant-based build

For a release build, you may want to bypass per-module make tasks and build caching—analogous to running Gradle with
`--no-build-cache`—so Ant runs the generate step directly.

Because [`MpsExtension.makeModulesSeparately`](../reference/extension.md#mpsextension) is purely opt-in and independent
of [`MpsExtension.buildsFromBuildSolutions`](../reference/extension.md#mpsextension), guard the call with a Gradle
property:

```kotlin
mps {
    buildsFromBuildSolutions(
        layout.projectDirectory.file("solutions/my.library.build/my.library.build.msd"),
    )

    val makeSeparately = providers.gradleProperty("makeModulesSeparately").map(String::toBoolean).getOrElse(true)
    if (makeSeparately) {
        makeModulesSeparately()
    }
}
```

Passing `-PmakeModulesSeparately=false` returns the generate step of every MPS build to Ant (`generate<Name>` →
`antGenerate<Name>`), omits per-module make tasks and per-module cross-project variants, and runs `generateBuildScripts`
uncached via `execute-generators`. If `buildsFromBuildSolutions(...)` is used, it still reads the build solution
`.deps.json` files; manual `builds { ... }` declarations without `makeModulesSeparately()` require no `.deps.json` files
at all. `assemble<Name>` and `check<Name>` continue running through Ant as usual.

**Next:** [7. Publishing](07-publishing.md) covers layout prerequisites, Maven publication, and non-plugin consumers.
