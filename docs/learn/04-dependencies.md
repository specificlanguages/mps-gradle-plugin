# 4. Dependencies

## Modules in MPS

MPS dependencies behave differently from plain Java dependencies because the same MPS module can exist on disk as
editable sources or as a compiled jar depending on how it is loaded. Understanding how MPS classifies modules makes
external libraries, Gradle project dependencies, and make tasks predictable.

MPS knows a module only when it is in the repository (the set of modules loaded into a running MPS instance). Each
module has a module ID (a UUID, or `~` followed by a name for a foreign module ID).

How a module enters the repository determines its form and role:

- A source module has its descriptor (`.mpl`, `.msd`, or `.devkit`) and models on disk. When MPS generates a source
  module, it writes generated files into the module's output root (`source_gen` by default, or `generator/source_gen`
  for a nested generator).
- A packaged module is a compiled jar with a module descriptor, found inside the MPS distribution, an external library,
  or an artifacts directory. An artifact root is any directory the make worker scans recursively for packaged modules.
- A listed module is a module listed by an MPS build project of a Gradle project. An own module is a listed module or a
  build solution of that Gradle project.
- An external module is any module referenced by an own module that is not an own module of the same Gradle project (it
  comes from another Gradle project, an external library, or MPS itself).

## External libraries

An MPS project often depends on published MPS language libraries such as MPS-extensions or MPS-QA. Managing their zips
by hand and keeping Ant build script locations in sync breaks down quickly.

Declare published external libraries in the `api` and `testImplementation`
[configurations](../reference/configurations-and-properties.md#configurations):

```kotlin
dependencies {
    api("de.itemis.mps:extensions:2026.1.+")
    testImplementation("org.mpsqa:all-in-one:2026.1.+")
}
```

- `api` declares production external libraries. They are extracted locally and published as `compile`-scope dependencies
  in your Maven POM and Gradle module metadata.
- `testImplementation` declares test-only external libraries. They are extracted locally and omitted from published
  metadata.

There is no `implementation` configuration. MPS cannot hide implementation dependencies from downstream consumers: to
generate and compile a consumer, MPS loads every module that its modules depend on, directly or indirectly.

By default, `resolveMpsLibraries` extracts external libraries into `build/dependencies`, and
[`MpsExtension.externalLibraryDirectories`](../reference/extension.md#mpsextension) defaults to that directory. At
design time, point a project library entry in `.mps/libraries.xml` at that directory so MPS loads the extracted packaged
modules.

Because `resolveMpsLibraries` is a standard Gradle `Sync` task, a single-project Gradle build can move its destination
or filter archive entries directly:

```kotlin
tasks.named<Sync>("resolveMpsLibraries") {
    into(layout.buildDirectory.dir("project-libraries"))
    exclude("some.unwanted.plugin/**")
}
```

In a multi-project Gradle build where many Gradle projects share the same external libraries (or need a shared
externally-managed extraction with custom filtering), override
[`MpsExtension.externalLibraryDirectories`](../reference/extension.md#mpsextension) to point at the shared directory
(for example via a consumable configuration or task output from a dedicated subproject):

```kotlin
mps.externalLibraryDirectories.setFrom(sharedExternalLibraries)
```

Replacing `externalLibraryDirectories` with `setFrom(...)` bypasses `resolveMpsLibraries` (so it neither runs nor wipes
the shared directory), preserves producer task dependencies for `setup`, Ant tasks, make tasks, and module dependency
extraction, and still allows the Gradle project to declare `api(...)` dependencies for Maven publication. To keep
`resolveMpsLibraries` and add an extra directory alongside it, call `from(...)` instead of `setFrom(...)`.

At build time, Ant build scripts find extracted external libraries automatically without manual path variables or
hardcoded build-model locations. On MPS 2026.1 and later
([MPS-39543](https://youtrack.jetbrains.com/issue/MPS-39543/Build-language-allow-transitive-dependencies)), MPS build
projects can also omit MPS build project dependencies that they only reach transitively.

## Bundled dependencies

MPS stub solutions often wrap plain Java JARs (or external executables and resources) that must live inside a specific
directory in the source tree. Committing binary JARs into Git bloats history and complicates upgrades.

Declare bundled dependencies in [`MpsExtension.bundledDependencies`](../reference/extension.md#mpsextension) (each entry
is a [`BundledDependency`](../reference/builds.md#bundleddependency)):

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

Each entry requires a unique `destinationDir`. The plugin registers a `resolve<Name>` task (for example
`resolveCommonsLang`) that downloads external module files into `destinationDir` with version numbers stripped, so
upgrading a version does not require editing stub model paths. `BundledDependency` implements Gradle's `Dependencies`
mixin, so you can also declare a Gradle project dependency with `dependency(project(":helper"))` (whose artifact
filenames are kept as-is); when targeting a multi-variant Gradle project, select the desired variant on `configuration`
(see Gradle's
[variant-aware dependency management documentation](https://docs.gradle.org/current/userguide/variant_model.html)).

## Gradle project dependencies

Publishing every upstream change to Maven just to test it in a downstream MPS project slows local development to a
crawl. Multi-project Gradle builds split large MPS codebases into several Gradle projects that depend on one another:

```kotlin
dependencies {
    api(project(":platform"))
}
```

A Gradle project dependency behaves differently from an external library so developers can edit both Gradle projects
together at design time without building jars first:

- **Design time:** Gradle project dependencies are not built or extracted into `build/dependencies`. Add their source
  directories as project library entries in `.mps/libraries.xml` so MPS opens their source modules directly. Transitive
  external libraries and upstream bundled dependencies are still prepared automatically.
- **Build time:** Ant tasks depend on assembling the published [`MainBuild`](../reference/builds.md#mainbuild) entries
  of Gradle project dependencies and read their artifacts directories directly without a zip/unzip round-trip.

## Embedded dependencies

An all-in-one distribution Gradle project sometimes packages the modules of another Gradle project or external library
inside its own published zip. Declaring that dependency in `api` would make consumers download both the all-in-one zip
and the separate upstream library, causing duplicate modules in the repository.

Declare embedded dependencies in the `embedded`
[configuration](../reference/configurations-and-properties.md#configurations):

```kotlin
dependencies {
    embedded(project(":core-languages"))
}
```

Embedded dependencies are available when building and testing the Gradle project, just like `api` dependencies, but
neither they nor their transitive dependencies are published as dependencies of this Gradle project. If consumers still
need a transitive dependency of an embedded dependency, declare it explicitly in `api`.

**Next:** [5. The build lifecycle](05-build-lifecycle.md) walks through the tasks that prepare, generate, assemble, and
test your MPS builds.
