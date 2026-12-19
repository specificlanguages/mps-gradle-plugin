# Publish an MPS library

Package your published [`MainBuild`](../reference/builds.md#mainbuild) entries into a zip and publish it with Maven
metadata via `maven-publish`.

**Assumes:** [Prerequisites for MPS build projects](../learn/07-publishing.md#prerequisites-for-mps-build-projects),
[Packaging and publishing](../learn/07-publishing.md#packaging-and-publishing).

## 1. Apply `maven-publish` alongside `com.specificlanguages.mps`

```kotlin
plugins {
    id("com.specificlanguages.mps") version "3.0.0"
    `maven-publish`
}

group = "com.example"
version = "1.0.0"
```

## 2. Exclude non-published builds (if any)

Mark internal or sandbox [`MainBuild`](../reference/builds.md#mainbuild) entries with `published = false`:

```kotlin
import com.specificlanguages.mps.MainBuild

mps {
    builds {
        named<MainBuild>("sandboxes") {
            published = false
        }
    }
}
```

## 3. Declare the Maven publication from `components["mps"]`

```kotlin
publishing {
    publications {
        create<MavenPublication>("library") {
            from(components["mps"])
        }
    }
    repositories {
        maven {
            name = "myRepo"
            url = uri("https://maven.example.com/releases")
        }
    }
}
```

Publish locally to test or to your configured repository:

```shell
./gradlew publishToMavenLocal
./gradlew publish
```

## Complete result

```kotlin
import com.specificlanguages.mps.MainBuild

plugins {
    id("com.specificlanguages.mps") version "3.0.0"
    `maven-publish`
}

group = "com.example"
version = "1.0.0"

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
        create<MainBuild>("languages") {
            artifactsDirectory = layout.buildDirectory.dir("artifacts/com.example.languages")
            buildSolutionDescriptor = layout.projectDirectory.file("solutions/com.example.build/com.example.build.msd")
            antBuildScript = layout.projectDirectory.file("build.xml")
        }
        create<MainBuild>("sandboxes") {
            published = false
            artifactsDirectory = layout.buildDirectory.dir("artifacts/com.example.sandboxes")
            buildSolutionDescriptor =
                layout.projectDirectory.file("solutions/com.example.sandboxes.build/com.example.sandboxes.build.msd")
            antBuildScript = layout.projectDirectory.file("build-sandboxes.xml")
        }
    }
}

publishing {
    publications {
        create<MavenPublication>("library") {
            from(components["mps"])
        }
    }
}
```
