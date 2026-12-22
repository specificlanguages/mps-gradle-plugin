package com.specificlanguages.mps.scenario

import com.specificlanguages.mps.internal.make.TestModules
import java.io.File
import java.util.UUID
import org.gradle.testkit.runner.GradleRunner
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicContainer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir

class CrossProjectMakeScenariosTest {
    @TestFactory
    fun scenarios(): List<DynamicContainer> =
        listOf(
            cacheScenario("2-project opted-in builds make only needed upstream modules and reuse the cache") {
                mpsProject(
                    multiProjectScenario {
                        project("lib") {
                            solution("a")
                            solution("unused")
                        }
                        project("app", api = listOf("lib")) {
                            solution("x", dependsOn = listOf("a"))
                            solution("y")
                        }
                    }
                )
                build(":app:generateMain") {
                    rerun(":lib:make_a", ":app:make_x", ":app:make_y", ":app:generateBuildScripts")
                }
                clean()
                expect { fromCache(":lib:make_a", ":app:make_x", ":app:make_y", ":app:generateBuildScripts") }
                edit { model("lib", "unused").touch() }
                expect { upToDate(":lib:make_a", ":app:make_x", ":app:make_y", ":app:generateBuildScripts") }
                edit { model("lib", "a").touch() }
                expect {
                    rerun(":lib:make_a", ":app:make_x")
                    upToDate(":app:make_y", ":app:generateBuildScripts")
                }
            },
            cacheScenario("3-project chain forwards transitive module variants across embedded") {
                mpsProject(
                    multiProjectScenario {
                        project("base") {
                            solution("b")
                            solution("b-unused")
                        }
                        project("mid", embedded = listOf("base")) {
                            solution("m", dependsOn = listOf("b"))
                            solution("m-unused")
                        }
                        project("app", api = listOf("mid")) {
                            solution("a", dependsOn = listOf("m"))
                        }
                    }
                )
                build(":app:generateMain") {
                    rerun(":base:make_b", ":mid:make_m", ":app:make_a", ":app:generateBuildScripts")
                }
                clean()
                expect { fromCache(":base:make_b", ":mid:make_m", ":app:make_a", ":app:generateBuildScripts") }
                edit { model("base", "b").touch() }
                expect {
                    rerun(":base:make_b", ":mid:make_m", ":app:make_a")
                    upToDate(":app:generateBuildScripts")
                }
            },
            cacheScenario("3-project chain forwards transitive module variants across api") {
                mpsProject(
                    multiProjectScenario {
                        project("base") {
                            solution("b")
                            solution("b-unused")
                        }
                        project("mid", api = listOf("base")) {
                            solution("m", dependsOn = listOf("b"))
                            solution("m-unused")
                        }
                        project("app", api = listOf("mid")) {
                            solution("a", dependsOn = listOf("m"))
                        }
                    }
                )
                build(":app:generateMain") {
                    rerun(":base:make_b", ":mid:make_m", ":app:make_a", ":app:generateBuildScripts")
                }
                clean()
                expect { fromCache(":base:make_b", ":mid:make_m", ":app:make_a", ":app:generateBuildScripts") }
                edit { model("base", "b").touch() }
                expect {
                    rerun(":base:make_b", ":mid:make_m", ":app:make_a")
                    upToDate(":app:generateBuildScripts")
                }
            },
            cacheScenario("languages, generators, runtimes, devkits, ext modules and helper builds cross projects") {
                mpsProject(
                    multiProjectScenario {
                        project("lib") {
                            solution("rt")
                            solution("helper", published = false)
                            solution("ext-lib", compile = "ext", bundledJar = "dep.jar")
                            language(
                                "lang",
                                runtimes = listOf("rt"),
                                generatorDependencies = listOf("helper"),
                            )
                            devkit(
                                "kit",
                                exportedLanguages = listOf("lang"),
                                exportedSolutions = listOf("ext-lib"),
                            )
                        }
                        project("app", api = listOf("lib")) {
                            solution("user", devKits = listOf("kit"))
                        }
                    }
                )
                build(":app:generateMain") {
                    rerun(
                        ":lib:make_rt",
                        ":lib:make_helper",
                        ":lib:make_lang",
                        ":lib:make_lang.generator",
                        ":app:make_user",
                        ":app:generateBuildScripts",
                    )
                }
                verify { projectDir ->
                    assertTrue(projectDir.resolve("lib/ext-lib/lib/dep.jar").isFile)
                    assertTrue(projectDir.resolve("lib/lang/generator/classes_gen/Generated.class").isFile)
                }
                clean()
                expect {
                    fromCache(
                        ":lib:make_rt",
                        ":lib:make_helper",
                        ":lib:make_lang",
                        ":lib:make_lang.generator",
                        ":app:make_user",
                        ":app:generateBuildScripts",
                    )
                }
                edit { model("lib", "helper").touch() }
                expect {
                    rerun(":lib:make_helper", ":lib:make_lang.generator", ":app:make_user")
                    upToDate(":lib:make_rt", ":lib:make_lang", ":app:generateBuildScripts")
                }
            },
            cacheScenario("opted-in consumer mixes opted-in and non-opted-in project dependencies") {
                mpsProject(
                    multiProjectScenario {
                        project("opted") {
                            solution("o")
                            solution("o-unused")
                        }
                        project("legacy", optedIn = false) {
                            solution("l")
                        }
                        project("app", api = listOf("opted", "legacy")) {
                            solution("a", dependsOn = listOf("o", "l"))
                        }
                    }
                )
                build(":app:generateMain") {
                    rerun(":opted:make_o", ":legacy:generateBuildScripts", ":app:make_a", ":app:generateBuildScripts")
                }
                clean()
                expect {
                    fromCache(":opted:make_o", ":app:make_a", ":app:generateBuildScripts")
                    rerun(":legacy:generateBuildScripts")
                }
            },
            cacheScenario(
                "build solution uses build-language extensions from opted-in and non-opted-in Gradle projects"
            ) {
                mpsProject(
                    multiProjectScenario {
                        project("opted") {
                            solution("rt")
                            language("build-lang", runtimes = listOf("rt"))
                            solution("unused")
                        }
                        project("legacy", optedIn = false) {
                            language("legacy-lang")
                        }
                        project("app", api = listOf("opted", "legacy")) {
                            buildSolutionDependsOn("legacy.build")
                            buildSolutionUsedLanguages("build-lang", "legacy-lang")
                            solution("a")
                        }
                    }
                )
                build(":app:generateMain") {
                    rerun(
                        ":opted:make_rt",
                        ":opted:make_build-lang",
                        ":opted:make_build-lang.generator",
                        ":legacy:generateBuildScripts",
                        ":app:generateBuildScripts",
                        ":app:make_a",
                    )
                }
                clean()
                expect {
                    fromCache(
                        ":opted:make_rt",
                        ":opted:make_build-lang",
                        ":opted:make_build-lang.generator",
                        ":app:generateBuildScripts",
                        ":app:make_a",
                    )
                    rerun(":legacy:generateBuildScripts")
                }
                edit { model("opted", "unused").touch() }
                expect {
                    upToDate(
                        ":opted:make_rt",
                        ":opted:make_build-lang",
                        ":opted:make_build-lang.generator",
                        ":app:generateBuildScripts",
                        ":app:make_a",
                    )
                    rerun(":legacy:generateBuildScripts")
                }
                edit { model("opted", "build-lang").touch() }
                expect {
                    rerun(
                        ":opted:make_build-lang",
                        ":opted:make_build-lang.generator",
                        ":legacy:generateBuildScripts",
                        ":app:generateBuildScripts",
                    )
                    upToDate(":opted:make_rt", ":app:make_a")
                }
            },
            cacheScenario("extra output directories of published modules cross projects even when absent on disk") {
                val withDocId = UUID.nameUUIDFromBytes("withDoc".toByteArray()).toString()
                val missingExtraId = UUID.nameUUIDFromBytes("missingExtra".toByteArray()).toString()
                mpsProject(
                    multiProjectScenario {
                        project("lib") {
                            language("doc", id = FakeMakeWorker.DOC_LANGUAGE_ID)
                            solution("withDoc", id = withDocId, usedLanguages = listOf(FakeMakeWorker.DOC_LANGUAGE_ID))
                            solution("missingExtra", id = missingExtraId)
                            extraOutputs(
                                """
                                language("${FakeMakeWorker.DOC_LANGUAGE_ID}(doc)") { directory("doc_gen") }
                                module("$missingExtraId(missingExtra)") { directory("never_created") }
                                """
                            )
                        }
                        project("app", api = listOf("lib")) {
                            solution("consumer", dependsOn = listOf(withDocId, missingExtraId))
                        }
                    }
                )
                build(":app:generateMain") {
                    rerun(
                        ":lib:make_doc",
                        ":lib:make_doc.generator",
                        ":lib:make_withDoc",
                        ":lib:make_missingExtra",
                        ":app:make_consumer",
                        ":app:generateBuildScripts",
                    )
                }
                verify { projectDir ->
                    assertTrue(projectDir.resolve("lib/withDoc/doc_gen/Doc.html").isFile)
                    assertFalse(projectDir.resolve("lib/missingExtra/never_created").exists())
                }
                clean()
                expect {
                    fromCache(
                        ":lib:make_doc",
                        ":lib:make_doc.generator",
                        ":lib:make_withDoc",
                        ":lib:make_missingExtra",
                        ":app:make_consumer",
                        ":app:generateBuildScripts",
                    )
                }
                verify { projectDir ->
                    assertTrue(projectDir.resolve("lib/withDoc/doc_gen/Doc.html").isFile)
                    assertFalse(projectDir.resolve("lib/missingExtra/never_created").exists())
                }
                edit { model("lib", "withDoc").touch() }
                expect {
                    rerun(":lib:make_withDoc", ":app:make_consumer")
                    upToDate(
                        ":lib:make_doc",
                        ":lib:make_doc.generator",
                        ":lib:make_missingExtra",
                        ":app:generateBuildScripts",
                    )
                }
            },
            cacheScenario("extra output directories matched by upstream devkit rule are cached and restored") {
                val docKitId = UUID.nameUUIDFromBytes("docKit".toByteArray()).toString()
                mpsProject(
                    multiProjectScenario {
                        project("lib") {
                            language("doc", id = FakeMakeWorker.DOC_LANGUAGE_ID)
                            devkit(
                                "docKit",
                                id = docKitId,
                                exportedLanguages = listOf(FakeMakeWorker.DOC_LANGUAGE_ID),
                            )
                        }
                        project("app", api = listOf("lib")) {
                            solution("user", devKits = listOf(docKitId))
                            extraOutputs(
                                """
                                devkit("$docKitId(docKit)") { directory("doc_gen") }
                                """
                            )
                        }
                    }
                )
                build(":app:generateMain") {
                    rerun(
                        ":lib:make_doc",
                        ":lib:make_doc.generator",
                        ":app:make_user",
                        ":app:generateBuildScripts",
                    )
                }
                verify { projectDir ->
                    assertTrue(projectDir.resolve("app/user/doc_gen/Doc.html").isFile)
                }
                clean()
                verify { projectDir ->
                    assertFalse(projectDir.resolve("app/user/doc_gen").exists())
                }
                expect {
                    fromCache(
                        ":lib:make_doc",
                        ":lib:make_doc.generator",
                        ":app:make_user",
                        ":app:generateBuildScripts",
                    )
                }
                verify { projectDir ->
                    assertTrue(projectDir.resolve("app/user/doc_gen/Doc.html").isFile)
                }
            },
        )

    @Test
    fun `non-opted-in consumer still assembles an opted-in project dependency`(@TempDir workDir: File) {
        val project = multiProjectScenario {
            project("lib") { solution("a") }
            project("consumer", optedIn = false, api = listOf("lib")) { solution("c") }
        }
        project.writeTo(workDir, workDir.resolve("build-cache"))

        val dryRun =
            GradleRunner.create()
                .withProjectDir(workDir)
                .withPluginClasspath()
                .withArguments(":consumer:generateMain", "--dry-run")
                .build()
                .output
                .lines()

        assertThat(dryRun, hasItem(":lib:assembleMain SKIPPED"))
        assertThat(dryRun, not(hasItem(":lib:antGenerateMain SKIPPED")))
    }

    @Test
    fun `make task fails when a referenced external module belongs to an unpublished build`(@TempDir workDir: File) {
        val project = multiProjectScenario {
            project("lib") { solution("secret", published = false) }
            project("app", api = listOf("lib")) { solution("a", dependsOn = listOf("secret")) }
        }
        project.writeTo(workDir, workDir.resolve("build-cache"))

        val result =
            GradleRunner.create()
                .withProjectDir(workDir)
                .withPluginClasspath()
                .withArguments(":app:make_a")
                .buildAndFail()

        assertThat(result.output, containsString("Required external module secret is not loaded."))
    }

    @Test
    fun `per-module variants forward extra output directories across 3 projects even when absent on disk`(
        @TempDir tempDir: File
    ) {
        val workDir = tempDir.canonicalFile
        val withDocId = UUID.nameUUIDFromBytes("withDoc".toByteArray()).toString()
        val missingExtraId = UUID.nameUUIDFromBytes("missingExtra".toByteArray()).toString()
        multiProjectScenario {
                project("base") {
                    language("doc", id = FakeMakeWorker.DOC_LANGUAGE_ID)
                    solution("withDoc", id = withDocId, usedLanguages = listOf(FakeMakeWorker.DOC_LANGUAGE_ID))
                    solution("missingExtra", id = missingExtraId)
                    extraOutputs(
                        """
                    language("${FakeMakeWorker.DOC_LANGUAGE_ID}(doc)") { directory("doc_gen") }
                    module("$missingExtraId(missingExtra)") { directory("never_created") }
                    """
                    )
                }
                project("mid", api = listOf("base")) {
                    solution("bridge", dependsOn = listOf(withDocId, missingExtraId))
                }
                project("app", api = listOf("mid")) {
                    solution("consumer", dependsOn = listOf("bridge"))
                }
            }
            .writeTo(workDir, workDir.resolve("build-cache"))

        workDir
            .resolve("base/build.gradle.kts")
            .appendText(
                """

                tasks.register("verifyVariants") {
                    val variants = configurations.getByName("apiElements").outgoing.variants
                    val withDocFiles = variants.getByName("mpsModule_$withDocId").artifacts.files
                    val missingFiles = variants.getByName("mpsModule_$missingExtraId").artifacts.files
                    val root = layout.projectDirectory.asFile
                    doLast {
                        println("withDocVariant=" + withDocFiles.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                        println("missingVariant=" + missingFiles.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                    }
                }
                """
                    .trimIndent()
            )
        workDir
            .resolve("app/build.gradle.kts")
            .appendText(
                """

                tasks.register("verifyConsumerDeps") {
                    val depOutputs = tasks.named<com.specificlanguages.mps.MakeModuleCycle>("make_consumer").get().dependencyOutputs
                    val workspaceRoot = layout.settingsDirectory.asFile
                    doLast {
                        println("consumerDeps=" + depOutputs.files.map { it.relativeTo(workspaceRoot).invariantSeparatorsPath }.sorted())
                    }
                }
                """
                    .trimIndent()
            )

        val result =
            GradleRunner.create()
                .withProjectDir(workDir)
                .withPluginClasspath()
                .withArguments(":base:verifyVariants", ":app:make_consumer", ":app:verifyConsumerDeps")
                .build()

        val withDocLine = result.output.lineSequence().single { it.startsWith("withDocVariant=") }
        val missingLine = result.output.lineSequence().single { it.startsWith("missingVariant=") }
        val consumerLine = result.output.lineSequence().single { it.startsWith("consumerDeps=") }
        assertThat(withDocLine, containsString("withDoc/doc_gen"))
        assertThat(missingLine, containsString("missingExtra/never_created"))
        assertThat(consumerLine, containsString("base/withDoc/doc_gen"))
        assertThat(consumerLine, containsString("base/missingExtra/never_created"))
        assertFalse(workDir.resolve("base/missingExtra/never_created").exists())
    }

    private fun Edits.model(subproject: String, module: String): File =
        projectFile("$subproject/$module/models/$module.m1.mps")
}

private fun multiProjectScenario(block: MultiProjectScenarioBuilder.() -> Unit): ScenarioMpsProject =
    MultiProjectScenarioBuilder().apply(block).build()

private class MultiProjectScenarioBuilder {
    private val subprojects = mutableListOf<SubprojectSpec>()

    fun project(
        name: String,
        optedIn: Boolean = true,
        api: List<String> = emptyList(),
        embedded: List<String> = emptyList(),
        block: SubprojectBuilder.() -> Unit,
    ) {
        subprojects += SubprojectBuilder(name, optedIn, api, embedded).apply(block).spec()
    }

    fun build(): ScenarioMpsProject = MultiProjectScenario(subprojects)
}

private class SubprojectBuilder(
    private val name: String,
    private val optedIn: Boolean,
    private val api: List<String>,
    private val embedded: List<String>,
) {
    private val solutions = mutableListOf<SolutionSpec>()
    private val languages = mutableListOf<LanguageSpec>()
    private val devKits = mutableListOf<DevKitSpec>()
    private val buildDependencies = mutableListOf<String>()
    private val buildUsedLanguages = mutableListOf<String>()
    private var extraOutputsBlock: String = ""

    fun buildSolutionDependsOn(vararg modules: String) {
        buildDependencies += modules
    }

    fun buildSolutionUsedLanguages(vararg languages: String) {
        buildUsedLanguages += languages
    }

    fun solution(
        name: String,
        id: String = name,
        dependsOn: List<String> = emptyList(),
        usedLanguages: List<String> = emptyList(),
        devKits: List<String> = emptyList(),
        compile: String = "mps",
        published: Boolean = true,
        bundledJar: String? = null,
    ) {
        solutions += SolutionSpec(name, id, dependsOn, usedLanguages, devKits, compile, published, bundledJar)
    }

    fun language(
        name: String,
        id: String = name,
        runtimes: List<String> = emptyList(),
        generatorDependencies: List<String> = emptyList(),
        published: Boolean = true,
    ) {
        languages += LanguageSpec(name, id, runtimes, generatorDependencies, published)
    }

    fun devkit(
        name: String,
        id: String = name,
        exportedLanguages: List<String> = emptyList(),
        exportedSolutions: List<String> = emptyList(),
        published: Boolean = true,
    ) {
        devKits += DevKitSpec(name, id, exportedLanguages, exportedSolutions, published)
    }

    fun extraOutputs(block: String) {
        extraOutputsBlock = block
    }

    fun spec() =
        SubprojectSpec(
            name,
            optedIn,
            api,
            embedded,
            solutions,
            languages,
            devKits,
            buildDependencies,
            buildUsedLanguages,
            extraOutputsBlock,
        )
}

private class SubprojectSpec(
    val name: String,
    val optedIn: Boolean,
    val api: List<String>,
    val embedded: List<String>,
    val solutions: List<SolutionSpec>,
    val languages: List<LanguageSpec>,
    val devKits: List<DevKitSpec>,
    val buildDependencies: List<String>,
    val buildUsedLanguages: List<String>,
    val extraOutputsBlock: String,
)

private class SolutionSpec(
    val name: String,
    val id: String,
    val dependsOn: List<String>,
    val usedLanguages: List<String>,
    val devKits: List<String>,
    val compile: String,
    val published: Boolean,
    val bundledJar: String?,
)

private class LanguageSpec(
    val name: String,
    val id: String,
    val runtimes: List<String>,
    val generatorDependencies: List<String>,
    val published: Boolean,
)

private class DevKitSpec(
    val name: String,
    val id: String,
    val exportedLanguages: List<String>,
    val exportedSolutions: List<String>,
    val published: Boolean,
)

private class MultiProjectScenario(private val subprojects: List<SubprojectSpec>) : ScenarioMpsProject {
    override fun writeTo(projectDir: File, buildCache: File) {
        projectDir.mkdirs()
        projectDir
            .resolve("settings.gradle.kts")
            .writeText(
                """
                rootProject.name = "cross-project-scenario"
                include(${subprojects.joinToString { "\"${it.name}\"" }})
                buildCache { local { directory = file("${buildCache.invariantSeparatorsPath}") } }
                """
                    .trimIndent()
            )
        subprojects.forEach { writeSubproject(projectDir.resolve(it.name), it) }
    }

    private fun writeSubproject(dir: File, spec: SubprojectSpec) {
        val modules = TestModules(dir)
        val mainModules = mutableListOf<File>()
        val internalModules = mutableListOf<File>()

        for (sol in spec.solutions) {
            val descriptor =
                modules.solution(
                    sol.name,
                    id = sol.id,
                    dependencies = sol.dependsOn,
                    usedLanguages = sol.usedLanguages,
                    compile = sol.compile,
                    javaLibraries = listOfNotNull(sol.bundledJar?.let { "lib/$it" }),
                )
            modules.model(descriptor, "${sol.name}.m1", languages = sol.usedLanguages, devKits = sol.devKits)
            if (sol.bundledJar != null) {
                dir.resolve("bundled/${sol.bundledJar}").apply {
                    parentFile.mkdirs()
                    writeText("jar")
                }
            }
            (if (sol.published) mainModules else internalModules) += descriptor
        }
        for (lang in spec.languages) {
            val descriptor =
                modules.language(
                    lang.name,
                    id = lang.id,
                    runtimes = lang.runtimes,
                    generatorDependencies = lang.generatorDependencies,
                )
            modules.model(descriptor, "${lang.name}.m1")
            (if (lang.published) mainModules else internalModules) += descriptor
        }
        for (kit in spec.devKits) {
            val descriptor =
                modules.devkit(
                    kit.name,
                    id = kit.id,
                    exportedLanguages = kit.exportedLanguages,
                    exportedSolutions = kit.exportedSolutions,
                )
            (if (kit.published) mainModules else internalModules) += descriptor
        }

        val buildProjects = buildMap {
            put("main", mainModules)
            if (internalModules.isNotEmpty()) put("helper", internalModules)
        }
        val buildSolution =
            modules.buildSolution(
                name = "${spec.name}.build",
                buildProjects = buildProjects,
                dependencies = spec.buildDependencies,
                usedLanguages = spec.buildUsedLanguages,
            )
        if (!spec.optedIn) dir.resolve("main.xml").writeText("<project/>")
        writeBuildScript(dir, spec, buildSolution, hasHelper = internalModules.isNotEmpty())
    }

    private fun writeBuildScript(dir: File, spec: SubprojectSpec, buildSolution: File, hasHelper: Boolean) {
        val deps = buildList {
            add("mpsMakeWorker(files(\"${FakeMps.workerJar.invariantSeparatorsPath}\"))")
            if (!spec.optedIn) add("executeGenerators(files())")
            spec.api.forEach { add("api(project(\":$it\"))") }
            spec.embedded.forEach { add("embedded(project(\":$it\"))") }
        }
        val bundled =
            spec.solutions
                .filter { it.bundledJar != null }
                .joinToString("\n") { sol ->
                    """
                    mps.bundledDependencies {
                        create("${sol.name}Deps") {
                            destinationDir = layout.projectDirectory.dir("${sol.name}/lib")
                            dependency(files("bundled/${sol.bundledJar}"))
                        }
                    }
                    """
                        .trimIndent()
                }
        val helperBuild =
            if (!hasHelper) ""
            else
                """
                create<MainBuild>("helper") {
                    published = false
                    buildSolutionDescriptor = file("${buildSolution.relativeTo(dir).invariantSeparatorsPath}")
                    antBuildScript = layout.projectDirectory.file("helper.xml")
                    artifactsDirectory = layout.buildDirectory.dir("artifacts/helper")
                }
                """
                    .trimIndent()
        val legacyOverrides =
            if (spec.optedIn) ""
            else
                """
                tasks.named("generateBuildScripts") { setActions(listOf(Action<Task> { didWork = true })) }
                tasks.named("antGenerateMain") { setActions(emptyList()) }
                tasks.named("assembleMain") {
                    val out = layout.buildDirectory.dir("artifacts/main")
                    outputs.dir(out)
                    setActions(listOf(Action<Task> {
                        val dir = out.get().asFile
                        dir.mkdirs()
                        dir.resolve("${spec.name}.build.msd").writeText("<solution uuid=" + '"' + "${spec.name}.build" + '"' + "/>")
                        ${spec.solutions.joinToString("\n                        ") { """dir.resolve("${it.name}.msd").writeText("<solution uuid=" + '"' + "${it.name}" + '"' + "/>")""" }}
                        ${spec.languages.joinToString("\n                        ") { """dir.resolve("${it.name}.mpl").writeText("<language namespace=" + '"' + "${it.name}" + '"' + " uuid=" + '"' + "${it.name}" + '"' + "/>")""" }}
                    }))
                }
                """
                    .trimIndent()
        val makeSeparately = if (spec.optedIn) makeModulesSeparatelyBlock(spec.extraOutputsBlock) else ""
        dir.resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                dependencies {
                    ${deps.joinToString("\n                    ")}
                }

                mps {
                    mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                    javaLauncher = javaToolchains.launcherFor { }
                }

                mps.builds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("${buildSolution.relativeTo(dir).invariantSeparatorsPath}")
                        antBuildScript = layout.projectDirectory.file("main.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                    $helperBuild
                }

                $bundled
                $makeSeparately
                $legacyOverrides
                """
                    .trimIndent()
            )
    }

    override fun moduleDirectory(module: String): String =
        subprojects.firstNotNullOfOrNull { spec ->
            when {
                spec.solutions.any { it.name == module } ||
                    spec.languages.any { it.name == module } ||
                    spec.devKits.any { it.name == module } -> "${spec.name}/$module"
                else -> null
            }
        } ?: error("No module $module in the scenario.")

    override fun model(module: String): String = "${moduleDirectory(module)}/models/$module.m1.mps"
}
