# Make modules separately (experimental)

Speed up incremental and CI builds by replacing the monolithic Ant generate step with parallel, cacheable per-module
make tasks. Works with both manually declared and derived MPS builds, with support for extra output directories, worker
tuning, and a Gradle property toggle to fall back to Ant (for example during release builds).

**Assumes:** [Declaring MPS builds](../learn/03-mps-builds.md#declaring-mps-builds),
[Deriving MPS builds from build solutions](../learn/03-mps-builds.md#deriving-mps-builds-from-build-solutions),
[Limiting parallel MPS tasks](../learn/05-build-lifecycle.md#limiting-parallel-mps-tasks),
[Making modules separately](../learn/06-making-modules-separately.md#why-make-modules-separately),
[Checked-in module dependency files](../learn/06-making-modules-separately.md#checked-in-module-dependency-files-depsjson),
[Build caching and relocatability](../learn/06-making-modules-separately.md#build-caching-and-relocatability),
[Extra output directories](../learn/06-making-modules-separately.md#extra-output-directories),
[Parallel make workers](../learn/06-making-modules-separately.md#parallel-make-workers),
[Falling back to an Ant-based build](../learn/06-making-modules-separately.md#falling-back-to-an-ant-based-build).

## 1. Generate and check in `.deps.json` files

Before switching `build.gradle.kts` to [`MpsExtension.buildsFromBuildSolutions`](../reference/extension.md#mpsextension)
or [`MpsExtension.makeModulesSeparately`](../reference/extension.md#mpsextension), generate sibling
`<descriptor>.deps.json` files next to every module descriptor and check them into Git:

```shell
./gradlew updateModuleDeps
```

If a Gradle project holds multiple MPS projects that are not all referenced by
[`mps.builds`](../reference/extension.md#mpsextension), configure
[`ExtractModuleDeps.mpsProjectDirectories`](../reference/tasks.md#extractmoduledeps) on
[`ExtractModuleDeps`](../reference/tasks.md#extractmoduledeps) tasks before running `updateModuleDeps`.

Add `./gradlew checkModuleDeps` to CI so out-of-date `.deps.json` files are caught automatically.

## 2. Opt in to making modules separately (with an Ant fallback switch)

Configure any extra output directories in [`MpsExtension.caching`](../reference/extension.md#mpsextension), then call
[`MpsExtension.makeModulesSeparately`](../reference/extension.md#mpsextension) after all entries in
[`mps.builds`](../reference/extension.md#mpsextension) (including `published` overrides and `pathVariables`) are
configured. Guard the call with a Gradle property so CI or release builds can fall back to the Ant generate step:

```kotlin
mps {
    caching {
        extraOutputs {
            language("2374bc90-7e37-41f1-a9c4-c2e35194c36a(com.mbeddr.doc)") { directory("doc_gen") }
        }
    }

    val makeSeparately = providers.gradleProperty("makeModulesSeparately").map(String::toBoolean).getOrElse(true)
    if (makeSeparately) {
        makeModulesSeparately()
    }
}
```

Omit the [`caching`](../reference/extension.md#cachingoptions) block if no custom make facets write outside standard
module descriptor output directories. In a shared convention plugin where subprojects declare MPS builds, override
`published = false`, set `pathVariables`, or add subproject-specific `mps.caching { ... }` rules afterwards, wrap the
opt-in call in `afterEvaluate { mps.makeModulesSeparately() }` inside the convention plugin (or let each subproject call
`mps.makeModulesSeparately()` at the end).

## 3. Configure worker heap and parallelism (optional)

Adjust the worker JVM heap on [`MakeTask`](../reference/tasks.md#maketask) so all make tasks share the same worker pool:

```kotlin
import com.specificlanguages.mps.MakeTask

tasks.withType<MakeTask>().configureEach {
    maxHeapSize = "4g"
}
```

To override the automatic MPS task concurrency cap, pass or set
[`com.specificlanguages.mps.maxParallelMpsTasks`](../reference/configurations-and-properties.md#comspecificlanguagesmpsmaxparallelmpstasks):

```shell
./gradlew assemble -Pcom.specificlanguages.mps.maxParallelMpsTasks=2
```

## 4. Run with per-module make tasks or fall back to Ant

Run with cached per-module make tasks (enable Gradle's build cache with `--build-cache` or `org.gradle.caching=true` in
`gradle.properties`):

```shell
./gradlew build --build-cache
```

Fall back to the Ant generate step and uncached `execute-generators` `generateBuildScripts` (for example, when cutting a
clean release):

```shell
./gradlew clean build --no-build-cache -PmakeModulesSeparately=false
```

## Complete result

<details>
<summary>Full build.gradle.kts snippet</summary>

```kotlin
import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MakeTask
import com.specificlanguages.mps.TestBuild

plugins {
    id("com.specificlanguages.mps") version "3.0.0"
}

repositories {
    maven("https://artifacts.itemis.cloud/repository/maven-mps")
    mavenCentral()
}

dependencies {
    mps("com.jetbrains:mps:2026.1")
    jbr("com.jetbrains.mps:mps-jbr:2026.1")
    api("de.itemis.mps:extensions:2026.1.+")
}

mps {
    builds {
        val languages = create<MainBuild>("languages") {
            artifactsDirectory = layout.buildDirectory.dir("artifacts/my.languages")
            buildSolutionDescriptor = layout.projectDirectory.file("solutions/my.library.build/my.library.build.msd")
            antBuildScript = layout.projectDirectory.file("build.xml")
        }

        create<TestBuild>("tests") {
            dependsOn(languages)
            artifactsDirectory = layout.buildDirectory.dir("artifacts/my.tests")
            buildSolutionDescriptor = layout.projectDirectory.file("solutions/my.tests.build/my.tests.build.msd")
            antBuildScript = layout.projectDirectory.file("build-tests.xml")
        }
    }

    caching {
        extraOutputs {
            language("2374bc90-7e37-41f1-a9c4-c2e35194c36a(com.mbeddr.doc)") { directory("doc_gen") }
        }
    }

    val makeSeparately = providers.gradleProperty("makeModulesSeparately").map(String::toBoolean).getOrElse(true)
    if (makeSeparately) {
        makeModulesSeparately()
    }
}

tasks.withType<MakeTask>().configureEach {
    maxHeapSize = "4g"
}
```

</details>
