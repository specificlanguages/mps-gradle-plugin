# 3. MPS builds

## Declaring MPS builds

MPS stores build configuration inside MPS build projects in build solutions, which MPS generates into Ant build scripts.
Gradle needs to know which MPS builds exist in a Gradle project so it can create tasks to generate, assemble, and test
them.

Add one entry per MPS build project to [`MpsExtension.builds`](../reference/extension.md#mpsextension):

- [`MainBuild`](../reference/builds.md#mainbuild) for production MPS builds (languages, solutions, sandboxes).
- [`TestBuild`](../reference/builds.md#testbuild) for test MPS builds that run tests with Ant `check`.

```kotlin
import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.TestBuild

mps {
    builds {
        val languages = create<MainBuild>("languages") {
            mpsProjectDirectory = layout.projectDirectory.dir("code")
            artifactsDirectory = layout.buildDirectory.dir("artifacts/my.languages")
            buildSolutionDescriptor = layout.projectDirectory.file("code/solutions/my.library.build/my.library.build.msd")
            antBuildScript = layout.buildDirectory.file("generated/build-main.xml")
        }

        create<TestBuild>("tests") {
            dependsOn(languages)
            mpsProjectDirectory = layout.projectDirectory.dir("code")
            artifactsDirectory = layout.buildDirectory.dir("artifacts/my.tests")
            buildSolutionDescriptor = layout.projectDirectory.file("code/solutions/my.tests.build/my.tests.build.msd")
            antBuildScript = layout.buildDirectory.file("generated/build-tests.xml")
        }
    }
}
```

See [`MpsBuild`](../reference/builds.md#mpsbuild) for every property and default, including the rule that the
`artifactsDirectory` directory name must match `BuildProject.name`, and [`MainBuild`](../reference/builds.md#mainbuild)
for the `published` flag.

<details>
<summary>Customizing the Gradle tasks of an MPS build</summary>

Each [`MpsBuild`](../reference/builds.md#mpsbuild) exposes [`MpsBuild.generateTask`](../reference/builds.md#mpsbuild),
[`MainBuild.assembleTask`](../reference/builds.md#mainbuild), and
[`TestBuild.assembleAndCheckTask`](../reference/builds.md#testbuild). Configure them directly inside the build block:

```kotlin
mps {
    builds {
        named<MainBuild>("languages") {
            assembleTask.configure {
                jvmArguments.add("-Xmx4g")
            }
        }
    }
}
```

</details>

## Dependencies between MPS builds

When one MPS build project in a Gradle project depends on another (for example, `tests` depending on `languages`),
Gradle must assemble the upstream MPS build before running the downstream Ant build script.

Declare MPS build project dependencies between MPS builds of the same Gradle project with
[`MpsBuild.dependsOn`](../reference/builds.md#mpsbuild):

```kotlin
create<TestBuild>("tests") {
    dependsOn(languages)
    // ...
}
```

An MPS build (main or test) may depend only on a [`MainBuild`](../reference/builds.md#mainbuild). The plugin passes
upstream artifacts directories to downstream Ant tasks as `artifacts.<name>` properties automatically.

## Deriving MPS builds from build solutions

Listing every MPS build, its Ant build script, its artifacts directory, and its `dependsOn` edges by hand duplicates
information that already lives in your build solutions and forces you to keep `build.gradle.kts` in sync whenever you
add, rename, or rewire an MPS build project.

[`MpsExtension.buildsFromBuildSolutions`](../reference/extension.md#mpsextension) (experimental) reads the checked-in
`<descriptor>.deps.json` files (see
[Checked-in module dependency files](06-making-modules-separately.md#checked-in-module-dependency-files-depsjson)) of
the given build solution descriptors at configuration time and populates
[`MpsExtension.builds`](../reference/extension.md#mpsextension) automatically.

Before adding [`buildsFromBuildSolutions(...)`](../reference/extension.md#mpsextension) (and any `builds.named(...)` or
task references for the derived builds), run `./gradlew updateModuleDeps` to generate and check in the `.deps.json`
files for your MPS projects — if a build solution's `.deps.json` file does not exist yet,
[`buildsFromBuildSolutions(...)`](../reference/extension.md#mpsextension) derives no builds from it.

```kotlin
import com.specificlanguages.mps.MainBuild

mps {
    buildsFromBuildSolutions(
        layout.projectDirectory.file("solutions/my.library.build/my.library.build.msd"),
        layout.projectDirectory.file("solutions/my.tests.build/my.tests.build.msd"),
    )

    builds {
        named<MainBuild>("my.sandboxes") {
            published = false
        }
    }
}
```

Each MPS build project root becomes a [`TestBuild`](../reference/builds.md#testbuild) if it applies
`jetbrains.mps.build.mps.tests`, or a [`MainBuild`](../reference/builds.md#mainbuild) otherwise, under its verbatim
`BuildProject.name` (see [Packaging and publishing](07-publishing.md#packaging-and-publishing) for `published = false`).
It works with both the default [Ant generate step](05-build-lifecycle.md#generating-assembling-and-testing) and
[making modules separately](06-making-modules-separately.md#why-make-modules-separately). It may be called more than
once (wiring dependencies across calls in either order) and alongside manually declared MPS builds, and leaves
[`mps.builds`](../reference/extension.md#mpsextension) open for overrides and manual MPS builds. See
[`MpsExtension.buildsFromBuildSolutions`](../reference/extension.md#mpsextension) for derived conventions and ordering
rules.

**Next:** [4. Dependencies](04-dependencies.md) introduces MPS modules and all four dependency types.
