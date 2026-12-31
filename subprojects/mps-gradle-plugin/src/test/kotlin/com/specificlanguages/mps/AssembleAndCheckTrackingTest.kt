package com.specificlanguages.mps

import com.specificlanguages.mps.deps.BuildInputDeps
import com.specificlanguages.mps.deps.BuildProjectDeps
import com.specificlanguages.mps.deps.BuildTestReportDeps
import com.specificlanguages.mps.deps.BuildTestReportDeps.OpenTestReportMode
import com.specificlanguages.mps.deps.ListedModuleDeps
import com.specificlanguages.mps.deps.ListedModuleKind
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.deps.PathSpec
import com.specificlanguages.mps.internal.make.TestModules
import java.io.File
import org.gradle.api.GradleException
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class AssembleAndCheckTrackingTest {

    @Test
    fun `opted-in MainBuild assemble is UP-TO-DATE, reacts to all tracked inputs, and works with from(assembleTask)`(
        @TempDir tempDir: File
    ) {
        val projectDir = tempDir.canonicalFile
        val modules = TestModules(projectDir)
        modules.solution("my.sol")
        val buildSolution =
            writeCustomBuildSolution(
                projectDir,
                "my.build",
                listOf(
                    mainBuildProjectDeps(
                        name = "main",
                        listedModules = listOf(listedSolution("my.sol")),
                        useMakeTask = false,
                        buildInputs =
                            listOf(
                                BuildInputDeps.Fileset(
                                    PathSpec.Relative("../my.sol"),
                                    listOf("icons/**"),
                                    listOf("**/*.tmp"),
                                ),
                                BuildInputDeps.SingleFile(PathSpec.Relative("../LICENSE")),
                            ),
                    )
                ),
            )
        projectDir.resolve("my.sol/icons/app.png").apply { parentFile.mkdirs() }.writeText("icon-v1")
        projectDir.resolve("my.sol/icons/ignored.tmp").writeText("tmp-v1")
        projectDir.resolve("my.sol/source_gen/Gen.java").apply { parentFile.mkdirs() }.writeText("class Gen {}")
        projectDir.resolve("my.sol/source_gen.caches/cache.xml").apply { parentFile.mkdirs() }.writeText("<cache/>")
        projectDir.resolve("my.sol/classes_gen/Gen.class").apply { parentFile.mkdirs() }.writeText("class-v1")
        projectDir.resolve("LICENSE").writeText("license-v1")
        projectDir.resolve("fake-mps/lib/mps.jar").apply { parentFile.mkdirs() }.writeText("mps-v1")
        writeAssembleAntScript(projectDir.resolve("main.xml"))

        writeSingleMainBuildGradle(
            projectDir,
            projectName = "assemble-tracking",
            buildSolution = buildSolution,
            extraTopLevel =
                """
                version = "1.0"
                tasks.register<Copy>("copyArtifacts") {
                    from(mps.builds.named<MainBuild>("main").get().assembleTask)
                    into(layout.buildDirectory.dir("copied"))
                }
                """,
        )

        val first =
            runner(
                    projectDir,
                    "assemble",
                    "zip",
                    "-x",
                    "generateAntBuildScripts",
                    "-x",
                    "make_my.sol",
                    "--configuration-cache",
                )
                .build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":assembleMain")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":zip")?.outcome)

        // Second run with no changes: assembleMain and zip are UP-TO-DATE, configuration cache reused.
        val second =
            runner(
                    projectDir,
                    "assemble",
                    "zip",
                    "-x",
                    "generateAntBuildScripts",
                    "-x",
                    "make_my.sol",
                    "--configuration-cache",
                )
                .build()
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":assembleMain")?.outcome)
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":zip")?.outcome)
        assertThat(second.output, containsString("Reusing configuration cache."))

        // Editing .caches, excluded files, or classes_gen (when useMakeTask=false) does NOT invalidate assembleMain.
        projectDir.resolve("my.sol/source_gen.caches/cache.xml").writeText("<cache v='2'/>")
        projectDir.resolve("my.sol/icons/ignored.tmp").writeText("tmp-v2")
        projectDir.resolve("my.sol/classes_gen/Gen.class").writeText("class-v2")
        val afterIgnoredChanges =
            runner(
                    projectDir,
                    "assemble",
                    "-x",
                    "generateAntBuildScripts",
                    "-x",
                    "make_my.sol",
                    "--configuration-cache",
                )
                .build()
        assertEquals(TaskOutcome.UP_TO_DATE, afterIgnoredChanges.task(":assembleMain")?.outcome)

        // Editing module resource (icons/**) re-runs assembleMain.
        projectDir.resolve("my.sol/icons/app.png").writeText("icon-v2")
        val afterIconChange =
            runner(
                    projectDir,
                    "assemble",
                    "-x",
                    "generateAntBuildScripts",
                    "-x",
                    "make_my.sol",
                    "--configuration-cache",
                )
                .build()
        assertEquals(TaskOutcome.SUCCESS, afterIconChange.task(":assembleMain")?.outcome)

        // Editing layout file (LICENSE) re-runs assembleMain.
        projectDir.resolve("LICENSE").writeText("license-v2")
        val afterLicenseChange =
            runner(
                    projectDir,
                    "assemble",
                    "-x",
                    "generateAntBuildScripts",
                    "-x",
                    "make_my.sol",
                    "--configuration-cache",
                )
                .build()
        assertEquals(TaskOutcome.SUCCESS, afterLicenseChange.task(":assembleMain")?.outcome)

        // Editing generated source (source_gen) re-runs assembleMain.
        projectDir.resolve("my.sol/source_gen/Gen.java").writeText("class Gen { int x; }")
        val afterSourceGenChange =
            runner(
                    projectDir,
                    "assemble",
                    "-x",
                    "generateAntBuildScripts",
                    "-x",
                    "make_my.sol",
                    "--configuration-cache",
                )
                .build()
        assertEquals(TaskOutcome.SUCCESS, afterSourceGenChange.task(":assembleMain")?.outcome)

        // Editing MPS distribution re-runs assembleMain.
        projectDir.resolve("fake-mps/lib/mps.jar").writeText("mps-v2")
        val afterMpsChange =
            runner(
                    projectDir,
                    "assemble",
                    "-x",
                    "generateAntBuildScripts",
                    "-x",
                    "make_my.sol",
                    "--configuration-cache",
                )
                .build()
        assertEquals(TaskOutcome.SUCCESS, afterMpsChange.task(":assembleMain")?.outcome)

        // from(build.assembleTask) copies artifactsDirectory contents and wires task dependency automatically.
        projectDir.resolve("build/artifacts").deleteRecursively()
        val copyResult =
            runner(
                    projectDir,
                    "copyArtifacts",
                    "-x",
                    "generateAntBuildScripts",
                    "-x",
                    "make_my.sol",
                    "--configuration-cache",
                )
                .build()
        assertEquals(TaskOutcome.SUCCESS, copyResult.task(":assembleMain")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, copyResult.task(":copyArtifacts")?.outcome)
        assertTrue(projectDir.resolve("build/copied/artifact.txt").isFile)
    }

    @Test
    fun `useMakeTask tracks classes_gen on assembleMain`(@TempDir tempDir: File) {
        val projectDir = tempDir.canonicalFile
        val modules = TestModules(projectDir)
        modules.solution("my.sol")
        val buildSolution =
            writeCustomBuildSolution(
                projectDir,
                "my.build",
                listOf(
                    mainBuildProjectDeps(
                        name = "main",
                        listedModules = listOf(listedSolution("my.sol")),
                        useMakeTask = true,
                    )
                ),
            )
        projectDir.resolve("my.sol/classes_gen/Gen.class").apply { parentFile.mkdirs() }.writeText("class-v1")
        projectDir.resolve("fake-mps/lib/mps.jar").apply { parentFile.mkdirs() }.writeText("mps-v1")
        writeAssembleAntScript(projectDir.resolve("main.xml"))
        writeSingleMainBuildGradle(projectDir, projectName = "use-make-task", buildSolution = buildSolution)

        val first = runner(projectDir, "assembleMain", "-x", "generateAntBuildScripts", "-x", "make_my.sol").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":assembleMain")?.outcome)

        projectDir.resolve("my.sol/classes_gen/Gen.class").writeText("class-v2")
        val afterClassesChange =
            runner(projectDir, "assembleMain", "-x", "generateAntBuildScripts", "-x", "make_my.sol").build()
        assertEquals(TaskOutcome.SUCCESS, afterClassesChange.task(":assembleMain")?.outcome)
    }

    @Test
    fun `multi-project upstream assembleMain is UP-TO-DATE and invalidates downstream when changed`(
        @TempDir tempDir: File
    ) {
        val rootDir = tempDir.canonicalFile
        rootDir
            .resolve("settings.gradle.kts")
            .writeText(
                """
                rootProject.name = "multi-assemble"
                include(":upstream", ":downstream")

                dependencyResolutionManagement {
                    repositories {
                        mavenCentral()
                    }
                }
                """
                    .trimIndent()
            )

        val upstreamDir = rootDir.resolve("upstream")
        val upModules = TestModules(upstreamDir)
        val upSol = upModules.solution("up.sol")
        val upBuild = upModules.buildSolution(buildProjects = mapOf("up" to listOf(upSol)))
        upstreamDir.resolve("up.sol/source_gen/Up.java").apply { parentFile.mkdirs() }.writeText("class Up {}")
        upstreamDir.resolve("fake-mps/lib/mps.jar").apply { parentFile.mkdirs() }.writeText("mps")
        writeAssembleAntScript(upstreamDir.resolve("up.xml"), contentFile = "up.sol/source_gen/Up.java")
        writeSubprojectBuildGradle(upstreamDir, buildName = "up", buildSolution = upBuild)

        val downstreamDir = rootDir.resolve("downstream")
        val downModules = TestModules(downstreamDir)
        val downSol = downModules.solution("down.sol")
        val downBuild = downModules.buildSolution(buildProjects = mapOf("down" to listOf(downSol)))
        downstreamDir.resolve("down.sol/source_gen/Down.java").apply { parentFile.mkdirs() }.writeText("class Down {}")
        downstreamDir.resolve("fake-mps/lib/mps.jar").apply { parentFile.mkdirs() }.writeText("mps")
        writeAssembleAntScript(downstreamDir.resolve("down.xml"))
        writeSubprojectBuildGradle(
            downstreamDir,
            buildName = "down",
            buildSolution = downBuild,
            dependenciesBlock = """dependencies { api(project(":upstream")) }""",
        )

        val exclusions =
            arrayOf(
                ":downstream:assembleDown",
                "-x",
                ":upstream:generateAntBuildScripts",
                "-x",
                ":upstream:make_up.sol",
                "-x",
                ":downstream:generateAntBuildScripts",
                "-x",
                ":downstream:make_down.sol",
                "--configuration-cache",
            )

        val first = runner(rootDir, *exclusions).build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":upstream:assembleUp")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":downstream:assembleDown")?.outcome)

        val second = runner(rootDir, *exclusions).build()
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":upstream:assembleUp")?.outcome)
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":downstream:assembleDown")?.outcome)

        // Changing upstream source_gen re-runs upstream assembleUp AND invalidates downstream assembleDown.
        upstreamDir.resolve("up.sol/source_gen/Up.java").writeText("class Up { int v = 2; }")
        val third = runner(rootDir, *exclusions).build()
        assertEquals(TaskOutcome.SUCCESS, third.task(":upstream:assembleUp")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, third.task(":downstream:assembleDown")?.outcome)
    }

    @Test
    fun `opted-in TestBuild declares only individual JUnit XMLs and supports shared reportsDir`(
        @TempDir tempDir: File
    ) {
        val projectDir = tempDir.canonicalFile
        val modules = TestModules(projectDir)
        modules.solution("t1.sol")
        modules.solution("t2.sol")
        val buildSolution =
            writeCustomBuildSolution(
                projectDir,
                "tests.build",
                listOf(
                    testBuildProjectDeps(
                        name = "testsA",
                        listedModules = listOf(listedSolution("t1.sol")),
                        testReports =
                            listOf(
                                BuildTestReportDeps(
                                    PathSpec.Relative("../build/test-reports"),
                                    OpenTestReportMode.LEGACY,
                                )
                            ),
                    ),
                    testBuildProjectDeps(
                        name = "testsB",
                        listedModules = listOf(listedSolution("t2.sol")),
                        testReports =
                            listOf(
                                BuildTestReportDeps(
                                    PathSpec.Relative("../build/test-reports"),
                                    OpenTestReportMode.LEGACY,
                                )
                            ),
                    ),
                ),
            )
        projectDir.resolve("t1.sol/source_gen/T1.java").apply { parentFile.mkdirs() }.writeText("class T1 {}")
        projectDir.resolve("t2.sol/source_gen/T2.java").apply { parentFile.mkdirs() }.writeText("class T2 {}")
        projectDir.resolve("fake-mps/lib/mps.jar").apply { parentFile.mkdirs() }.writeText("mps")
        writeTestAntScript(projectDir.resolve("testsA.xml"), "testsA")
        writeTestAntScript(projectDir.resolve("testsB.xml"), "testsB")

        writeAntTestGradleBuild(
            projectDir,
            projectName = "test-tracking",
            imports = listOf("com.specificlanguages.mps.TestBuild"),
            body =
                """
                mps {
                    builds {
                        create<TestBuild>("testsA") {
                            buildSolutionDescriptor = file("${buildSolution.relativeTo(projectDir).invariantSeparatorsPath}")
                            antBuildScript = layout.projectDirectory.file("testsA.xml")
                            artifactsDirectory = layout.buildDirectory.dir("artifacts/testsA")
                        }
                        create<TestBuild>("testsB") {
                            buildSolutionDescriptor = file("${buildSolution.relativeTo(projectDir).invariantSeparatorsPath}")
                            antBuildScript = layout.projectDirectory.file("testsB.xml")
                            artifactsDirectory = layout.buildDirectory.dir("artifacts/testsB")
                        }
                    }
                    makeModulesSeparately()
                }

                tasks.register("printOutputs") {
                    val checkA = tasks.named("checkTestsA")
                    doLast {
                        println("checkAOutputs=" + checkA.get().outputs.files.files.map { it.relativeTo(projectDir).invariantSeparatorsPath }.sorted())
                    }
                }
                """,
        )

        val outputsResult = runner(projectDir, "printOutputs").build()
        assertThat(
            outputsResult.output,
            containsString(
                "checkAOutputs=[build/test-reports/TEST-junit-jupiter-testsA.xml, build/test-reports/TEST-junit-vintage-testsA.xml]"
            ),
        )
        assertThat(outputsResult.output, not(containsString("artifacts/testsA")))

        val exclusions =
            arrayOf(
                "test",
                "-x",
                "generateAntBuildScripts",
                "-x",
                "make_t1.sol",
                "-x",
                "make_t2.sol",
                "--configuration-cache",
            )
        val first = runner(projectDir, *exclusions).build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":checkTestsA")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":checkTestsB")?.outcome)
        assertTrue(projectDir.resolve("build/test-reports/TEST-junit-jupiter-testsA.xml").isFile)
        assertFalse(projectDir.resolve("build/test-reports/TEST-junit-vintage-testsA.xml").exists())

        // Second run: both check tasks are UP-TO-DATE even though vintage XML was not produced and reportsDir is
        // shared.
        val second = runner(projectDir, *exclusions).build()
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":checkTestsA")?.outcome)
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":checkTestsB")?.outcome)

        // Editing t1.sol invalidates only checkTestsA, leaving checkTestsB UP-TO-DATE.
        projectDir.resolve("t1.sol/source_gen/T1.java").writeText("class T1 { int x; }")
        val third = runner(projectDir, *exclusions).build()
        assertEquals(TaskOutcome.SUCCESS, third.task(":checkTestsA")?.outcome)
        assertEquals(TaskOutcome.UP_TO_DATE, third.task(":checkTestsB")?.outcome)
    }

    @Test
    fun `opted-in TestBuild without BuildAspect_MpsTestModules stays untracked and re-runs every time`(
        @TempDir tempDir: File
    ) {
        val projectDir = tempDir.canonicalFile
        val modules = TestModules(projectDir)
        modules.solution("t.sol")
        val buildSolution =
            writeCustomBuildSolution(
                projectDir,
                "tests.build",
                listOf(testBuildProjectDeps(name = "tests", listedModules = listOf(listedSolution("t.sol")))),
            )
        projectDir.resolve("fake-mps/lib/mps.jar").apply { parentFile.mkdirs() }.writeText("mps")
        writeTestAntScript(projectDir.resolve("tests.xml"), "tests")

        writeAntTestGradleBuild(
            projectDir,
            projectName = "test-no-aspect",
            imports = listOf("com.specificlanguages.mps.TestBuild"),
            body =
                """
                mps {
                    builds {
                        create<TestBuild>("tests") {
                            buildSolutionDescriptor = file("${buildSolution.relativeTo(projectDir).invariantSeparatorsPath}")
                            antBuildScript = layout.projectDirectory.file("tests.xml")
                            artifactsDirectory = layout.buildDirectory.dir("artifacts/tests")
                        }
                    }
                    makeModulesSeparately()
                }
                """,
        )

        val first = runner(projectDir, "checkTests", "-x", "generateAntBuildScripts", "-x", "make_t.sol").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":checkTests")?.outcome)
        val second = runner(projectDir, "checkTests", "-x", "generateAntBuildScripts", "-x", "make_t.sol").build()
        assertEquals(TaskOutcome.SUCCESS, second.task(":checkTests")?.outcome)
    }

    @Test
    fun `bundledDependencies resolve task runs before assembleMain for listed stub module`(@TempDir tempDir: File) {
        val projectDir = tempDir.canonicalFile
        val modules = TestModules(projectDir)
        modules.solution("stub.sol", compile = "ext", javaLibraries = listOf("lib"))
        val buildSolution =
            writeCustomBuildSolution(
                projectDir,
                "my.build",
                listOf(mainBuildProjectDeps(name = "main", listedModules = listOf(listedSolution("stub.sol")))),
            )
        projectDir.resolve("raw-libs/dep.jar").apply { parentFile.mkdirs() }.writeText("dep-v1")
        projectDir.resolve("fake-mps/lib/mps.jar").apply { parentFile.mkdirs() }.writeText("mps")
        writeAssembleAntScript(projectDir.resolve("main.xml"))

        writeSingleMainBuildGradle(
            projectDir,
            projectName = "bundled-deps-assemble",
            buildSolution = buildSolution,
            extraMpsBody =
                """
                bundledDependencies {
                    create("stubLibs") {
                        destinationDir = layout.projectDirectory.dir("stub.sol/lib")
                        dependency(files("raw-libs/dep.jar"))
                    }
                    create("unrelatedLibs") {
                        destinationDir = layout.projectDirectory.dir("other.sol/lib")
                        dependency(files("raw-libs/dep.jar"))
                    }
                }
                """,
        )

        val first = runner(projectDir, "assembleMain", "-x", "generateAntBuildScripts", "--configuration-cache").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":resolveStubLibs")?.outcome)
        assertNull(first.task(":resolveUnrelatedLibs"))
        assertEquals(TaskOutcome.SUCCESS, first.task(":assembleMain")?.outcome)
        assertTrue(projectDir.resolve("stub.sol/lib/dep.jar").isFile)

        val second =
            runner(projectDir, "assembleMain", "-x", "generateAntBuildScripts", "--configuration-cache").build()
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":assembleMain")?.outcome)
    }

    @Test
    fun `warns once per unknown concept without disabling tracking and ignoreBuildConcepts silences it`(
        @TempDir tempDir: File
    ) {
        val projectDir = tempDir.canonicalFile
        val modules = TestModules(projectDir)
        modules.solution("my.sol")
        val buildSolution =
            writeCustomBuildSolution(
                projectDir,
                "my.build",
                listOf(
                    mainBuildProjectDeps(
                        name = "main",
                        listedModules = listOf(listedSolution("my.sol")),
                        unknownConcepts = listOf("com.example.custom.structure.CustomPlugin"),
                    )
                ),
            )
        projectDir.resolve("fake-mps/lib/mps.jar").apply { parentFile.mkdirs() }.writeText("mps")
        writeAssembleAntScript(projectDir.resolve("main.xml"))

        writeSingleMainBuildGradle(projectDir, projectName = "unknown-concepts", buildSolution = buildSolution)

        val first = runner(projectDir, "assembleMain", "-x", "generateAntBuildScripts", "-x", "make_my.sol").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":assembleMain")?.outcome)
        val pluginWarnings = first.output.lines().count { it.contains("com.example.custom.structure.CustomPlugin") }
        assertEquals(1, pluginWarnings, "Unknown concept should be warned once:\n${first.output}")

        val second = runner(projectDir, "assembleMain", "-x", "generateAntBuildScripts", "-x", "make_my.sol").build()
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":assembleMain")?.outcome)

        writeSingleMainBuildGradle(
            projectDir,
            projectName = "unknown-concepts",
            buildSolution = buildSolution,
            extraMpsBody = """caching { ignoreBuildConcepts("com.example.custom.structure.CustomPlugin") }""",
        )

        val silenced = runner(projectDir, "assembleMain", "-x", "generateAntBuildScripts", "-x", "make_my.sol").build()
        assertEquals(TaskOutcome.UP_TO_DATE, silenced.task(":assembleMain")?.outcome)
        assertThat(silenced.output, not(containsString("com.example.custom.structure.CustomPlugin")))
    }

    @Test
    fun `ignoreBuildConcepts validates non-blank names and call order`(@TempDir tempDir: File) {
        val workDir = tempDir.canonicalFile
        val modules = TestModules(workDir)
        val sol = modules.solution("a")
        val buildSolution = modules.buildSolution(buildProjects = mapOf("main" to listOf(sol)))

        val project = pluginProject(workDir)
        mpsBuilds(project).create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(buildSolution)
            antBuildScript.set(workDir.resolve("main.xml"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }

        assertThrows<GradleException> { mps(project).caching { ignoreBuildConcepts("   ") } }

        mps(project).caching { ignoreBuildConcepts("com.example.Foo") }
        mps(project).caching { ignoreBuildConcepts("com.example.Bar") }
        mps(project).makeModulesSeparately()
        assertThrows<GradleException> { mps(project).caching { ignoreBuildConcepts("com.example.Late") } }
    }

    @Test
    fun `non-opted-in builds do not declare assemble or check outputs and re-run every time`(@TempDir tempDir: File) {
        val projectDir = tempDir.canonicalFile
        val modules = TestModules(projectDir)
        modules.solution("my.sol")
        val buildSolution =
            writeCustomBuildSolution(
                projectDir,
                "my.build",
                listOf(mainBuildProjectDeps(name = "main", listedModules = listOf(listedSolution("my.sol")))),
            )
        projectDir.resolve("fake-mps/lib/mps.jar").apply { parentFile.mkdirs() }.writeText("mps")
        writeAssembleAntScript(projectDir.resolve("main.xml"))

        writeSingleMainBuildGradle(
            projectDir,
            projectName = "non-opted-in",
            buildSolution = buildSolution,
            makeModulesSeparatelyBlock = "",
        )

        val first = runner(projectDir, "assembleMain", "-x", "generateAntBuildScripts", "-x", "antGenerateMain").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":assembleMain")?.outcome)
        val second =
            runner(projectDir, "assembleMain", "-x", "generateAntBuildScripts", "-x", "antGenerateMain").build()
        assertEquals(TaskOutcome.SUCCESS, second.task(":assembleMain")?.outcome)
    }

    @Test
    fun `ignoreBuildConcepts works in Groovy DSL`(@TempDir tempDir: File) {
        val projectDir = tempDir.canonicalFile
        val modules = TestModules(projectDir)
        modules.solution("my.sol")
        val buildSolution =
            writeCustomBuildSolution(
                projectDir,
                "my.build",
                listOf(
                    mainBuildProjectDeps(
                        name = "main",
                        listedModules = listOf(listedSolution("my.sol")),
                        unknownConcepts = listOf("com.example.custom.structure.CustomPlugin"),
                    )
                ),
            )
        projectDir.resolve("fake-mps/lib/mps.jar").apply { parentFile.mkdirs() }.writeText("mps")
        writeAssembleAntScript(projectDir.resolve("main.xml"))

        projectDir
            .resolve("settings.gradle")
            .writeText(
                """
                rootProject.name = 'groovy-ignore-concepts'
                dependencyResolutionManagement {
                    repositories {
                        mavenCentral()
                    }
                }
                """
                    .trimIndent()
            )
        projectDir
            .resolve("build.gradle")
            .writeText(
                """
                plugins {
                    id 'java-base'
                    id 'com.specificlanguages.mps'
                }

                configurations { antLibraries }
                dependencies {
                    antLibraries 'org.apache.ant:ant-launcher:$ANT_VERSION'
                    antLibraries 'org.apache.ant:ant:$ANT_VERSION'
                }

                mps {
                    mpsHome = layout.projectDirectory.dir('fake-mps')
                    javaLauncher = javaToolchains.launcherFor { }
                    antClasspath.from(configurations.antLibraries)

                    builds {
                        main(com.specificlanguages.mps.MainBuild) {
                            buildSolutionDescriptor = file('${buildSolution.relativeTo(projectDir).invariantSeparatorsPath}')
                            antBuildScript = layout.projectDirectory.file('main.xml')
                            artifactsDirectory = layout.buildDirectory.dir('artifacts/main')
                        }
                    }

                    caching {
                        ignoreBuildConcepts 'com.example.custom.structure.CustomPlugin'
                    }

                    makeModulesSeparately()
                }
                """
                    .trimIndent()
            )

        val result = runner(projectDir, "assembleMain", "-x", "generateAntBuildScripts", "-x", "make_my.sol").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":assembleMain")?.outcome)
        assertThat(result.output, not(containsString("com.example.custom.structure.CustomPlugin")))
    }
}

private fun writeCustomBuildSolution(projectDir: File, name: String, buildProjects: List<BuildProjectDeps>): File {
    val descriptor = projectDir.resolve("$name/$name.msd")
    writeSolutionDescriptor(descriptor, name)
    writeSolutionDeps(descriptor, name, buildProjects)
    return descriptor
}

private fun listedSolution(name: String): ListedModuleDeps =
    ListedModuleDeps(
        ModuleId(name),
        name,
        ListedModuleKind.SOLUTION,
        PathSpec.Relative("../$name/$name.msd"),
        emptyList(),
    )

private fun mainBuildProjectDeps(
    name: String,
    listedModules: List<ListedModuleDeps>,
    useMakeTask: Boolean = false,
    buildInputs: List<BuildInputDeps> = emptyList(),
    unknownConcepts: List<String> = emptyList(),
): BuildProjectDeps =
    BuildProjectDeps(
        name,
        "../$name.xml",
        useMakeTask,
        null,
        null,
        emptyMap(),
        listedModules,
        buildInputs,
        emptyList(),
        unknownConcepts,
    )

private fun testBuildProjectDeps(
    name: String,
    listedModules: List<ListedModuleDeps>,
    testReports: List<BuildTestReportDeps> = emptyList(),
): BuildProjectDeps =
    BuildProjectDeps(
        name,
        "../$name.xml",
        false,
        null,
        null,
        emptyMap(),
        listedModules,
        emptyList(),
        testReports,
        emptyList(),
    )

private fun writeSingleMainBuildGradle(
    projectDir: File,
    projectName: String,
    buildSolution: File,
    makeModulesSeparatelyBlock: String = "makeModulesSeparately()",
    extraMpsBody: String = "",
    extraTopLevel: String = "",
) {
    writeAntTestGradleBuild(
        projectDir,
        projectName = projectName,
        imports = listOf("com.specificlanguages.mps.MainBuild"),
        body =
            """
            mps {
                builds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("${buildSolution.relativeTo(projectDir).invariantSeparatorsPath}")
                        antBuildScript = layout.projectDirectory.file("main.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }
                $extraMpsBody
                $makeModulesSeparatelyBlock
            }
            $extraTopLevel
            """,
    )
}

private fun writeSubprojectBuildGradle(
    dir: File,
    buildName: String,
    buildSolution: File,
    dependenciesBlock: String = "",
) {
    dir.resolve("build.gradle.kts")
        .writeText(
            """
            import com.specificlanguages.mps.MainBuild

            plugins {
                `java-base`
                id("com.specificlanguages.mps")
            }

            ${antClasspathBuildScript("""mpsHome = layout.projectDirectory.dir("fake-mps")""")}

            $dependenciesBlock

            mps {
                builds {
                    create<MainBuild>("$buildName") {
                        buildSolutionDescriptor = file("${buildSolution.relativeTo(dir).invariantSeparatorsPath}")
                        antBuildScript = layout.projectDirectory.file("$buildName.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/$buildName")
                    }
                }
                makeModulesSeparately()
            }
            """
                .trimIndent()
        )
}

private fun writeAssembleAntScript(file: File, contentFile: String? = null) {
    val body =
        if (contentFile != null) {
            """<copy file="${'$'}{basedir}/$contentFile" tofile="${'$'}{build.layout}/artifact.txt" overwrite="true" />"""
        } else {
            """<echo file="${'$'}{build.layout}/artifact.txt" message="ok" />"""
        }
    file.writeText(
        """
            <project name="${file.nameWithoutExtension}" basedir=".">
                <target name="generate" />
                <target name="clean">
                    <delete dir="${'$'}{build.layout}" />
                </target>
                <target name="assemble">
                    <mkdir dir="${'$'}{build.layout}" />
                    $body
                </target>
            </project>
            """
            .trimIndent()
    )
}

private fun writeTestAntScript(file: File, buildName: String) {
    file.writeText(
        """
            <project name="$buildName" basedir=".">
                <target name="generate" />
                <target name="clean">
                    <delete dir="${'$'}{build.layout}" />
                </target>
                <target name="check">
                    <mkdir dir="${'$'}{basedir}/build/test-reports" />
                    <echo file="${'$'}{basedir}/build/test-reports/TEST-junit-jupiter-$buildName.xml" message="&lt;testsuite/&gt;" />
                </target>
            </project>
            """
            .trimIndent()
    )
}
