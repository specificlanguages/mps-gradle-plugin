# Run a custom Ant target

Register a [`RunAnt`](../reference/tasks.md#runant) task to invoke targets of an arbitrary Ant file with the plugin's
MPS, JBR, Ant classpath, and path variable conventions.

**Assumes:**
[Path variables and build project macros](../learn/05-build-lifecycle.md#path-variables-and-build-project-macros),
[Running arbitrary Ant targets](../learn/05-build-lifecycle.md#running-arbitrary-ant-targets),
[Limiting parallel MPS tasks](../learn/05-build-lifecycle.md#limiting-parallel-mps-tasks).

## 1. Register a `RunAnt` task

Set `buildFile` and `targets` (plus any extra properties or artifacts directories):

```kotlin
import com.specificlanguages.mps.RunAnt

val myAntTask = tasks.register<RunAnt>("myAntTask") {
    buildFile = layout.projectDirectory.file("myBuild.xml")
    targets.set(listOf("myTarget"))

    pathProperties.put("custom_dir", layout.projectDirectory.dir("custom").asFile)
    valueProperties.put("build.number", provider { project.version.toString() })
    artifactsDirectories.from(layout.projectDirectory.dir("libs/my.library")) // passed as artifacts.my.library
}
```

When [`com.specificlanguages.mps`](../reference/extension.md#comspecificlanguagesmps) is applied,
[`RunAnt`](../reference/tasks.md#runant) inherits default `javaLauncher`, `classpath`, `pathProperties`, and
`valueProperties` automatically. If the custom Ant target starts an MPS JVM, also call
`usesService(mps.parallelismService)` so it shares the Gradle build's
[parallel MPS task limit](../learn/05-build-lifecycle.md#limiting-parallel-mps-tasks).

## 2. Run the task

```shell
./gradlew myAntTask
```

## Complete result

```kotlin
import com.specificlanguages.mps.RunAnt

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
}

val myAntTask = tasks.register<RunAnt>("myAntTask") {
    buildFile = layout.projectDirectory.file("myBuild.xml")
    targets.set(listOf("myTarget"))

    pathProperties.put("custom_dir", layout.projectDirectory.dir("custom").asFile)
    valueProperties.put("build.number", provider { project.version.toString() })
    artifactsDirectories.from(layout.projectDirectory.dir("libs/my.library"))
}
```
