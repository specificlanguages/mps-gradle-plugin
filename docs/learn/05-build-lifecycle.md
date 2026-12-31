# 5. The build lifecycle

## Preparing for design time

Before opening an MPS project in MPS, your external libraries must be extracted and your bundled dependencies must be
synced into the source tree.

Run the `setup` task:

```shell
./gradlew setup
```

`setup` runs the tasks producing [`MpsExtension.externalLibraryDirectories`](../reference/extension.md#mpsextension)
(`resolveMpsLibraries` by default), every `resolve<Name>` task of
[`MpsExtension.bundledDependencies`](../reference/extension.md#mpsextension), and `:setup` of each direct Gradle project
dependency. It does not run MPS or build Gradle project dependencies.

## Generating Ant build scripts

Checking generated Ant build scripts into Git and remembering to regenerate them in MPS after every build-model edit
causes drift between MPS and CI.

The `generateAntBuildScripts` lifecycle task regenerates all Ant build scripts of the Gradle project from your build
solutions. By default it delegates to `makeBuildSolutionsUsingBackend`, which runs `execute-generators` from
[mps-build-backends](https://github.com/mbeddr/mps-build-backends) (resolved through the `executeGenerators`
[configuration](../reference/configurations-and-properties.md#configurations)) on each MPS project holding your build
solutions without task state tracking.

When you opt into [making modules separately](06-making-modules-separately.md#make-tasks-and-module-cycles)
([`MpsExtension.makeModulesSeparately`](../reference/extension.md#mpsextension)), `generateAntBuildScripts` delegates to
the cacheable `makeBuildSolutionsUsingWorker` [make worker](01-why-mps-gradle-plugin.md#the-three-worlds-of-mps) task
instead of `makeBuildSolutionsUsingBackend`.

## Generating, assembling, and testing

Running Ant build scripts by hand requires remembering target order, cleaning stale compilation outputs before
packaging, and orchestrating multiple MPS builds in dependency order.

For every [`MpsBuild`](../reference/builds.md#mpsbuild) named `<name>`, the plugin wires a standard task chain (see
[Registered tasks](../reference/tasks.md#registered-tasks) and the
[Task dependency graph](../reference/tasks.md#task-dependency-graph)):

1. `generate<Name>` – lifecycle task that generates and compiles the MPS build's modules. By default it depends on
   `antGenerate<Name>`, which runs the Ant `generate` target (generate step) after `generateAntBuildScripts`.
2. `assemble<Name>` ([`MainBuild`](../reference/builds.md#mainbuild) only) – runs Ant `clean` and `assemble` (assemble
   step) in that order, placing packaged modules in `artifactsDirectory`.
3. `check<Name>` ([`TestBuild`](../reference/builds.md#testbuild) only) – runs Ant `clean` and `check` in that order (in
   MPS-generated Ant build scripts, `check` depends on `assemble`).

The Ant `clean` target removes temporary compilation outputs and the artifact layout before packaging, preventing stale
classes from leaking into artifacts. It preserves generated sources (`cleanSources` is not run), so Ant recompiles Java
sources cleanly for each assembly.

Top-level lifecycle tasks (`generate`, `assemble`, `test`, `check`, and `clean` via `cleanMpsGenerated`) aggregate all
MPS builds of the Gradle project. See [Registered tasks](../reference/tasks.md#registered-tasks) for each task's exact
dependencies and cleaning rules.

## Path variables and build project macros

MPS models and module descriptors use path variables (`${name}`), while MPS build projects declare build project macros
fed by Ant properties of the same name. Keeping both synchronized manually across MPS and Ant is error prone.

Configure them once in [`MpsExtension.pathVariables`](../reference/extension.md#mpsextension):

```kotlin
mps {
    pathVariables.put("my_root", layout.projectDirectory.dir("extra").asFile)
}
```

The plugin passes every entry to the make worker as a path variable and to every
[`RunAnt`](../reference/tasks.md#runant) task as an Ant path property. To override the artifacts directory of a
dependency MPS build project `X`, put `artifacts.X` in
[`MpsExtension.pathVariables`](../reference/extension.md#mpsextension); explicit `pathProperties` take precedence over
automatic `artifactsDirectories`.

## Running arbitrary Ant targets

Some MPS projects have custom Ant files beyond the standard MPS builds. Registering a task of type
[`RunAnt`](../reference/tasks.md#runant) inherits the plugin's MPS, JBR, Ant classpath, path variable, and isolated
temporary-directory conventions automatically.

[`RunAnt`](../reference/tasks.md#runant) writes all properties into a `-propertyfile` file rather than `-D` options, so
the Ant command line stays within OS length limits regardless of the number of dependencies. See
[`RunAnt`](../reference/tasks.md#runant) for every pre-configured property and
[Run a custom Ant target](../guides/run-custom-ant-targets.md) for a step-by-step example.

## Limiting parallel MPS tasks

Running MPS tasks one at a time leaves CPU cores idle, while starting an unlimited number of MPS JVMs in parallel across
a multi-project Gradle build exhausts RAM.

The plugin registers a shared Gradle build service,
[`MpsExtension.parallelismService`](../reference/extension.md#mpsextension), that caps how many MPS-running tasks
execute concurrently across the entire Gradle build based on host CPUs and physical memory (further limited by Gradle's
`--max-workers`). See
[`com.specificlanguages.mps.maxParallelMpsTasks`](../reference/configurations-and-properties.md#comspecificlanguagesmpsmaxparallelmpstasks)
for the default formula and how to override it.

The service is attached automatically to the plugin's MPS-running tasks (such as `makeBuildSolutionsUsingBackend`,
`makeBuildSolutionsUsingWorker`, `make_*`, `updateModuleDeps`, `checkModuleDeps`, `antGenerate<Name>`, and
`check<Name>`; see [`MpsExtension.parallelismService`](../reference/extension.md#mpsextension) for the full list). It is
**not** attached to `assemble<Name>` (which runs Ant `javac` and packaging without starting MPS) or to user-registered
[`RunAnt`](../reference/tasks.md#runant) tasks, so cheap packaging tasks are not stalled behind MPS JVMs.

If you register a custom task (such as a [`RunAnt`](../reference/tasks.md#runant) task invoking a custom MPS target)
that launches MPS, attach [`MpsExtension.parallelismService`](../reference/extension.md#mpsextension) so it shares the
same concurrency budget:

```kotlin
import com.specificlanguages.mps.RunAnt

tasks.register<RunAnt>("myMpsAntTask") {
    usesService(mps.parallelismService)
    // ...
}
```

**Next:** [6. Making modules separately (experimental)](06-making-modules-separately.md) replaces the monolithic Ant
generate step with cacheable per-module make tasks.
