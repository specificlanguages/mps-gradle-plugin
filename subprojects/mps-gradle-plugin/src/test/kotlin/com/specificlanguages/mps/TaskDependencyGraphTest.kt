package com.specificlanguages.mps

import java.nio.file.Path
import org.gradle.api.Task
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

@Suppress("UNCHECKED_CAST")
class TaskDependencyGraphTest {

    private lateinit var project: ProjectInternal

    @BeforeEach
    fun setUp(@TempDir tempDir: Path) {
        project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build() as ProjectInternal
        project.plugins.apply("com.specificlanguages.mps")

        // Override mpsHome to a dummy directory so that the mps-platform-cache provider chain
        // (which requires an mps dependency) is not triggered when resolving task dependencies.
        val mpsDefaults = project.extensions.getByType(MpsDefaultsExtension::class.java)
        mpsDefaults.mpsHome.set(tempDir.resolve("fake-mps").toFile())
    }

    private val mpsBuilds: org.gradle.api.PolymorphicDomainObjectContainer<MpsBuild>
        get() = project.extensions.getByName("mpsBuilds") as org.gradle.api.PolymorphicDomainObjectContainer<MpsBuild>

    private val bundledDependencies: org.gradle.api.NamedDomainObjectContainer<BundledDependency>
        get() =
            project.extensions.getByName("bundledDependencies")
                as org.gradle.api.NamedDomainObjectContainer<BundledDependency>

    @Test
    fun `single MainBuild wires generate, assemble, zip, and assemble lifecycle`() {
        mpsBuilds.create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(project.file("foo.msd"))
            buildArtifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }

        project.evaluate()

        assertTaskDependsOn("generateMain", "antGenerateMain")
        assertTaskDependsOn("antGenerateMain", "generateBuildScripts")
        assertTaskDependsOn("assembleMain", "generateMain")
        assertTaskDependsOn("assembleMain", "generateBuildScripts")
        assertTaskDependsOn("zip", "assembleMain")
        assertTaskDependsOn("assemble", "zip")
        assertTaskDependsOn("assemble", "assembleMain")
    }

    @Test
    fun `single TestBuild wires generate, check, test, and check lifecycle`() {
        mpsBuilds.create("myTest", TestBuild::class.java) {
            buildSolutionDescriptor.set(project.file("foo.msd"))
        }

        project.evaluate()

        assertTaskDependsOn("generateMyTest", "antGenerateMyTest")
        assertTaskDependsOn("antGenerateMyTest", "generateBuildScripts")
        assertTaskDependsOn("checkMyTest", "generateMyTest")
        assertTaskDependsOn("checkMyTest", "generateBuildScripts")
        assertTaskDependsOn("test", "checkMyTest")
        assertTaskDependsOn("check", "test")
    }

    @Test
    fun `MainBuild and TestBuild wire correctly together`() {
        val main =
            mpsBuilds.create("main", MainBuild::class.java) {
                buildSolutionDescriptor.set(project.file("foo.msd"))
                buildArtifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
            }

        mpsBuilds.create("tests", TestBuild::class.java) {
            dependsOn(main)
            buildSolutionDescriptor.set(project.file("bar.msd"))
        }

        project.evaluate()

        // MainBuild wiring
        assertTaskDependsOn("generateMain", "antGenerateMain")
        assertTaskDependsOn("antGenerateMain", "generateBuildScripts")
        assertTaskDependsOn("assembleMain", "generateMain")
        assertTaskDependsOn("zip", "assembleMain")
        assertTaskDependsOn("assemble", "zip")

        // TestBuild wiring
        assertTaskDependsOn("generateTests", "antGenerateTests")
        assertTaskDependsOn("antGenerateTests", "generateBuildScripts")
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
                buildArtifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/buildA"))
            }

        mpsBuilds.create("buildB", MainBuild::class.java) {
            dependsOn(buildA)
            buildSolutionDescriptor.set(project.file("b.msd"))
            buildArtifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/buildB"))
        }

        project.evaluate()

        // Build A wiring
        assertTaskDependsOn("generateBuildA", "antGenerateBuildA")
        assertTaskDependsOn("antGenerateBuildA", "generateBuildScripts")
        assertTaskDependsOn("assembleBuildA", "generateBuildA")

        // Build B wiring
        assertTaskDependsOn("generateBuildB", "antGenerateBuildB")
        assertTaskDependsOn("antGenerateBuildB", "generateBuildScripts")
        assertTaskDependsOn("assembleBuildB", "generateBuildB")

        // Cross-build dependency: B's Ant generate depends on A's assemble
        assertTaskDependsOn("antGenerateBuildB", "assembleBuildA")

        // Both contribute to zip
        assertTaskDependsOn("zip", "assembleBuildA")
        assertTaskDependsOn("zip", "assembleBuildB")
    }

    @Test
    fun `bundledDependencies resolve tasks wire before generateBuildScripts`() {
        mpsBuilds.create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(project.file("foo.msd"))
            buildArtifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }

        bundledDependencies.create("myLib") {
            destinationDir.set(project.layout.projectDirectory.dir("libs"))
        }

        project.evaluate()

        // The resolve task for the bundled dependency should be wired before generateBuildScripts
        // via the setup task chain: resolveMyLib -> setup -> generateBuildScripts
        assertTaskDependsOn("setup", "resolveMyLib")
        assertTaskDependsOn("generateBuildScripts", "setup")
    }

    @Test
    fun `unpublished MainBuild is assembled by assemble but excluded from zip`() {
        mpsBuilds.create("internal", MainBuild::class.java) {
            published.set(false)
            buildSolutionDescriptor.set(project.file("foo.msd"))
            buildArtifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/internal"))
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
            buildArtifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/internal"))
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
            buildArtifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }
        mpsBuilds.create("myTest", TestBuild::class.java) {
            buildSolutionDescriptor.set(project.file("bar.msd"))
        }

        project.evaluate()

        val taskNames =
            listOf("antGenerateMain", "assembleMain", "antGenerateMyTest", "checkMyTest", "generateBuildScripts")
        for (taskName in taskNames) {
            val task = project.tasks.getByName(taskName)
            assertThat(
                "Task ':$taskName' should run after the clean tasks",
                task.mustRunAfter.getDependencies(task).map(Task::getName),
                hasItems("clean", "cleanMpsGenerated"),
            )
        }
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
