# Builds and bundled dependencies reference

Domain object types registered in `mps.builds` and `mps.bundledDependencies` in package `com.specificlanguages.mps`.

## MpsBuild

Base type of [`MainBuild`](#mainbuild) and [`TestBuild`](#testbuild) entries in
[`MpsExtension.builds`](extension.md#mpsextension).

```kotlin
abstract class MpsBuild : Named {
    val generateTask: TaskProvider<Task>

    abstract val mpsProjectDirectory: DirectoryProperty
    abstract val buildSolutionDescriptor: RegularFileProperty
    abstract val antBuildScript: RegularFileProperty
    abstract val artifactsDirectory: DirectoryProperty
    abstract val dependencies: SetProperty<MainBuild>

    fun dependsOn(vararg builds: MainBuild)
}
```

### Properties and methods

- `name` – build name (from `Named`), capitalized to form task names (`generate<Name>`, `antGenerate<Name>`,
  `assemble<Name>`, `check<Name>`).
- `mpsProjectDirectory` – MPS project directory that contains the build solution. Defaults to `layout.projectDirectory`
  (set automatically by [`MpsExtension.buildsFromBuildSolutions`](extension.md#mpsextension)).
- `buildSolutionDescriptor` – descriptor file (`.msd`) of the build solution.
- `antBuildScript` – Ant build script generated from the MPS build project.
- `artifactsDirectory` – artifacts directory into which the assemble step places packaged modules (passed to Ant as
  `build.layout`). Required for manually configured builds (set automatically by
  [`MpsExtension.buildsFromBuildSolutions`](extension.md#mpsextension)). Its directory name must match the MPS build
  project name so dependent Ant build scripts find it as `artifacts.<name>`.
- `dependencies` – other [`MainBuild`](#mainbuild) instances of the same Gradle project that this MPS build depends on.
- `dependsOn(vararg builds: MainBuild)` – adds `builds` to `dependencies`. An MPS build may depend only on a
  [`MainBuild`](#mainbuild).
- `generateTask` – lifecycle task `generate<Name>` (`TaskProvider<Task>`). Depends on `antGenerate<Name>` by default, or
  on `generateAntBuildScripts` and the MPS build's make tasks after
  [`MpsExtension.makeModulesSeparately`](extension.md#mpsextension) is called.

**Learn:** [Declaring MPS builds](../learn/03-mps-builds.md#declaring-mps-builds),
[Dependencies between MPS builds](../learn/03-mps-builds.md#dependencies-between-mps-builds).

## MainBuild

A production MPS build in [`MpsExtension.builds`](extension.md#mpsextension). Subtype of [`MpsBuild`](#mpsbuild).

```kotlin
abstract class MainBuild : MpsBuild {
    val assembleTask: TaskProvider<out RunAnt>
    abstract val published: Property<Boolean>
}
```

- `assembleTask` – task `assemble<Name>` of type [`RunAnt`](tasks.md#runant), running Ant targets `clean` and `assemble`
  in that order. Depends on `generate<Name>`, `generateAntBuildScripts`, and `assembleTask` of each MPS build in
  `dependencies`.
- `published` – whether artifacts of this MPS build are included in the `zip` task and exposed to dependent Gradle
  projects (through `artifactDirectories`, `buildSolutions`, and per-module variants). Defaults to `true`. Set to
  `false` for internal or sandbox MPS builds; `assemble` still builds them.

**Learn:** [Declaring MPS builds](../learn/03-mps-builds.md#declaring-mps-builds),
[Packaging and publishing](../learn/07-publishing.md#packaging-and-publishing).

## TestBuild

A test MPS build in [`MpsExtension.builds`](extension.md#mpsextension). Subtype of [`MpsBuild`](#mpsbuild).

```kotlin
abstract class TestBuild : MpsBuild {
    val assembleAndCheckTask: TaskProvider<out RunAnt>
}
```

- `assembleAndCheckTask` – task `check<Name>` of type [`RunAnt`](tasks.md#runant), running Ant targets `clean` and
  `check` in that order. Depends on `generate<Name>`, `generateAntBuildScripts`, and `assembleTask` of each MPS build in
  `dependencies`. In MPS-generated Ant build scripts, `check` depends on `assemble`.

**Learn:** [Declaring MPS builds](../learn/03-mps-builds.md#declaring-mps-builds),
[Generating, assembling, and testing](../learn/05-build-lifecycle.md#generating-assembling-and-testing).

## BundledDependency

One bundled dependency entry in [`MpsExtension.bundledDependencies`](extension.md#mpsextension).

```kotlin
abstract class BundledDependency : Named, Dependencies {
    val configuration: NamedDomainObjectProvider<Configuration>
    val resolveTask: NamedDomainObjectProvider<Sync>

    abstract val destinationDir: DirectoryProperty
    abstract val dependency: DependencyCollector
}
```

- `name` – entry name (from `Named`), used for the Gradle configuration name and capitalized to form `resolve<Name>`.
- `destinationDir` – directory inside the source tree where downloaded files are synced. Must be unique across entries.
- `configuration` – non-consumable Gradle configuration named `<name>`. Configure it to change transitivity, attributes,
  or resolution rules. When targeting a multi-variant Gradle project, configure variant attributes as described in
  Gradle's
  [variant-aware dependency management documentation](https://docs.gradle.org/current/userguide/variant_model.html).
- `dependency` – Gradle `DependencyCollector` attached to `configuration`; invoke it as
  `dependency("group:name:version")` or `dependency(project(":helper"))` (using Gradle's `Dependencies` mixin) to add
  artifacts.
- `resolveTask` – `Sync` task `resolve<Name>` that resolves `configuration` into `destinationDir`, stripping version
  numbers from downloaded module artifact filenames (keeping classifiers when present).

**Learn:** [Bundled dependencies](../learn/04-dependencies.md#bundled-dependencies).
