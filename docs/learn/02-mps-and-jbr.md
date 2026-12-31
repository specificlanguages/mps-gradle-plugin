# 2. MPS and the JetBrains Runtime

## Repositories

Running MPS from Gradle requires artifacts that are not on Maven Central: the MPS distribution, the JetBrains Runtime
(JBR), and the `mps-build-backends` libraries (`launcher`, `project-loader`, and `execute-generators`).

Configure the itemis Nexus Maven repository (or an internal mirror of it) in two places:

- As a **plugin repository** in `settings.gradle.kts`, so Gradle can download the plugin's own dependency on `launcher`
  from [mps-build-backends](https://github.com/mbeddr/mps-build-backends) (used to configure JVM launch options per MPS
  version).
- As a **project repository** in `build.gradle.kts` alongside `mavenCentral()`, so Gradle can download MPS, the JBR,
  `project-loader` (which runs MPS inside the make worker), `execute-generators` (which runs `generateAntBuildScripts`
  by default), and their transitive dependencies.

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        maven("https://artifacts.itemis.cloud/repository/maven-mps")
        // Gradle Plugin Portal must be added explicitly when declaring custom plugin repositories
        gradlePluginPortal()
    }
}
```

```kotlin
// build.gradle.kts
plugins {
    id("com.specificlanguages.mps") version "3.0.0"
}

repositories {
    maven("https://artifacts.itemis.cloud/repository/maven-mps")
    mavenCentral()
}
```

## Pinning MPS and the JetBrains Runtime

Running MPS with whatever JVM runs Gradle causes subtle failures across developer machines and CI. The
[`com.specificlanguages.mps`](../reference/extension.md#comspecificlanguagesmps) plugin solves this by registering the
`mps` and `jbr` [configurations](../reference/configurations-and-properties.md#configurations) (the latter via
[jbr-toolchain](../../subprojects/jbr-toolchain/README.md)).

Declare one dependency in each configuration:

```kotlin
dependencies {
    mps("com.jetbrains:mps:2026.1")
    // Platform classifier is added automatically; marker artifacts such as com.jetbrains.mps:mps-jbr also work.
    jbr("com.jetbrains.jdk:jbr_jcef:21.0.6-b895.109")
}
```

Each configuration must resolve to a single artifact. The plugin downloads the generic MPS zip and the JBR archive for
the current OS and architecture, extracts both, and uses that JBR by default for MPS and
[`RunAnt`](../reference/tasks.md#runant) tasks.

<details>
<summary>Overriding MPS home, Java launcher, or Ant classpath</summary>

Override [`MpsExtension.mpsHome`](../reference/extension.md#mpsextension),
[`MpsExtension.javaLauncher`](../reference/extension.md#mpsextension), or
[`MpsExtension.antClasspath`](../reference/extension.md#mpsextension) inside `mps { ... }` when you obtain MPS, Java, or
Ant elsewhere (using `javaToolchains` requires applying the `jvm-toolchains` or `java-base` plugin). For `antClasspath`,
call `from(...)` to append extra Ant JARs (such as JaCoCo or `ant-junit`) to the default Ant JARs from MPS, or
`setFrom(...)` to replace them:

```kotlin
plugins {
    id("com.specificlanguages.mps") version "3.0.0"
    `jvm-toolchains`
}

val myCustomAntConfig = configurations.register("myCustomAntConfig")
// val extraAntConfig = configurations.register("extraAntConfig")

mps {
    mpsHome = file("/path/to/mps")
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
    // Replace MPS's Ant JARs entirely:
    antClasspath.setFrom(myCustomAntConfig)
    // Or append extra JARs to MPS's Ant JARs:
    // antClasspath.from(extraAntConfig)
}
```

See [`MpsExtension`](../reference/extension.md#mpsextension) for defaults.

</details>

## Caching MPS and JBR distributions

Extracting an MPS zip and a JBR archive on every clean build wastes time and disk space. The
[`com.specificlanguages.mps`](../reference/extension.md#comspecificlanguagesmps) plugin applies
[mps-platform-cache](../../subprojects/mps-platform-cache/README.md) to extract each distribution once in an atomic,
parallel-safe cache.

By default, the cache lives at `build/mps-platform-cache` under the Gradle settings directory (it does not follow a
custom root-project `buildDirectory`). This keeps extracted files inside your Gradle build directory while sharing them
across subprojects of that Gradle build.

To share extracted MPS and JBR distributions across unrelated Gradle builds on your machine, set
[`com.specificlanguages.mps-platform-cache.cacheRoot`](../reference/configurations-and-properties.md#comspecificlanguagesmps-platform-cachecacheroot)
in `~/.gradle/gradle.properties` (see
[Share MPS and JBR distributions across builds](../guides/share-mps-and-jbr-cache.md)).

**Next:** [3. MPS builds](03-mps-builds.md) connects your MPS build projects to Gradle tasks.
