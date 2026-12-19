# Bundle external JARs into stub solutions

Download external Java libraries into a directory inside your source tree with version numbers stripped so MPS stub
solutions can reference stable filenames.

**Assumes:** [Bundled dependencies](../learn/04-dependencies.md#bundled-dependencies).

## 1. Declare an entry in `mps.bundledDependencies`

Add a [`BundledDependency`](../reference/builds.md#bundleddependency) inside
[`MpsExtension.bundledDependencies`](../reference/extension.md#mpsextension):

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

## 2. Sync the JARs into the source tree

Run `setup` (or the individual `resolve<Name>` task):

```shell
./gradlew resolveCommonsLang
```

Gradle places `commons-lang3.jar` (without the version number) in `solutions/commons.lang/lib`. Add that directory to
`.gitignore` so downloaded JARs stay out of version control.

## Complete result

```kotlin
plugins {
    id("com.specificlanguages.mps") version "3.0.0"
}

repositories {
    maven("https://artifacts.itemis.cloud/repository/maven-mps")
    mavenCentral()
}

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
