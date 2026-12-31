package com.specificlanguages.mps

import java.nio.file.Path
import org.gradle.api.GradleException
import org.gradle.api.Task
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.gradle.testfixtures.ProjectBuilder
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.emptyOrNullString
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class TaskDependencyGraphTest {

    private lateinit var project: ProjectInternal

    @BeforeEach
    fun setUp(@TempDir tempDir: Path) {
        project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build() as ProjectInternal
        project.plugins.apply("com.specificlanguages.mps")

        // Override mpsHome to a dummy directory so that the mps-platform-cache provider chain
        // (which requires an mps dependency) is not triggered when resolving task dependencies.
        mps.mpsHome.set(tempDir.resolve("fake-mps").toFile())
    }

    private val mps: MpsExtension
        get() = project.extensions.getByType(MpsExtension::class.java)

    private val mpsBuilds: org.gradle.api.PolymorphicDomainObjectContainer<MpsBuild>
        get() = mps.builds

    private val bundledDependencies: org.gradle.api.NamedDomainObjectContainer<BundledDependency>
        get() = mps.bundledDependencies

    @Test
    fun `single MainBuild wires generate, assemble, zip, and assemble lifecycle`() {
        mpsBuilds.create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(project.file("foo.msd"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }

        project.evaluate()

        assertTaskDependsOn("generateMain", "antGenerateMain")
        assertTaskDependsOn("antGenerateMain", "generateAntBuildScripts")
        assertTaskDependsOn("assembleMain", "generateMain")
        assertTaskDependsOn("assembleMain", "generateAntBuildScripts")
        assertTaskDependsOn("zip", "assembleMain")
        assertTaskDependsOn("assemble", "assembleMain")
        assertThat(taskDependencyNames("assemble"), not(hasItem("zip")))
    }

    @Test
    fun `single TestBuild wires generate, check, test, and check lifecycle`() {
        mpsBuilds.create("myTest", TestBuild::class.java) {
            buildSolutionDescriptor.set(project.file("foo.msd"))
        }

        project.evaluate()

        assertTaskDependsOn("generateMyTest", "antGenerateMyTest")
        assertTaskDependsOn("antGenerateMyTest", "generateAntBuildScripts")
        assertTaskDependsOn("checkMyTest", "generateMyTest")
        assertTaskDependsOn("checkMyTest", "generateAntBuildScripts")
        assertTaskDependsOn("test", "checkMyTest")
        assertTaskDependsOn("check", "test")
    }

    @Test
    fun `MainBuild and TestBuild wire correctly together`() {
        val main =
            mpsBuilds.create("main", MainBuild::class.java) {
                buildSolutionDescriptor.set(project.file("foo.msd"))
                artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
            }

        mpsBuilds.create("tests", TestBuild::class.java) {
            dependsOn(main)
            buildSolutionDescriptor.set(project.file("bar.msd"))
        }

        project.evaluate()

        // MainBuild wiring
        assertTaskDependsOn("generateMain", "antGenerateMain")
        assertTaskDependsOn("antGenerateMain", "generateAntBuildScripts")
        assertTaskDependsOn("assembleMain", "generateMain")
        assertTaskDependsOn("zip", "assembleMain")
        assertTaskDependsOn("assemble", "assembleMain")
        assertThat(taskDependencyNames("assemble"), not(hasItem("zip")))

        // TestBuild wiring
        assertTaskDependsOn("generateTests", "antGenerateTests")
        assertTaskDependsOn("antGenerateTests", "generateAntBuildScripts")
        assertTaskDependsOn("checkTests", "generateTests")
        assertTaskDependsOn("test", "checkTests")
        assertTaskDependsOn("check", "test")

        // Cross-build dependency: TestBuild's Ant generate depends on MainBuild's assemble
        assertTaskDependsOn("antGenerateTests", "assembleMain")
    }

    @Test
    fun `multiple MainBuilds with dependsOn wire generate to assemble of dependency`() {
        val buildA =
            mpsBuilds.create("buildA", MainBuild::class.java) {
                buildSolutionDescriptor.set(project.file("a.msd"))
                artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/buildA"))
            }

        mpsBuilds.create("buildB", MainBuild::class.java) {
            dependsOn(buildA)
            buildSolutionDescriptor.set(project.file("b.msd"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/buildB"))
        }

        project.evaluate()

        // Build A wiring
        assertTaskDependsOn("generateBuildA", "antGenerateBuildA")
        assertTaskDependsOn("antGenerateBuildA", "generateAntBuildScripts")
        assertTaskDependsOn("assembleBuildA", "generateBuildA")

        // Build B wiring
        assertTaskDependsOn("generateBuildB", "antGenerateBuildB")
        assertTaskDependsOn("antGenerateBuildB", "generateAntBuildScripts")
        assertTaskDependsOn("assembleBuildB", "generateBuildB")

        // Cross-build dependency: B's Ant generate depends on A's assemble
        assertTaskDependsOn("antGenerateBuildB", "assembleBuildA")

        // Both contribute to zip
        assertTaskDependsOn("zip", "assembleBuildA")
        assertTaskDependsOn("zip", "assembleBuildB")
    }

    @Test
    fun `bundledDependencies resolve tasks wire before generateAntBuildScripts`() {
        mpsBuilds.create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(project.file("foo.msd"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }

        val libsDir = project.layout.projectDirectory.dir("libs")
        bundledDependencies.create("myLib") { destinationDir.set(libsDir) }

        project.evaluate()

        // The resolve task for the bundled dependency should be wired before generateAntBuildScripts
        // via the setup task chain: resolveMyLib -> setup -> makeBuildSolutionsUsingBackend -> generateAntBuildScripts
        assertTaskDependsOn("setup", "resolveMyLib")
        assertTaskDependsOn("makeBuildSolutionsUsingBackend", "setup")
        assertTaskDependsOn("generateAntBuildScripts", "makeBuildSolutionsUsingBackend")
    }

    @Test
    fun `unpublished MainBuild is assembled by assemble but excluded from zip`() {
        mpsBuilds.create("internal", MainBuild::class.java) {
            published.set(false)
            buildSolutionDescriptor.set(project.file("foo.msd"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/internal"))
        }

        project.evaluate()

        assertTaskDependsOn("assemble", "assembleInternal")

        // The zip task should still exist but not depend on assembleInternal
        val zipDeps = taskDependencyNames("zip")
        assertThat(zipDeps, not(hasItem("assembleInternal")))
    }

    @Test
    fun `MainBuild marked unpublished after creation is assembled by assemble but excluded from zip`() {
        mpsBuilds.create("internal", MainBuild::class.java) {
            buildSolutionDescriptor.set(project.file("foo.msd"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/internal"))
        }
        mpsBuilds.named("internal", MainBuild::class.java) { published.set(false) }

        project.evaluate()

        assertTaskDependsOn("assemble", "assembleInternal")
        assertThat(taskDependencyNames("zip"), not(hasItem("assembleInternal")))
    }

    @Test
    fun `Ant tasks and make tasks run after the clean tasks`() {
        mpsBuilds.create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(project.file("foo.msd"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }
        mpsBuilds.create("myTest", TestBuild::class.java) {
            buildSolutionDescriptor.set(project.file("bar.msd"))
        }

        project.evaluate()

        val taskNames =
            listOf(
                "antGenerateMain",
                "assembleMain",
                "antGenerateMyTest",
                "checkMyTest",
                "makeBuildSolutionsUsingBackend",
            )
        for (taskName in taskNames) {
            val task = project.tasks.getByName(taskName)
            assertThat(
                "Task ':$taskName' should run after the clean tasks",
                task.mustRunAfter.getDependencies(task).map(Task::getName),
                hasItems("clean", "cleanMpsGenerated"),
            )
        }
    }

    @Test
    fun `generate depends on generateAntBuildScripts when there are no MPS builds`() {
        project.evaluate()

        val task = project.tasks.getByName("generate")
        assertThat(task.group, equalTo(LifecycleBasePlugin.BUILD_GROUP))
        assertThat(task.description, not(emptyOrNullString()))
        assertThat(taskDependencyNames("generate"), containsInAnyOrder("generateAntBuildScripts"))
    }

    @Test
    fun `generate depends on generateAntBuildScripts and generate of every MPS build`() {
        val main =
            mpsBuilds.create("main", MainBuild::class.java) {
                buildSolutionDescriptor.set(project.file("main.msd"))
                artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
            }
        mpsBuilds.create("internal", MainBuild::class.java) {
            published.set(false)
            buildSolutionDescriptor.set(project.file("internal.msd"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/internal"))
        }
        mpsBuilds.create("tests", TestBuild::class.java) {
            dependsOn(main)
            buildSolutionDescriptor.set(project.file("tests.msd"))
        }

        project.evaluate()

        assertThat(
            taskDependencyNames("generate"),
            containsInAnyOrder("generateAntBuildScripts", "generateMain", "generateInternal", "generateTests"),
        )
    }

    @Test
    fun `generate and its dependencies are registered lazily`() {
        val realized = mutableSetOf<String>()
        project.tasks.configureEach { realized.add(name) }

        mpsBuilds.create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(project.file("main.msd"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }
        mpsBuilds.create("tests", TestBuild::class.java) { buildSolutionDescriptor.set(project.file("tests.msd")) }

        project.evaluate()

        for (taskName in listOf("generate", "generateAntBuildScripts", "generateMain", "generateTests")) {
            assertThat("Task ':$taskName' should not be realized during evaluation", realized, not(hasItem(taskName)))
        }
        assertThat(project.tasks.names, hasItem("generate"))

        // Realizing generate itself (e.g. via `./gradlew tasks`) should not eagerly realize its dependencies.
        project.tasks.getByName("generate")
        for (taskName in listOf("generateAntBuildScripts", "generateMain", "generateTests")) {
            assertThat(
                "Task ':$taskName' should not be realized when configuring generate",
                realized,
                not(hasItem(taskName)),
            )
        }
    }

    @Test
    fun `generate picks up MPS builds added after generate is realized`() {
        project.tasks.getByName("generate")

        mpsBuilds.create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(project.file("main.msd"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }
        mpsBuilds.create("tests", TestBuild::class.java) { buildSolutionDescriptor.set(project.file("tests.msd")) }

        project.evaluate()

        assertThat(
            taskDependencyNames("generate"),
            containsInAnyOrder("generateAntBuildScripts", "generateMain", "generateTests"),
        )
    }

    @Test
    fun `makeModulesSeparately fails fast when deps files are missing`() {
        val buildSolution = project.file("solutions/build/build.msd")
        writeSolutionDescriptor(buildSolution, "build")

        mpsBuilds.create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(buildSolution)
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }

        val e = assertThrows(GradleException::class.java) { mps.makeModulesSeparately() }
        assertThat(e.message, containsString("Missing module deps file(s)"))
        assertThat(e.message, containsString("updateModuleDeps -Pmps.makeModulesSeparately=false"))
    }

    @Test
    fun `requireModuleDeps task is not registered`() {
        mpsBuilds.create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(project.file("main.msd"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }

        project.evaluate()

        assertThat(project.tasks.names, not(hasItem("requireModuleDeps")))
        assertThat(taskDependencyNames("generateAntBuildScripts"), hasItem("makeBuildSolutionsUsingBackend"))
        assertThat(taskDependencyNames("makeBuildSolutionsUsingBackend"), hasItem("setup"))
    }

    private fun taskDependencyNames(taskName: String): Set<String> {
        val task = project.tasks.getByName(taskName)
        return task.taskDependencies.getDependencies(task).map(Task::getName).toSet()
    }

    private fun assertTaskDependsOn(taskName: String, dependencyName: String) {
        assertThat(
            "Task ':$taskName' should depend on ':$dependencyName'",
            taskDependencyNames(taskName),
            hasItem(dependencyName),
        )
    }
}
