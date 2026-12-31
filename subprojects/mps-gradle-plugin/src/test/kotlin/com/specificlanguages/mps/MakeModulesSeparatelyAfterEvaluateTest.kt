package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.scenario.BuildModelXml
import com.specificlanguages.mps.scenario.FakeMps
import java.io.File
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class MakeModulesSeparatelyAfterEvaluateTest {

    @Test
    fun `convention-style afterEvaluate makeModulesSeparately supports layered caching, published overrides, pathVariables, and cross-project variants`(
        @TempDir rootDir: File
    ) {
        val workDir = rootDir.canonicalFile
        workDir.resolve("settings.gradle.kts").writeText("""include("upstream", "downstream")""")

        val docId = "2374bc90-7e37-41f1-a9c4-c2e35194c36a"
        val pubSolId = "4078ebaa-02fd-430a-ab03-975592a2372c"
        val exampleSolId = "5078ebaa-02fd-430a-ab03-975592a2372d"

        val upstreamDir = workDir.resolve("upstream").apply { mkdirs() }
        val upstreamModules = TestModules(upstreamDir)
        val doc = upstreamModules.language("doc", id = docId)
        val pubSol = upstreamModules.solution("pubSol", id = pubSolId, usedLanguages = listOf(docId))
        val exampleSol = upstreamModules.solution("exampleSol", id = exampleSolId)

        val upstreamBuildSol = upstreamDir.resolve("solutions/build/build.msd")
        writeBuildSolutionModelAndDeps(
            upstreamBuildSol,
            "upstream-build",
            modelId = "r:11111111-1111-1111-1111-111111111111",
            projects =
                listOf(
                    BuildModelXml.MpsBuildProject(
                        id = "pPub",
                        name = "pub",
                        antBuildScript = "pub.xml",
                        folderMacros = listOf("code.root"),
                        modules =
                            listOf(
                                BuildModelXml.ListedModule(
                                    id = docId,
                                    name = "doc",
                                    kind = BuildModelXml.ListedModule.Kind.LANGUAGE,
                                    descriptorPath = doc.relativeTo(upstreamDir).invariantSeparatorsPath,
                                    folderMacro = "code.root",
                                ),
                                BuildModelXml.ListedModule(
                                    id = pubSolId,
                                    name = "pubSol",
                                    kind = BuildModelXml.ListedModule.Kind.SOLUTION,
                                    descriptorPath = pubSol.relativeTo(upstreamDir).invariantSeparatorsPath,
                                    folderMacro = "code.root",
                                ),
                            ),
                    ),
                    BuildModelXml.MpsBuildProject(
                        id = "pExamples",
                        name = "examples",
                        antBuildScript = "examples.xml",
                        folderMacros = listOf("code.root"),
                        modules =
                            listOf(
                                BuildModelXml.ListedModule(
                                    id = exampleSolId,
                                    name = "exampleSol",
                                    kind = BuildModelXml.ListedModule.Kind.SOLUTION,
                                    descriptorPath = exampleSol.relativeTo(upstreamDir).invariantSeparatorsPath,
                                    folderMacro = "code.root",
                                )
                            ),
                    ),
                ),
        )

        upstreamDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild
                import com.specificlanguages.mps.MakeModuleCycle
                import com.specificlanguages.mps.MpsExtension
                import org.gradle.api.Plugin
                import org.gradle.api.Project
                import org.gradle.jvm.toolchain.JavaToolchainService

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps") apply false
                }

                class MpsConventions : Plugin<Project> {
                    override fun apply(target: Project) {
                        target.pluginManager.apply("com.specificlanguages.mps")
                        val mps = target.extensions.getByType(MpsExtension::class.java)
                        val toolchains = target.extensions.getByType(JavaToolchainService::class.java)
                        mps.mpsHome.set(target.layout.projectDirectory.dir("fake-mps"))
                        mps.javaLauncher.set(toolchains.launcherFor { })
                        mps.caching {
                            extraOutputs {
                                language("$docId(doc)") { directory("doc_gen") }
                            }
                        }
                        target.afterEvaluate {
                            mps.makeModulesSeparately()
                        }
                    }
                }

                apply<MpsConventions>()

                val mps = extensions.getByType(MpsExtension::class.java)

                // Subproject-specific configuration after the convention plugin:
                dependencies { add("mpsMakeWorker", files()) }

                mps.buildsFromBuildSolutions("solutions/build/build.msd")
                mps.builds {
                    named<MainBuild>("examples") {
                        published = false
                    }
                }
                mps.pathVariables.put("code.root", projectDir)
                mps.caching {
                    extraOutputs {
                        module("$pubSolId(pubSol)") { directory("extra_out") }
                    }
                }

                tasks.register("inspectUpstream") {
                    val makePubSol = tasks.named<MakeModuleCycle>("make_pubSol")
                    val variantNames = provider {
                        configurations.named("apiElements").get().outgoing.variants.names.filter {
                            it.startsWith("mpsModule_")
                        }.sorted()
                    }
                    val root = projectDir
                    doLast {
                        println("variants=" + variantNames.get())
                        println("extraPaths=" + makePubSol.get().inputs.properties["extraOutputPathsByModule"])
                        println(
                            "outputs=" +
                                makePubSol.get().outputs.files.files
                                    .map { it.relativeTo(root).invariantSeparatorsPath }
                                    .sorted()
                        )
                    }
                }
                """
                    .trimIndent()
            )

        val downstreamDir = workDir.resolve("downstream").apply { mkdirs() }
        val downstreamModules = TestModules(downstreamDir)
        val app = downstreamModules.solution("app", dependencies = listOf(pubSolId))
        val downstreamBuildSol =
            downstreamModules.buildSolution("downstream", buildProjects = mapOf("main" to listOf(app)))

        downstreamDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MakeModuleCycle

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                mps {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    javaLauncher = javaToolchains.launcherFor { }
                }
                afterEvaluate {
                    mps.makeModulesSeparately()
                }

                dependencies {
                    mpsMakeWorker(files())
                    api(project(":upstream"))
                }

                mps {
                    buildsFromBuildSolutions("${downstreamBuildSol.relativeTo(downstreamDir).invariantSeparatorsPath}")
                }

                tasks.register("inspectDownstream") {
                    val makeApp = tasks.named<MakeModuleCycle>("make_app")
                    val root = rootDir
                    doLast {
                        println(
                            "dependencyOutputs=" +
                                makeApp.get().inputs.files.files
                                    .filter { it.startsWith(root) }
                                    .map { it.relativeTo(root).invariantSeparatorsPath }
                                    .sorted()
                        )
                    }
                }
                """
                    .trimIndent()
            )

        val dryRun = runner(workDir, ":downstream:make_app", "--dry-run", *ISOLATED_PROJECTS_ARGS).build()
        val dryRunLines = dryRun.output.lines()
        assertThat(dryRunLines, hasItems(":upstream:make_doc SKIPPED", ":upstream:make_pubSol SKIPPED"))
        assertThat(dryRunLines, not(hasItem(":upstream:assemblePub SKIPPED")))
        assertThat(dryRunLines, not(hasItem(":upstream:make_exampleSol SKIPPED")))

        val dryRunCached = runner(workDir, ":downstream:make_app", "--dry-run", *ISOLATED_PROJECTS_ARGS).build()
        assertThat(dryRunCached.output, containsString("Reusing configuration cache."))

        val upstreamInspect = runner(workDir, ":upstream:inspectUpstream", "--warning-mode=fail").build().output.lines()
        assertThat(
            upstreamInspect,
            hasItem("variants=[mpsModule_$docId, mpsModule_${docId}-generator, mpsModule_$pubSolId]"),
        )
        assertThat(upstreamInspect, not(hasItem(containsString(exampleSolId))))
        assertThat(upstreamInspect, hasItem("extraPaths={$pubSolId=[doc_gen, extra_out]}"))
        assertThat(upstreamInspect, hasItem(containsString("pubSol/doc_gen")))
        assertThat(upstreamInspect, hasItem(containsString("pubSol/extra_out")))

        val downstreamInspect =
            runner(
                    workDir,
                    ":downstream:inspectDownstream",
                    "-x",
                    ":upstream:make_doc",
                    "-x",
                    ":upstream:make_pubSol",
                    "-x",
                    ":downstream:make_app",
                )
                .build()
                .output
                .lines()
        assertThat(downstreamInspect, hasItem(containsString("upstream/pubSol/doc_gen")))
        assertThat(downstreamInspect, hasItem(containsString("upstream/pubSol/extra_out")))
    }

    @Test
    fun `afterEvaluate makeModulesSeparately fails fast when deps files are missing unless disabled via property`(
        @TempDir rootDir: File
    ) {
        val projectDir = rootDir.canonicalFile
        projectDir.resolve(".mps").mkdirs()
        writeBuildSolutionModel(
            projectDir.resolve("solutions/build/build.msd"),
            "build",
            modelId = "r:22222222-2222-2222-2222-222222222222",
            projects = listOf(BuildModelXml.MpsBuildProject(name = "main")),
        )
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "bootstrap"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                mps {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    javaLauncher = javaToolchains.launcherFor { }
                }
                afterEvaluate {
                    mps.makeModulesSeparately()
                }

                dependencies {
                    mpsMakeWorker(files())
                    executeGenerators(files())
                }

                mps {
                    buildsFromBuildSolutions("solutions/build/build.msd")
                    pathVariables.put("code.root", projectDir)
                }
                """
                    .trimIndent()
            )

        for (task in listOf("help", "generateAntBuildScripts", "assemble", "test")) {
            val failure = runner(projectDir, task, "--configuration-cache").buildAndFail()
            assertNull(failure.task(":setup"), "Expected configuration to fail before running tasks for $task")
            assertThat(failure.output, containsString("Missing module deps file(s)"))
            assertThat(failure.output, containsString("build.msd.deps.json"))
            assertThat(failure.output, containsString("updateModuleDeps -Pmps.makeModulesSeparately=false"))
        }

        for (explicitTrue in listOf("true", " TRUE ")) {
            val failure = runner(projectDir, "help", "-Pmps.makeModulesSeparately=$explicitTrue").buildAndFail()
            assertThat(failure.output, containsString("Missing module deps file(s)"))
        }

        val invalidProp = runner(projectDir, "help", "-Pmps.makeModulesSeparately=maybe").buildAndFail()
        assertThat(invalidProp.output, containsString("mps.makeModulesSeparately"))
        assertThat(invalidProp.output, containsString("maybe"))

        val updateDryRun =
            runner(
                    projectDir,
                    "updateModuleDeps",
                    "-Pmps.makeModulesSeparately=false",
                    "--dry-run",
                    *ISOLATED_PROJECTS_ARGS,
                )
                .build()
        assertThat(updateDryRun.output.lines(), hasItem(":updateModuleDeps SKIPPED"))

        val updateDryRunCached =
            runner(
                    projectDir,
                    "updateModuleDeps",
                    "-Pmps.makeModulesSeparately=false",
                    "--dry-run",
                    *ISOLATED_PROJECTS_ARGS,
                )
                .build()
        assertThat(updateDryRunCached.output, containsString("Reusing configuration cache."))
        assertThat(updateDryRunCached.output.lines(), hasItem(":updateModuleDeps SKIPPED"))

        val updateDryRunTrimmed =
            runner(
                    projectDir,
                    "updateModuleDeps",
                    "-Pmps.makeModulesSeparately= FALSE ",
                    "--dry-run",
                    *ISOLATED_PROJECTS_ARGS,
                )
                .build()
        assertThat(updateDryRunTrimmed.output.lines(), hasItem(":updateModuleDeps SKIPPED"))

        val antFallback =
            runner(projectDir, "generate", "-Pmps.makeModulesSeparately=false", "--dry-run").build().output.lines()
        assertThat(
            antFallback,
            hasItems(
                ":makeBuildSolutionsUsingBackend SKIPPED",
                ":generateAntBuildScripts SKIPPED",
                ":antGenerateMain SKIPPED",
            ),
        )
        assertThat(antFallback, not(hasItem(":makeBuildSolutionsUsingWorker SKIPPED")))
    }

    @Test
    fun `mutating published after makeModulesSeparately fails loudly`(@TempDir rootDir: File) {
        val projectDir = rootDir.canonicalFile
        val modules = TestModules(projectDir)
        modules.buildSolution(buildProjects = mapOf("main" to listOf(modules.solution("sol"))))
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "locked-published"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                mps {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    javaLauncher = javaToolchains.launcherFor { }
                    buildsFromBuildSolutions("build/build.msd")
                    makeModulesSeparately()
                    builds {
                        named<MainBuild>("main") {
                            published = false
                        }
                    }
                }
                """
                    .trimIndent()
            )

        val failure = runner(projectDir, "help").buildAndFail()
        assertThat(
            failure.output,
            containsString("The value for property 'published' is final and cannot be changed any further."),
        )
    }

    @Test
    fun `eagerly realizing generateAntBuildScripts before afterEvaluate makeModulesSeparately succeeds and runs cacheable makeBuildSolutionsUsingWorker`(
        @TempDir rootDir: File
    ) {
        val projectDir = rootDir.canonicalFile
        val modules = TestModules(projectDir)
        modules.buildSolution(buildProjects = mapOf("main" to listOf(modules.solution("sol"))))
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "eager-generate-scripts"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                afterEvaluate { mps.makeModulesSeparately() }

                dependencies {
                    mpsMakeWorker(files("${FakeMps.workerJar.invariantSeparatorsPath}"))
                    executeGenerators(files())
                }

                mps {
                    mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                    javaLauncher = javaToolchains.launcherFor { }
                    buildsFromBuildSolutions("build/build.msd")
                }

                tasks.named("generateAntBuildScripts").get()
                """
                    .trimIndent()
            )

        val first = runner(projectDir, ":generateAntBuildScripts").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":makeBuildSolutionsUsingWorker")?.outcome)
        assertNull(first.task(":makeBuildSolutionsUsingBackend"))

        val second = runner(projectDir, ":generateAntBuildScripts").build()
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":makeBuildSolutionsUsingWorker")?.outcome)
        assertNull(second.task(":makeBuildSolutionsUsingBackend"))
    }
}
