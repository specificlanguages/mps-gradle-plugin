package com.specificlanguages.mps

import com.specificlanguages.mps.deps.ModuleDepsFile
import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.scenario.BuildModelXml
import com.specificlanguages.mps.scenario.MpsJsonFixture
import com.specificlanguages.mps.scenario.buildModelXml
import java.io.File
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class BuildsFromBuildSolutionsTest {

    @Test
    fun `derives mps-json builds and dependencies from build solutions without makeModulesSeparately`(
        @TempDir projectDir: File
    ) {
        MpsJsonFixture.directory.copyRecursively(projectDir)
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "mps-json"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins { id("com.specificlanguages.mps") }

                mps {
                    buildsFromBuildSolutions(
                        "solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd",
                        "solutions/com.specificlanguages.json.build.common/com.specificlanguages.json.build.common.msd",
                    )
                }

                tasks.register("inspectBuilds") {
                    val summary = provider {
                        mps.builds.sortedBy { it.name }.map { build ->
                            val kind = if (build is MainBuild) "MainBuild" else "TestBuild"
                            val published = (build as? MainBuild)?.published?.orNull
                            val deps = build.dependencies.get().map { it.name }.sorted()
                            listOf(
                                build.name,
                                kind,
                                published.toString(),
                                build.mpsProjectDirectory.get().asFile.canonicalPath,
                                build.buildSolutionDescriptor.get().asFile.canonicalPath,
                                build.antBuildScript.get().asFile.canonicalPath,
                                build.artifactsDirectory.get().asFile.canonicalPath,
                                deps.joinToString(","),
                            ).joinToString("|")
                        }
                    }
                    doLast { summary.get().forEach(::println) }
                }
                """
                    .trimIndent()
            )

        val result = runner(projectDir, "inspectBuilds", "--warning-mode=fail").build()
        val root = projectDir.canonicalFile
        assertThat(
            result.output.lines(),
            hasItems(
                listOf(
                        "com.specificlanguages.json",
                        "MainBuild",
                        "true",
                        root.path,
                        root
                            .resolve("solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd")
                            .path,
                        root.resolve("build.xml").path,
                        root.resolve("build/artifacts/com.specificlanguages.json").path,
                        "com.specificlanguages.json.common",
                    )
                    .joinToString("|"),
                listOf(
                        "com.specificlanguages.json.common",
                        "MainBuild",
                        "true",
                        root.path,
                        root
                            .resolve(
                                "solutions/com.specificlanguages.json.build.common/com.specificlanguages.json.build.common.msd"
                            )
                            .path,
                        root.resolve("build-common.xml").path,
                        root.resolve("build/artifacts/com.specificlanguages.json.common").path,
                        "",
                    )
                    .joinToString("|"),
            ),
        )
    }

    @Test
    fun `derives MainBuild and TestBuild from same model with scriptsDir and ignores external targets`(
        @TempDir projectDir: File
    ) {
        projectDir.resolve(".mps").mkdirs()
        writeBuildSolutionModelAndDeps(
            projectDir.resolve("solutions/build/build.msd"),
            "build",
            modelId = "r:11111111-1111-1111-1111-111111111111",
            imports = mapOf("mps" to "r:874d959d-e3b4-4d04-b931-ca849af130dd(jetbrains.mps.ide.build)"),
            projects =
                listOf(
                    BuildModelXml.MpsBuildProject(
                        id = "pMain",
                        name = "main.build",
                        scriptsDir = "build/scripts",
                        antBuildScript = "custom.xml",
                    ),
                    BuildModelXml.MpsBuildProject(
                        id = "pTests",
                        name = "tests.build",
                        moduleTestsPlugin = true,
                        dependencies =
                            listOf(
                                BuildModelXml.Dependency.SameModel("pMain"),
                                BuildModelXml.Dependency.ExternalBuildProject("mps:3IKDaVZmzS6"),
                                BuildModelXml.Dependency.ExternalLayout("mps:6eCuTcwOnJO"),
                            ),
                    ),
                ),
        )
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "multi-root"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins { id("com.specificlanguages.mps") }
                mps { buildsFromBuildSolutions(file("solutions/build/build.msd")) }
                tasks.register("inspect") {
                    val info = provider {
                        mps.builds.sortedBy { it.name }.map { b ->
                            val kind = if (b is MainBuild) "MainBuild" else "TestBuild"
                            "${'$'}{b.name}:${'$'}kind:${'$'}{b.antBuildScript.get().asFile.canonicalPath}:${'$'}{b.dependencies.get().map { it.name }}"
                        }
                    }
                    doLast { info.get().forEach(::println) }
                }
                """
                    .trimIndent()
            )

        val result = runner(projectDir, "inspect", "--warning-mode=fail").build()
        val root = projectDir.canonicalFile
        assertThat(
            result.output.lines(),
            hasItems(
                "main.build:MainBuild:${root.resolve("build/scripts/custom.xml").path}:[]",
                "tests.build:TestBuild:${root.resolve("build.xml").path}:[main.build]",
            ),
        )
    }

    @Test
    fun `finds nearest mpsProjectDirectory capped at settingsDirectory`(@TempDir outerDir: File) {
        outerDir.resolve(".mps").mkdirs()
        val settingsDir = outerDir.resolve("repo").apply { mkdirs() }
        settingsDir
            .resolve("settings.gradle.kts")
            .writeText(
                """
                rootProject.name = "cap-test"
                include("withMps", "withoutMps")
                """
                    .trimIndent()
            )

        val withMps = settingsDir.resolve("withMps")
        withMps.resolve("mps-root/.mps").mkdirs()
        writeBuildSolutionModelAndDeps(
            withMps.resolve("mps-root/solutions/build/build.msd"),
            "with-mps-build",
            modelId = "r:22222222-2222-2222-2222-222222222222",
            projects = listOf(BuildModelXml.MpsBuildProject(name = "withMps")),
        )
        withMps
            .resolve("build.gradle.kts")
            .writeText(
                """
                plugins { id("com.specificlanguages.mps") }
                mps { buildsFromBuildSolutions("mps-root/solutions/build/build.msd") }
                tasks.register("showDir") {
                    val dir = mps.builds.named("withMps").flatMap { it.mpsProjectDirectory }.map { it.asFile.canonicalPath }
                    doLast { println("withMps=" + dir.get()) }
                }
                """
                    .trimIndent()
            )

        val withoutMps = settingsDir.resolve("withoutMps")
        writeBuildSolutionModelAndDeps(
            withoutMps.resolve("solutions/build/build.msd"),
            "without-mps-build",
            modelId = "r:33333333-3333-3333-3333-333333333333",
            projects = listOf(BuildModelXml.MpsBuildProject(name = "withoutMps")),
        )
        withoutMps
            .resolve("build.gradle.kts")
            .writeText(
                """
                plugins { id("com.specificlanguages.mps") }
                mps { buildsFromBuildSolutions("solutions/build/build.msd") }
                tasks.register("showDir") {
                    val dir = mps.builds.named("withoutMps").flatMap { it.mpsProjectDirectory }.map { it.asFile.canonicalPath }
                    doLast { println("withoutMps=" + dir.get()) }
                }
                """
                    .trimIndent()
            )

        val result = runner(settingsDir, ":withMps:showDir", ":withoutMps:showDir").build()
        assertThat(
            result.output.lines(),
            hasItems(
                "withMps=${withMps.resolve("mps-root").canonicalPath}",
                "withoutMps=${withoutMps.canonicalPath}",
            ),
        )
    }

    @Test
    fun `allows configureEach, named overrides, appended dependsOn, and manual builds afterwards`(
        @TempDir projectDir: File
    ) {
        projectDir.resolve(".mps").mkdirs()
        writeBuildSolutionModelAndDeps(
            projectDir.resolve("solutions/build/build.msd"),
            "build",
            modelId = "r:44444444-4444-4444-4444-444444444444",
            projects =
                listOf(
                    BuildModelXml.MpsBuildProject(id = "pA", name = "alpha"),
                    BuildModelXml.MpsBuildProject(
                        id = "pB",
                        name = "beta",
                        dependencies = listOf(BuildModelXml.Dependency.SameModel("pA")),
                    ),
                ),
        )
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "overrides"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins { id("com.specificlanguages.mps") }
                mps {
                    builds {
                        configureEach { artifactsDirectory = layout.buildDirectory.dir("custom-artifacts/${'$'}name") }
                    }
                    buildsFromBuildSolutions("solutions/build/build.msd")
                    builds {
                        val manual = create<MainBuild>("manual") {
                            buildSolutionDescriptor = file("solutions/build/build.msd")
                            antBuildScript = layout.projectDirectory.file("manual.xml")
                        }
                        named<MainBuild>("alpha") { published = false }
                        named<MainBuild>("beta") { dependsOn(manual) }
                    }
                }
                tasks.register("inspect") {
                    val output = provider {
                        mps.builds.sortedBy { it.name }.map { b ->
                            val pub = (b as? MainBuild)?.published?.get()
                            "${'$'}{b.name}|${'$'}pub|${'$'}{b.artifactsDirectory.get().asFile.relativeTo(projectDir).invariantSeparatorsPath}|${'$'}{b.dependencies.get().map { it.name }.sorted()}"
                        }
                    }
                    doLast { output.get().forEach(::println) }
                }
                """
                    .trimIndent()
            )

        val result = runner(projectDir, "inspect").build()
        assertThat(
            result.output.lines(),
            hasItems(
                "alpha|false|build/custom-artifacts/alpha|[]",
                "beta|true|build/custom-artifacts/beta|[alpha, manual]",
                "manual|true|build/custom-artifacts/manual|[]",
            ),
        )
    }

    @Test
    fun `can be called before configuring pathVariables and without makeModulesSeparately`(@TempDir projectDir: File) {
        val sol = TestModules(projectDir).solution("sample.sol")
        writeBuildSolutionModelAndDeps(
            projectDir.resolve("build/build.msd"),
            "build",
            modelId = "r:55555555-5555-5555-5555-555555555555",
            projects =
                listOf(
                    BuildModelXml.MpsBuildProject(
                        id = "pMacro",
                        name = "macro.build",
                        folderMacros = listOf("code.root"),
                        modules =
                            listOf(
                                BuildModelXml.ListedModule(
                                    id = "sample.sol",
                                    name = "sample.sol",
                                    kind = BuildModelXml.ListedModule.Kind.SOLUTION,
                                    descriptorPath = sol.relativeTo(projectDir).invariantSeparatorsPath,
                                    folderMacro = "code.root",
                                )
                            ),
                    )
                ),
        )
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "macro-order"""")
        val buildFile = projectDir.resolve("build.gradle.kts")
        buildFile.writeText(
            """
            plugins {
                `java-base`
                id("com.specificlanguages.mps")
            }
            dependencies { mpsMakeWorker(files()) }
            mps {
                mpsHome = layout.projectDirectory.dir("fake-mps")
                javaLauncher = javaToolchains.launcherFor { }
                buildsFromBuildSolutions("build/build.msd")
            }
            """
                .trimIndent()
        )

        runner(projectDir, "tasks", "--all").build()

        buildFile.appendText("\nmps.pathVariables.put(\"code.root\", projectDir)\nmps.makeModulesSeparately()\n")
        val dryRun = runner(projectDir, "generate", "--dry-run").build()
        assertThat(dryRun.output, containsString(":make_sample.sol SKIPPED"))
    }

    @Test
    fun `supports Kotlin and Groovy DSL input types and generates expected task graph`(@TempDir rootDir: File) {
        val kotlinDir = rootDir.resolve("kotlin").apply { mkdirs() }
        val groovyDir = rootDir.resolve("groovy").apply { mkdirs() }
        listOf(kotlinDir, groovyDir).forEach { dir ->
            dir.resolve(".mps").mkdirs()
            val modules = TestModules(dir)
            modules.buildSolution(buildProjects = mapOf("main" to listOf(modules.solution("sol"))))
        }
        kotlinDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "k"""")
        groovyDir.resolve("settings.gradle").writeText("rootProject.name = 'g'")

        kotlinDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }
                dependencies { mpsMakeWorker(files()) }
                mps {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    javaLauncher = javaToolchains.launcherFor { }
                    buildsFromBuildSolutions(
                        layout.projectDirectory.file("build/build.msd"),
                        providers.provider { layout.projectDirectory.file("build/build.msd") },
                        file("build/build.msd"),
                        "build/build.msd",
                    )
                    builds { named<MainBuild>("main") { published = false } }
                    makeModulesSeparately()
                }
                """
                    .trimIndent()
            )
        groovyDir
            .resolve("build.gradle")
            .writeText(
                """
                plugins {
                    id 'java-base'
                    id 'com.specificlanguages.mps'
                }
                dependencies { mpsMakeWorker files() }
                mps {
                    mpsHome = layout.projectDirectory.dir('fake-mps')
                    javaLauncher = javaToolchains.launcherFor { }
                    buildsFromBuildSolutions layout.projectDirectory.file('build/build.msd'), 'build/build.msd'
                    builds { named('main') { published = false } }
                    makeModulesSeparately()
                }
                """
                    .trimIndent()
            )

        assertThat(
            runner(kotlinDir, "generate", "--dry-run", "--warning-mode=fail").build().output.lines(),
            hasItems(":make_sol SKIPPED", ":generateMain SKIPPED"),
        )
        assertThat(
            runner(groovyDir, "generate", "--dry-run", "--warning-mode=fail").build().output.lines(),
            hasItems(":make_sol SKIPPED", ":generateMain SKIPPED"),
        )
    }

    @Test
    fun `rejects invalid container state and invalid descriptor inputs`(@TempDir rootDir: File) {
        assertBuildsFromSolutionsFailsWithMessage(rootDir.resolve("afterMake"), "makeModulesSeparately") { dir ->
            writeBuildSolutionModelAndDeps(dir.resolve("b/b.msd"), "b")
            """
            plugins { id("com.specificlanguages.mps") }
            mps {
                makeModulesSeparately()
                buildsFromBuildSolutions("b/b.msd")
            }
            """
        }
        assertBuildsFromSolutionsFailsWithMessage(rootDir.resolve("emptyArgs"), "At least one build solution") {
            """
            plugins { id("com.specificlanguages.mps") }
            mps { buildsFromBuildSolutions() }
            """
        }
        assertBuildsFromSolutionsFailsWithMessage(rootDir.resolve("emptyFiles"), "At least one build solution") {
            """
            plugins { id("com.specificlanguages.mps") }
            mps { buildsFromBuildSolutions(files()) }
            """
        }
        assertBuildsFromSolutionsFailsWithMessage(rootDir.resolve("missing"), "does not exist") {
            """
            plugins { id("com.specificlanguages.mps") }
            mps { buildsFromBuildSolutions("missing/b.msd") }
            """
        }
        assertBuildsFromSolutionsFailsWithMessage(rootDir.resolve("directory"), "not a file") { dir ->
            dir.resolve("aDir").mkdirs()
            """
            plugins { id("com.specificlanguages.mps") }
            mps { buildsFromBuildSolutions("aDir") }
            """
        }
        assertBuildsFromSolutionsFailsWithMessage(rootDir.resolve("nonSolution"), "not a solution descriptor") { dir ->
            TestModules(dir).language("lang")
            """
            plugins { id("com.specificlanguages.mps") }
            mps { buildsFromBuildSolutions("lang/lang.mpl") }
            """
        }
    }

    @Test
    fun `rejects duplicate build projects and invalid dependencies while warning on empty solutions`(
        @TempDir rootDir: File
    ) {
        assertBuildsFromSolutionsFailsWithMessage(rootDir.resolve("dupName"), "already exists") { dir ->
            writeBuildSolutionModelAndDeps(
                dir.resolve("b1/b1.msd"),
                "b1",
                "r:aaaa0000-0000-0000-0000-000000000001",
                listOf(BuildModelXml.MpsBuildProject(name = "dup")),
            )
            writeBuildSolutionModelAndDeps(
                dir.resolve("b2/b2.msd"),
                "b2",
                "r:aaaa0000-0000-0000-0000-000000000002",
                listOf(BuildModelXml.MpsBuildProject(name = "dup")),
            )
            """
            plugins { id("com.specificlanguages.mps") }
            mps { buildsFromBuildSolutions("b1/b1.msd", "b2/b2.msd") }
            """
        }
        assertBuildsFromSolutionsFailsWithMessage(rootDir.resolve("dupRef"), "Duplicate MPS build project reference") {
            dir ->
            writeBuildSolutionModelAndDeps(
                dir.resolve("b1/b1.msd"),
                "b1",
                "r:bbbb0000-0000-0000-0000-000000000001",
                listOf(BuildModelXml.MpsBuildProject(id = "same", name = "name1")),
            )
            writeBuildSolutionModelAndDeps(
                dir.resolve("b2/b2.msd"),
                "b2",
                "r:bbbb0000-0000-0000-0000-000000000001",
                listOf(BuildModelXml.MpsBuildProject(id = "same", name = "name2")),
            )
            """
            plugins { id("com.specificlanguages.mps") }
            mps { buildsFromBuildSolutions("b1/b1.msd", "b2/b2.msd") }
            """
        }
        assertBuildsFromSolutionsFailsWithMessage(rootDir.resolve("selfDep"), "depends on itself") { dir ->
            writeBuildSolutionModelAndDeps(
                dir.resolve("b/b.msd"),
                "b",
                "r:cccc0000-0000-0000-0000-000000000001",
                listOf(
                    BuildModelXml.MpsBuildProject(
                        id = "p1",
                        name = "self",
                        dependencies = listOf(BuildModelXml.Dependency.SameModel("p1")),
                    )
                ),
            )
            """
            plugins { id("com.specificlanguages.mps") }
            mps { buildsFromBuildSolutions("b/b.msd") }
            """
        }
        assertBuildsFromSolutionsFailsWithMessage(rootDir.resolve("depOnTest"), "TestBuild") { dir ->
            writeBuildSolutionModelAndDeps(
                dir.resolve("b/b.msd"),
                "b",
                "r:dddd0000-0000-0000-0000-000000000001",
                listOf(
                    BuildModelXml.MpsBuildProject(id = "pTest", name = "tests", moduleTestsPlugin = true),
                    BuildModelXml.MpsBuildProject(
                        id = "pMain",
                        name = "main",
                        dependencies = listOf(BuildModelXml.Dependency.SameModel("pTest")),
                    ),
                ),
            )
            """
            plugins { id("com.specificlanguages.mps") }
            mps { buildsFromBuildSolutions("b/b.msd") }
            """
        }

        val emptyDir = rootDir.resolve("emptySolution").apply { mkdirs() }
        emptyDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "empty"""")
        writeBuildSolutionModelAndDeps(emptyDir.resolve("empty/empty.msd"), "empty")
        writeBuildSolutionModelAndDeps(
            emptyDir.resolve("b/b.msd"),
            "b",
            "r:eeee0000-0000-0000-0000-000000000001",
            listOf(BuildModelXml.MpsBuildProject(name = "one")),
        )
        emptyDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                plugins { id("com.specificlanguages.mps") }
                mps { buildsFromBuildSolutions("empty/empty.msd", "b/b.msd", "b/../b/b.msd") }
                """
                    .trimIndent()
            )
        assertThat(runner(emptyDir, "tasks").build().output, containsString("contains no MPS build projects"))
    }

    @Test
    fun `supports Configuration Cache and Isolated Projects and invalidates on deps edits`(@TempDir projectDir: File) {
        val modules = TestModules(projectDir)
        val buildSol = modules.buildSolution(buildProjects = mapOf("main" to listOf(modules.solution("sol"))))
        val buildModel = buildSol.parentFile.resolve("models/build.mps")
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "cc-test"""")
        val buildGradle = projectDir.resolve("build.gradle.kts")
        buildGradle.writeText(
            """
            plugins {
                `java-base`
                id("com.specificlanguages.mps")
            }
            dependencies {
                mpsMakeWorker(files())
                executeGenerators(files())
            }
            mps {
                mpsHome = layout.projectDirectory.dir("fake-mps")
                javaLauncher = javaToolchains.launcherFor { }
                buildsFromBuildSolutions("build/build.msd")
            }
            """
                .trimIndent()
        )

        val args =
            arrayOf("generate", "--dry-run", "--configuration-cache", "-Dorg.gradle.unsafe.isolated-projects=true")
        runner(projectDir, *args).build()
        assertThat(runner(projectDir, *args).build().output, containsString("Reusing configuration cache."))

        buildGradle.appendText("\nmps.makeModulesSeparately()\n")
        assertThat(runner(projectDir, *args).build().output.lines(), hasItem(":make_sol SKIPPED"))
        assertThat(runner(projectDir, *args).build().output, containsString("Reusing configuration cache."))

        // Editing raw .mps model files does not invalidate CC; updating the checked-in .deps.json file does.
        buildModel.appendText("\n")
        assertThat(runner(projectDir, *args).build().output, containsString("Reusing configuration cache."))

        val buildDepsFile = ModuleDepsFile.depsFileFor(buildSol.toPath()).toFile()
        buildDepsFile.appendText("\n")
        val afterDepsEdit = runner(projectDir, *args).build()
        assertThat(afterDepsEdit.output, containsString("build.msd.deps.json' has changed"))
        assertThat(afterDepsEdit.output, not(containsString("Reusing configuration cache.")))

        val originalDepsText = buildDepsFile.readText()
        writeSolutionDeps(
            buildSol,
            "build",
            projects =
                listOf(
                    BuildModelXml.MpsBuildProject(name = "main", baseDirectory = "..", antBuildScript = "main.xml"),
                    BuildModelXml.MpsBuildProject(name = "extra", baseDirectory = "..", antBuildScript = "extra.xml"),
                ),
        )
        val afterProjectAdded = runner(projectDir, *args).build()
        assertThat(afterProjectAdded.output, not(containsString("Reusing configuration cache.")))
        assertThat(afterProjectAdded.output.lines(), hasItem(":generateExtra SKIPPED"))

        buildDepsFile.writeText(originalDepsText)
        val afterProjectRemoved = runner(projectDir, *args).build()
        assertThat(afterProjectRemoved.output, not(containsString("Reusing configuration cache.")))
        assertThat(afterProjectRemoved.output.lines(), not(hasItem(":generateExtra SKIPPED")))

        projectDir.resolve(".mps").mkdirs()
        val afterMpsDirAdded = runner(projectDir, *args).build()
        assertThat(afterMpsDirAdded.output, not(containsString("Reusing configuration cache.")))
    }
}

internal fun assertBuildsFromSolutionsFailsWithMessage(
    dir: File,
    expectedMessage: String,
    buildScript: (File) -> String,
) {
    dir.mkdirs()
    dir.resolve("settings.gradle.kts").writeText("""rootProject.name = "${dir.name}"""")
    dir.resolve("build.gradle.kts").writeText(buildScript(dir).trimIndent())
    assertThat(runner(dir, "help").buildAndFail().output, containsString(expectedMessage))
}

internal fun writeBuildSolutionModelAndDeps(
    descriptor: File,
    name: String,
    modelId: String? = null,
    projects: List<BuildModelXml.MpsBuildProject> = emptyList(),
    imports: Map<String, String> = emptyMap(),
) {
    writeSolutionDescriptor(descriptor, name)
    writeSolutionDeps(descriptor, name, modelId, projects, imports)
    if (modelId != null) {
        descriptor.parentFile
            .resolve("models/$name.mps")
            .apply { parentFile.mkdirs() }
            .writeText(buildModelXml(name, projects, modelId, imports))
    }
}
