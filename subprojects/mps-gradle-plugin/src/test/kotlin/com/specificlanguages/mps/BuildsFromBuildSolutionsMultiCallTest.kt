package com.specificlanguages.mps

import com.specificlanguages.mps.scenario.BuildModelXml
import java.io.File
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItems
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class BuildsFromBuildSolutionsMultiCallTest {

    @Test
    fun `allows pre-existing manual MPS builds and multiple buildsFromBuildSolutions calls with cross-call dependencies`(
        @TempDir projectDir: File
    ) {
        projectDir.resolve(".mps").mkdirs()
        writeBuildSolutionModelAndDeps(
            projectDir.resolve("solutions/base/base.msd"),
            "base",
            modelId = "r:44440000-0000-0000-0000-000000000001",
            projects = listOf(BuildModelXml.MpsBuildProject(id = "pBase", name = "base.build")),
        )
        writeBuildSolutionModelAndDeps(
            projectDir.resolve("solutions/app/app.msd"),
            "app",
            modelId = "r:44440000-0000-0000-0000-000000000002",
            imports = mapOf("base" to "r:44440000-0000-0000-0000-000000000001(base)"),
            projects =
                listOf(
                    BuildModelXml.MpsBuildProject(
                        id = "pApp",
                        name = "app.build",
                        dependencies = listOf(BuildModelXml.Dependency.ExternalBuildProject("base:pBase")),
                    )
                ),
        )
        writeBuildSolutionModelAndDeps(
            projectDir.resolve("solutions/tests/tests.msd"),
            "tests",
            modelId = "r:44440000-0000-0000-0000-000000000003",
            imports = mapOf("app" to "r:44440000-0000-0000-0000-000000000002(app)"),
            projects =
                listOf(
                    BuildModelXml.MpsBuildProject(
                        id = "pTests",
                        name = "tests.build",
                        moduleTestsPlugin = true,
                        dependencies = listOf(BuildModelXml.Dependency.ExternalBuildProject("app:pApp")),
                    )
                ),
        )
        // Also test a missing .deps.json descriptor in a separate call alongside valid ones.
        writeSolutionDescriptor(projectDir.resolve("solutions/missing/missing.msd"), "missing")

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "multi-call"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins { id("com.specificlanguages.mps") }
                mps {
                    builds {
                        create<MainBuild>("preExistingManual") {
                            buildSolutionDescriptor = file("solutions/base/base.msd")
                            antBuildScript = layout.projectDirectory.file("manual.xml")
                        }
                    }
                    // Dependent registered before its dependency to verify cross-call wiring in both directions.
                    buildsFromBuildSolutions("solutions/app/app.msd")
                    buildsFromBuildSolutions("solutions/missing/missing.msd")
                    buildsFromBuildSolutions("solutions/base/base.msd")
                    buildsFromBuildSolutions("solutions/tests/tests.msd")
                }
                tasks.register("inspect") {
                    val output = provider {
                        mps.builds.sortedBy { it.name }.map { b ->
                            val kind = if (b is MainBuild) "MainBuild" else "TestBuild"
                            "${'$'}{b.name}|${'$'}kind|${'$'}{b.dependencies.get().map { it.name }.sorted()}"
                        }
                    }
                    doLast { output.get().forEach(::println) }
                }
                """
                    .trimIndent()
            )

        val result = runner(projectDir, "inspect").build()
        assertThat(result.output, containsString("missing.msd.deps.json not found"))
        assertThat(
            result.output.lines(),
            hasItems(
                "app.build|MainBuild|[base.build]",
                "base.build|MainBuild|[]",
                "preExistingManual|MainBuild|[]",
                "tests.build|TestBuild|[app.build]",
            ),
        )
    }

    @Test
    fun `rejects name collisions with manual MPS builds, duplicate references, and TestBuild dependencies across calls`(
        @TempDir rootDir: File
    ) {
        assertBuildsFromSolutionsFailsWithMessage(rootDir.resolve("dupManualName"), "already exists") { dir ->
            writeBuildSolutionModelAndDeps(
                dir.resolve("b/b.msd"),
                "b",
                "r:aaaa0000-0000-0000-0000-000000000010",
                listOf(BuildModelXml.MpsBuildProject(name = "manual")),
            )
            """
            import com.specificlanguages.mps.MainBuild
            plugins { id("com.specificlanguages.mps") }
            mps {
                builds { create<MainBuild>("manual") }
                buildsFromBuildSolutions("b/b.msd")
            }
            """
        }
        assertBuildsFromSolutionsFailsWithMessage(
            rootDir.resolve("dupRefAcrossCalls"),
            "Duplicate MPS build project reference",
        ) { dir ->
            writeBuildSolutionModelAndDeps(
                dir.resolve("b1/b1.msd"),
                "b1",
                "r:bbbb0000-0000-0000-0000-000000000010",
                listOf(BuildModelXml.MpsBuildProject(id = "same", name = "name1")),
            )
            writeBuildSolutionModelAndDeps(
                dir.resolve("b2/b2.msd"),
                "b2",
                "r:bbbb0000-0000-0000-0000-000000000010",
                listOf(BuildModelXml.MpsBuildProject(id = "same", name = "name2")),
            )
            """
            plugins { id("com.specificlanguages.mps") }
            mps {
                buildsFromBuildSolutions("b1/b1.msd")
                buildsFromBuildSolutions("b2/b2.msd")
            }
            """
        }
        for ((name, order) in
            listOf(
                "crossCallDepOnTestDependentFirst" to listOf("b1/b1.msd", "b2/b2.msd"),
                "crossCallDepOnTestTargetFirst" to listOf("b2/b2.msd", "b1/b1.msd"),
            )) {
            assertBuildsFromSolutionsFailsWithMessage(rootDir.resolve(name), "TestBuild") { dir ->
                writeBuildSolutionModelAndDeps(
                    dir.resolve("b1/b1.msd"),
                    "b1",
                    "r:dddd0000-0000-0000-0000-000000000011",
                    imports = mapOf("b2" to "r:dddd0000-0000-0000-0000-000000000012(b2)"),
                    projects =
                        listOf(
                            BuildModelXml.MpsBuildProject(
                                id = "pMain",
                                name = "main",
                                dependencies = listOf(BuildModelXml.Dependency.ExternalBuildProject("b2:pTest")),
                            )
                        ),
                )
                writeBuildSolutionModelAndDeps(
                    dir.resolve("b2/b2.msd"),
                    "b2",
                    "r:dddd0000-0000-0000-0000-000000000012",
                    projects =
                        listOf(BuildModelXml.MpsBuildProject(id = "pTest", name = "tests", moduleTestsPlugin = true)),
                )
                """
                plugins { id("com.specificlanguages.mps") }
                mps {
                    buildsFromBuildSolutions("${order[0]}")
                    buildsFromBuildSolutions("${order[1]}")
                }
                """
            }
        }
    }

    @Test
    fun `removing a derived MPS build evicts it from cross-call dependency tracking`(@TempDir projectDir: File) {
        projectDir.resolve(".mps").mkdirs()
        writeBuildSolutionModelAndDeps(
            projectDir.resolve("solutions/base/base.msd"),
            "base",
            modelId = "r:55550000-0000-0000-0000-000000000001",
            projects = listOf(BuildModelXml.MpsBuildProject(id = "pBase", name = "base.build")),
        )
        writeBuildSolutionModelAndDeps(
            projectDir.resolve("solutions/app/app.msd"),
            "app",
            modelId = "r:55550000-0000-0000-0000-000000000002",
            imports = mapOf("base" to "r:55550000-0000-0000-0000-000000000001(base)"),
            projects =
                listOf(
                    BuildModelXml.MpsBuildProject(
                        id = "pApp",
                        name = "app.build",
                        dependencies = listOf(BuildModelXml.Dependency.ExternalBuildProject("base:pBase")),
                    )
                ),
        )

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "evict-removed"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                plugins { id("com.specificlanguages.mps") }
                mps {
                    buildsFromBuildSolutions("solutions/base/base.msd")
                    builds.remove(builds.getByName("base.build"))
                    buildsFromBuildSolutions("solutions/app/app.msd")
                }
                tasks.register("inspect") {
                    val output = provider {
                        mps.builds.sortedBy { it.name }.map { "${'$'}{it.name}|${'$'}{it.dependencies.get().map { d -> d.name }}" }
                    }
                    doLast { output.get().forEach(::println) }
                }
                """
                    .trimIndent()
            )

        val result = runner(projectDir, "inspect").build()
        assertThat(result.output.lines(), hasItems("app.build|[]"))
    }
}
