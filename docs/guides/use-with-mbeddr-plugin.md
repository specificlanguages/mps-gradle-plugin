# Use alongside the mbeddr Gradle plugin

Apply `de.itemis.mps.gradle.common` together with
[`com.specificlanguages.mps`](../reference/extension.md#comspecificlanguagesmps) so mbeddr tasks inherit `mpsHome`,
`javaLauncher`, plugin roots, path variables, and the shared MPS task parallelism limit automatically.

**Assumes:**
[Integrating with the mbeddr Gradle plugin](../learn/08-mbeddr-integration.md#integrating-with-the-mbeddr-gradle-plugin).

## 1. Apply both plugins

```kotlin
plugins {
    id("com.specificlanguages.mps") version "3.0.0"
    id("de.itemis.mps.gradle.common") version "<mbeddr-plugin-version>"
}
```

## 2. Register mbeddr tasks without repeating MPS settings

Supported mbeddr tasks inherit MPS defaults automatically (see
[Integrating with the mbeddr Gradle plugin](../learn/08-mbeddr-integration.md#integrating-with-the-mbeddr-gradle-plugin)
for the configured tasks and properties):

```kotlin
import de.itemis.mps.gradle.tasks.MpsCheck

tasks.register<MpsCheck>("checkModels") {
    projectLocation = layout.projectDirectory.dir("code")
}
```

## Complete result

```kotlin
import de.itemis.mps.gradle.tasks.MpsCheck

plugins {
    id("com.specificlanguages.mps") version "3.0.0"
    id("de.itemis.mps.gradle.common") version "<mbeddr-plugin-version>"
}

repositories {
    maven("https://artifacts.itemis.cloud/repository/maven-mps")
    mavenCentral()
}

dependencies {
    mps("com.jetbrains:mps:2026.1")
    jbr("com.jetbrains.mps:mps-jbr:2026.1")
}

mps {
    pathVariables.put("my_root", layout.projectDirectory.dir("extra").asFile)
}

tasks.register<MpsCheck>("checkModels") {
    projectLocation = layout.projectDirectory.dir("code")
}
```
