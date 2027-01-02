# Migrate from 2.x to 3.0

Update a Gradle build from `mps-gradle-plugin` 2.x to 3.0.0.

**Assumes:** [MPS builds](../learn/03-mps-builds.md#declaring-mps-builds),
[Dependencies](../learn/04-dependencies.md#gradle-project-dependencies),
[Bundled dependencies](../learn/04-dependencies.md#bundled-dependencies),
[The build lifecycle](../learn/05-build-lifecycle.md#generating-ant-build-scripts),
[Path variables and build project macros](../learn/05-build-lifecycle.md#path-variables-and-build-project-macros),
[Caching MPS and JBR distributions](../learn/02-mps-and-jbr.md#caching-mps-and-jbr-distributions),
[Packaging and publishing](../learn/07-publishing.md#packaging-and-publishing),
[Publishing](../learn/07-publishing.md#consuming-from-a-gradle-project-without-the-plugin).

## 1. Bump the plugin version

Update the plugin version in `build.gradle.kts` (requires Gradle 9.x):

```kotlin
plugins {
    id("com.specificlanguages.mps") version "3.0.0"
}
```

## 2. Unify configuration under `mps { ... }`

Replace the three top-level extensions (`mpsDefaults`, `mpsBuilds`, and `bundledDependencies`) with the single
[`MpsExtension`](../reference/extension.md#mpsextension) (`mps`), move any `mpsLibrariesDirectory` customization to
`resolveMpsLibraries` (or `mps.externalLibraryDirectories`), and rename `buildFile` and `buildArtifactsDirectory`.

Before (2.x):

```kotlin
mpsDefaults {
    mpsLibrariesDirectory = layout.buildDirectory.dir("project-libraries")
    pathVariables.put("my_root", layout.projectDirectory.dir("extra").asFile)
}

mpsBuilds {
    val languages = create<MainBuild>("languages") {
        buildArtifactsDirectory = layout.buildDirectory.dir("artifacts/my.languages")
        buildSolutionDescriptor = layout.projectDirectory.file("solutions/my.library.build/my.library.build.msd")
        buildFile = layout.buildDirectory.file("generated/build-main.xml")
    }

    create<TestBuild>("tests") {
        dependsOn(languages)
        buildArtifactsDirectory = layout.buildDirectory.dir("artifacts/my.tests")
        buildSolutionDescriptor = layout.projectDirectory.file("solutions/my.tests.build/my.tests.build.msd")
        buildFile = layout.buildDirectory.file("generated/build-tests.xml")
    }
}

bundledDependencies {
    create("commonsLang") {
        destinationDir = layout.projectDirectory.dir("solutions/commons.lang/lib")
        dependency("org.apache.commons:commons-lang3:3.19.0")
    }
}
```

After (3.0):

```kotlin
import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.TestBuild

tasks.named<Sync>("resolveMpsLibraries") {
    into(layout.buildDirectory.dir("project-libraries"))
}

mps {
    pathVariables.put("my_root", layout.projectDirectory.dir("extra").asFile)

    builds {
        val languages = create<MainBuild>("languages") {
            artifactsDirectory = layout.buildDirectory.dir("artifacts/my.languages")
            buildSolutionDescriptor = layout.projectDirectory.file("solutions/my.library.build/my.library.build.msd")
            antBuildScript = layout.buildDirectory.file("generated/build-main.xml")
        }

        create<TestBuild>("tests") {
            dependsOn(languages)
            artifactsDirectory = layout.buildDirectory.dir("artifacts/my.tests")
            buildSolutionDescriptor = layout.projectDirectory.file("solutions/my.tests.build/my.tests.build.msd")
            antBuildScript = layout.buildDirectory.file("generated/build-tests.xml")
        }
    }

    bundledDependencies {
        create("commonsLang") {
            destinationDir = layout.projectDirectory.dir("solutions/commons.lang/lib")
            dependency("org.apache.commons:commons-lang3:3.19.0")
        }
    }
}
```

## 3. Update `generateTask` and `generateBuildScripts` customizations

- [`MpsBuild.generateTask`](../reference/builds.md#mpsbuild) is now `TaskProvider<Task>` (lifecycle task). If you
  configured [`RunAnt`](../reference/tasks.md#runant) properties on `generateTask`, configure `antGenerate<Name>` or
  `tasks.withType<RunAnt>()` instead:

```kotlin
import com.specificlanguages.mps.RunAnt

tasks.named<RunAnt>("antGenerateLanguages") {
    jvmArguments.add("-Xmx4g")
}
```

- `GenerateBuildScripts` is removed, and `generateBuildScripts` is renamed to the `generateAntBuildScripts` lifecycle
  task (`Task`), delegating to `makeBuildSolutionsUsingBackend` by default or `makeBuildSolutionsUsingWorker` (type
  [`MakeTask`](../reference/tasks.md#maketask)) when
  [`mps.makeModulesSeparately()`](../reference/extension.md#mpsextension) is enabled. Update CLI invocations and task
  references from `generateBuildScripts` to `generateAntBuildScripts`, and move any `GenerateBuildScripts.environment`
  customization to [`mps.environment`](../reference/extension.md#mpsextension) and heap-size customization to
  [`mps.maxHeapSize`](../reference/extension.md#mpsextension) (see
  [Generating Ant build scripts](../learn/05-build-lifecycle.md#generating-ant-build-scripts)):

```kotlin
mps {
    maxHeapSize = "4g"
}
```

- `assemble` (and therefore `build`) now builds every [`MainBuild`](../reference/builds.md#mainbuild) — including
  unpublished ones (`published = false`) — and no longer runs `zip`. Update CI scripts that expected
  `./gradlew assemble` or `./gradlew build` to produce the distribution archive to run `./gradlew zip` (or
  `./gradlew publish`) instead.
- [`RunAnt`](../reference/tasks.md#runant) now passes `pathProperties` and `valueProperties` via `-propertyfile` instead
  of `-D` options (same Ant precedence, shorter command lines).

## 4. Check multi-project setups and non-plugin consumers

- Add project library entries in `.mps/libraries.xml` pointing to the source directories of Gradle project dependencies,
  because `setup` no longer builds or extracts them into `build/dependencies` (see
  [Gradle project dependencies](../learn/04-dependencies.md#gradle-project-dependencies)).
- Remove hardcoded `artifacts.<name>` path variables for external libraries or Gradle project dependencies unless you
  intentionally override their locations.
- The plugin no longer configures Gradle's legacy `default` configuration. If a Gradle project in the same Gradle build
  does **not** apply [`com.specificlanguages.mps`](../reference/extension.md#comspecificlanguagesmps) and depends on one
  that does, select the `zip` variant via attributes on the configuration (rather than `configuration = "default"` or
  `artifact { type = "zip" }`, which breaks when the producer's `zip` task customizes `archiveBaseName`):

```kotlin
import org.gradle.api.artifacts.type.ArtifactTypeDefinition

val mpsContents = Attribute.of("com.specificlanguages.mps.contents", String::class.java)

val myConfig = configurations.register("myConfig") {
    isCanBeConsumed = false
    attributes {
        attribute(mpsContents, "artifacts")
        attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.ZIP_TYPE)
    }
}

dependencies {
    myConfig(project(":my-mps-library"))
}
```

- If your root Gradle project customizes `layout.buildDirectory` and you relied on the MPS/JBR platform cache following
  it, set
  [`com.specificlanguages.mps-platform-cache.cacheRoot`](../reference/configurations-and-properties.md#comspecificlanguagesmps-platform-cachecacheroot)
  explicitly.

## 5. Complete migration checklist

| 2.x                                                          | 3.0                                                                                                                                |
| ------------------------------------------------------------ | ---------------------------------------------------------------------------------------------------------------------------------- |
| `mpsDefaults { ... }` (`MpsDefaultsExtension`)               | `mps { ... }` ([`MpsExtension`][ext])                                                                                              |
| `mpsDefaults.mpsLibrariesDirectory`                          | `resolveMpsLibraries` `into(...)` or [`mps.externalLibraryDirectories`][ext]                                                       |
| `mpsBuilds { ... }`                                          | `mps { builds { ... } }`                                                                                                           |
| `bundledDependencies { ... }`                                | `mps { bundledDependencies { ... } }`                                                                                              |
| `MpsBuild.buildFile`                                         | [`MpsBuild.antBuildScript`][build]                                                                                                 |
| `MpsBuild.buildArtifactsDirectory`                           | [`MpsBuild.artifactsDirectory`][build]                                                                                             |
| [`MpsBuild.generateTask`][build] ([`RunAnt`][ant])           | `generate<Name>` (`Task`) + `antGenerate<Name>` ([`RunAnt`][ant])                                                                  |
| `generateBuildScripts` (`GenerateBuildScripts`)              | `generateAntBuildScripts` (`Task`); `environment` and `maxHeapSize` on [`mps`][ext]                                                |
| `setup` built and extracted Gradle project dependencies      | Add project library entries to upstream sources                                                                                    |
| `assemble` ran `zip`, skipped `published = false`            | `assemble` builds all [`MainBuild`][main]s; run `zip` or `publish` to package                                                      |
| Non-plugin Gradle project dependency resolved zip implicitly | Request `com.specificlanguages.mps.contents = "artifacts"` and `artifactType = "zip"` attributes (`default` configuration removed) |
| [`RunAnt`][ant] passed properties via `-D`                   | Passes properties via `-propertyfile`                                                                                              |

[ext]: ../reference/extension.md#mpsextension
[build]: ../reference/builds.md#mpsbuild
[main]: ../reference/builds.md#mainbuild
[ant]: ../reference/tasks.md#runant

After migrating, you can optionally adopt [Make modules separately (experimental)](make-modules-separately.md).
