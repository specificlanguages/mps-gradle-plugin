# mps-gradle-plugin

Gradle plugins for building, testing, packaging, and publishing [JetBrains MPS](https://www.jetbrains.com/mps/) projects
(language libraries and RCPs).

- **Documentation:** [docs/README.md](docs/README.md) ([Learn](docs/learn/01-why-mps-gradle-plugin.md) ·
  [Guides](docs/README.md#guides) · [Reference](docs/reference/extension.md))
- **Upgrading from 2.x?** See [Migrate from 2.x to 3.0](docs/guides/migrate-from-2-to-3.md).
- **Avoid duplicating MPS build definitions in Gradle:** Derive [`mps.builds`](docs/reference/extension.md#mpsextension)
  directly from your build solutions so changes in MPS stay in sync automatically (experimental) — see
  [Deriving MPS builds from build solutions](docs/learn/03-mps-builds.md#deriving-mps-builds-from-build-solutions)
  ([`MpsExtension.buildsFromBuildSolutions`](docs/reference/extension.md#mpsextension)).
- **Speed up slow incremental and CI builds:** Replace the monolithic Ant generate step with parallel, cacheable
  per-module make tasks so unchanged modules are skipped (experimental) — see
  [Make modules separately](docs/guides/make-modules-separately.md).

## Quick start

Build, test, and package an MPS project from a Gradle project with
[`com.specificlanguages.mps`](docs/reference/extension.md#comspecificlanguagesmps).

### 1. Configure plugin and project repositories

Add the itemis Nexus repository in `settings.gradle.kts` (see
[Repositories](docs/learn/02-mps-and-jbr.md#repositories)):

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        maven("https://artifacts.itemis.cloud/repository/maven-mps")
        gradlePluginPortal()
    }
}
```

### 2. Apply the plugin and declare MPS, JBR, dependencies, and builds

Configure MPS, JBR, [external libraries](docs/learn/04-dependencies.md#external-libraries), and
[MPS builds](docs/learn/03-mps-builds.md#declaring-mps-builds) in `build.gradle.kts` via
[`MpsExtension`](docs/reference/extension.md#mpsextension):

```kotlin
// build.gradle.kts
import com.specificlanguages.mps.MainBuild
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
    testImplementation("org.mpsqa:all-in-one:2026.1.+")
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
}
```

### 3. Run the build

```shell
# Download external libraries and bundled dependencies for opening in MPS
./gradlew setup

# Generate Ant build scripts, build, package, and run tests
./gradlew build
```

Next: read [Learn](docs/learn/01-why-mps-gradle-plugin.md) for the full mental model, or try
[Make modules separately (experimental)](docs/guides/make-modules-separately.md) and
[Publish an MPS library](docs/guides/publish-an-mps-library.md).

## Subprojects

| Subproject                                                     | Description                                                                                                                                                   |
| -------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| [mps-gradle-plugin](subprojects/mps-gradle-plugin)             | Build, test, package, and publish MPS projects (libraries and RCPs). See [docs/](docs/README.md) and [CHANGELOG](subprojects/mps-gradle-plugin/CHANGELOG.md). |
| [jbr-toolchain](subprojects/jbr-toolchain)                     | Download a specific JetBrains Runtime (JBR) version and expose it as a JVM toolchain.                                                                         |
| [mps-platform-cache](subprojects/mps-platform-cache)           | Extract MPS and JBR distributions into a shared cache directory. Used internally by the other plugins.                                                        |
| [artifact-transforms](subprojects/artifact-transforms)         | **Deprecated**, superseded by mps-platform-cache.                                                                                                             |
| [mps-product-info-parser](subprojects/mps-product-info-parser) | Determine the class path and boot class path JVM arguments of an MPS installation. Bundled into mps-gradle-plugin.                                            |
| [mps-project-model](subprojects/mps-project-model)             | Inspect MPS projects, parse build solutions from XML, and extract/read/write `<descriptor>.deps.json` files. Bundled into mps-gradle-plugin.                  |

Each plugin is versioned and released independently; see its own README for usage and its changelog for release history.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for commit message conventions and versioning, [GLOSSARY.md](GLOSSARY.md) for
domain terminology, and [RELEASING.md](RELEASING.md) for the release process.

## License

[Apache License 2.0](LICENSE)
