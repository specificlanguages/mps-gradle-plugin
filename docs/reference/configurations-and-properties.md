# Configurations, component, and Gradle properties reference

Non-type public surfaces exposed by [`com.specificlanguages.mps`](extension.md#comspecificlanguagesmps).

## Configurations

### Dependency scopes (user-declared)

| Configuration        | Purpose                                                                                                                                                                                                                                       | Published in POM / module metadata |
| -------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------- |
| `mps`                | Generic MPS distribution zip (must resolve to a single artifact).                                                                                                                                                                             | No                                 |
| `jbr`                | JetBrains Runtime distribution or marker artifact such as `com.jetbrains.mps:mps-jbr` (provided by [jbr-toolchain](../../subprojects/jbr-toolchain/README.md); must resolve to a single artifact).                                            | No                                 |
| `api`                | Production external libraries and Gradle project dependencies visible to consumers.                                                                                                                                                           | Yes (`compile` scope)              |
| `testImplementation` | Test-only external libraries and Gradle project dependencies (extends `api`).                                                                                                                                                                 | No                                 |
| `embedded`           | Embedded dependencies whose packaged modules are included in this Gradle project's own zip.                                                                                                                                                   | No                                 |
| `executeGenerators`  | `execute-generators` from `mps-build-backends` used by `makeBuildSolutionsUsingBackend` (`generateAntBuildScripts` when not making modules separately; has a built-in default dependency; declare a dependency here to override the version). | No                                 |
| `mpsMakeWorker`      | `project-loader` from `mps-build-backends` used by make tasks and `updateModuleDeps` / `checkModuleDeps` (non-transitive; has a built-in default dependency; declare a dependency here to override the version).                              | No                                 |

Each [`BundledDependency`](builds.md#bundleddependency) in `mps.bundledDependencies` also registers a non-consumable
configuration with the same name as the entry.

### Resolvable and consumable configurations

- `mpsLibraries` (resolvable) – extends `api`, `testImplementation`, and `embedded`; requests attribute
  [`MpsAttributes.CONTENTS`](#attributes)`=`[`MpsAttributes.CONTENTS_ARTIFACTS`](#attributes) (`"artifacts"`). Used by
  `resolveMpsLibraries` and internal artifact views.
- `exportedMpsLibraries` (resolvable) – extends `api` and `embedded` (excluding `testImplementation`); used to forward
  per-module outputs across Gradle project dependency chains.
- `apiElements` (consumable) – extends `api`; primary artifact is the `zip` task output with attribute
  [`MpsAttributes.CONTENTS`](#attributes)`=`[`MpsAttributes.CONTENTS_ARTIFACTS`](#attributes). Exposes secondary
  unpublished variants for Gradle project dependencies:
  - `artifactDirectories` (`com.specificlanguages.mps.contents = "artifacts"`, `artifactType = "directory"`,
    `com.specificlanguages.mps.makes-modules-separately = "false" | "true"`) – artifacts directories of published
    [`MainBuild`](builds.md#mainbuild) entries.
  - `buildSolutions` (variant attributes `com.specificlanguages.mps.contents = "build-solutions"`,
    `com.specificlanguages.mps.makes-modules-separately = "false" | "true"`; artifact type `"mps-build-solution"`) –
    populated when [`MpsExtension.makeModulesSeparately`](extension.md#mpsextension) is enabled; exposes the source
    files of build solutions of published [`MainBuild`](builds.md#mainbuild) entries and their runtime closure.
  - `mpsModule_<escaped-id>` (variant attributes `com.specificlanguages.mps.contents = "module-outputs"`,
    `com.specificlanguages.mps.module = "<module-id>"`; artifact type `"mps-module-output"`) – registered when
    [`MpsExtension.makeModulesSeparately`](extension.md#mpsextension) is called; exposes the export closure of each
    module listed in a published [`MainBuild`](builds.md#mainbuild).

## Attributes

Public Gradle attribute constants in `com.specificlanguages.mps.MpsAttributes`:

```kotlin
object MpsAttributes {
    @JvmField val CONTENTS: Attribute<String> // "com.specificlanguages.mps.contents"
    const val CONTENTS_ARTIFACTS: String      // "artifacts"
    const val CONTENTS_BUILD_SOLUTIONS: String // "build-solutions"
}
```

Use `MpsAttributes` when creating custom configurations or artifact views that select variants of `apiElements`. Note
that `mpsLibraries` already requests `MpsAttributes.CONTENTS = MpsAttributes.CONTENTS_ARTIFACTS`, so selecting
`artifactDirectories` of Gradle project dependencies from `mpsLibraries` only needs
`componentFilter { it is ProjectComponentIdentifier }` (to exclude external library zips, which have no directory
variant) together with `ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE = DIRECTORY_TYPE`.

**Learn:** [Pinning MPS and the JetBrains Runtime](../learn/02-mps-and-jbr.md#pinning-mps-and-the-jetbrains-runtime),
[External libraries](../learn/04-dependencies.md#external-libraries),
[Embedded dependencies](../learn/04-dependencies.md#embedded-dependencies),
[Cross-project per-module variants](../learn/06-making-modules-separately.md#cross-project-per-module-variants).

## Software component

### `components["mps"]`

Ad-hoc `SoftwareComponent` exposing only the primary `apiElements` variant (the `zip` archive and `api` dependencies
mapped to Maven `compile` scope). Secondary variants (`artifactDirectories`, `buildSolutions`, `mpsModule_*`) are
skipped from publication.

```kotlin
publications {
    create<MavenPublication>("library") {
        from(components["mps"])
    }
}
```

**Learn:** [Packaging and publishing](../learn/07-publishing.md#packaging-and-publishing).

## Gradle properties

### `mps.makeModulesSeparately`

Boolean (`true` or `false`, case-insensitive, trimmed) controlling whether
[`MpsExtension.makeModulesSeparately`](extension.md#mpsextension) takes effect. Set `-Pmps.makeModulesSeparately=false`
on the command line to disable per-module make tasks and return the Gradle project to normal Ant mode—for example to
bootstrap missing `<descriptor>.deps.json` files with `./gradlew updateModuleDeps -Pmps.makeModulesSeparately=false` or
to run a clean Ant release build.

- **Default:** `true`.
- **Errors:** fails configuration if the value is neither `true` nor `false`.

### `com.specificlanguages.mps.maxParallelMpsTasks`

Positive integer (`>= 1`) capping concurrent tasks using [`MpsExtension.parallelismService`](extension.md#mpsextension)
across the entire Gradle build (further limited by Gradle's `--max-workers`). Set in root `gradle.properties`,
`~/.gradle/gradle.properties`, or via `-Pcom.specificlanguages.mps.maxParallelMpsTasks=<n>`.

- **Default:** `max(1, min(cpus / 4, (physicalMemory - 8 GiB) / 3 GiB))` (falls back to `1` if physical memory cannot be
  queried).
- **Errors:** fails configuration if the value is not a positive integer.

### `com.specificlanguages.mps-platform-cache.cacheRoot`

Directory where [mps-platform-cache](../../subprojects/mps-platform-cache/README.md) extracts MPS and JBR distributions.
Leading `~` expands to the user's home directory.

- **Default:** `build/mps-platform-cache` under the Gradle settings directory.

**Learn:** [Caching MPS and JBR distributions](../learn/02-mps-and-jbr.md#caching-mps-and-jbr-distributions),
[Limiting parallel MPS tasks](../learn/05-build-lifecycle.md#limiting-parallel-mps-tasks).
