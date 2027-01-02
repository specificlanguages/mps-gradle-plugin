# 7. Publishing

## Prerequisites for MPS build projects

If a production MPS build project wraps its plugins in a zip inside its own layout, consumers receive a nested zip and
dependent Gradle projects cannot read its artifacts directory directly.

Place plugins or modules directly in the top-level layout of production MPS build projects:

```text
default layout:
module com.mbeddr.mpsutil.common
module com.mbeddr.mpsutil.common.build
```

Or with plugin auto-packaging:

```text
default layout:
plugin com.mbeddr.mpsutil.common [auto packaging] <empty>
```

The `zip` task creates the published archive from the top-level artifacts directories of your published MPS builds.

## Packaging and publishing

Publishing an MPS library requires both the packaged zip of all published MPS builds and Maven/Gradle metadata listing
its `api` dependencies (while omitting `testImplementation` and `embedded` dependencies).

The [`com.specificlanguages.mps`](../reference/extension.md#comspecificlanguagesmps) plugin registers the `zip` task and
the [`components["mps"]`](../reference/configurations-and-properties.md#componentsmps) software component. Pass
[`components["mps"]`](../reference/configurations-and-properties.md#componentsmps) to a `MavenPublication`:

```kotlin
plugins {
    id("com.specificlanguages.mps") version "3.0.0"
    `maven-publish`
}

publishing {
    publications {
        create<MavenPublication>("library") {
            from(components["mps"])
        }
    }
}
```

The `zip` task packages the artifacts directory of every [`MainBuild`](../reference/builds.md#mainbuild) whose
`published` property is `true` (the default), preserving each artifacts directory name as a top-level directory inside
the zip. Set `published = false` on sandbox or internal MPS builds to exclude them from `zip` and downstream Gradle
project dependencies while still building them in `assemble`.

## Consuming from a Gradle project without the plugin

Published consumers resolving from a Maven repository get the zip automatically, but a Gradle project in the same Gradle
build that does **not** apply [`com.specificlanguages.mps`](../reference/extension.md#comspecificlanguagesmps) fails
variant selection unless its configuration requests both `com.specificlanguages.mps.contents = "artifacts"` and
`ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE = ArtifactTypeDefinition.ZIP_TYPE`.

This happens because `apiElements` exposes both the primary `zip` artifact and secondary variants
(`artifactDirectories`, `buildSolutions`, and per-module variants). The
[`MpsAttributes.CONTENTS`](../reference/configurations-and-properties.md#attributes) attribute
(`com.specificlanguages.mps.contents`) separates `artifacts` (`MpsAttributes.CONTENTS_ARTIFACTS`) from `build-solutions`
(`MpsAttributes.CONTENTS_BUILD_SOLUTIONS`) and `module-outputs`, while the `zip` and `artifactDirectories` variants both
carry `com.specificlanguages.mps.contents = "artifacts"` and differ by **artifact type** (`zip` vs `directory`).
Selecting by attributes works regardless of whether the producer's `zip` task customizes `archiveBaseName` (unlike
`artifact { type = "zip" }`, which matches the artifact name against the producer's Gradle project name) and in both
default and `-Pmps.makeModulesSeparately=false` modes:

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

**Next:** [8. Integrating with the mbeddr Gradle plugin](08-mbeddr-integration.md) explains how
[`com.specificlanguages.mps`](../reference/extension.md#comspecificlanguagesmps) shares its defaults with
`de.itemis.mps.gradle.common` tasks.
