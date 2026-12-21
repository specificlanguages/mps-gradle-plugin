package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.scenario.MpsJsonFixture
import com.specificlanguages.mps.scenario.MpsProjectBuilder
import java.io.File
import java.util.UUID
import org.gradle.api.GradleException
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testkit.runner.GradleRunner
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class ExtraOutputsDslTest {
    @Test
    fun `validates module references, relative paths, and call order`(@TempDir workDir: File) {
        MpsJsonFixture.directory.copyRecursively(workDir)
        val project = pluginProject(workDir)
        mpsBuilds(project).create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(
                workDir.resolve("solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd")
            )
            antBuildScript.set(workDir.resolve("build.xml"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/com.specificlanguages.json"))
        }
        val mps = mps(project)
        val validId = "11111111-1111-1111-1111-111111111111"

        for (badRef in
            listOf(
                "",
                "   ",
                "com.mbeddr.doc",
                "~",
                "~ ",
                "~ foo",
                "~foo (name)",
                "~foo)",
                "$validId()",
                "$validId(   )",
                "$validId(unclosed",
                "$validId(a)b",
                "(a)",
                "$validId)",
            )) {
            assertThrows<GradleException>("reference '$badRef' should fail") {
                mps.makeModulesSeparately { extraOutputs { language(badRef) { directory("doc_gen") } } }
            }
            assertThrows<GradleException>("devkit reference '$badRef' should fail") {
                mps.makeModulesSeparately { extraOutputs { devkit(badRef) { directory("doc_gen") } } }
            }
            assertThrows<GradleException>("module reference '$badRef' should fail") {
                mps.makeModulesSeparately { extraOutputs { module(badRef) { directory("out") } } }
            }
        }

        for (badPath in
            listOf(
                "",
                "   ",
                ".",
                "./",
                "a/..",
                "/doc_gen",
                "\\doc_gen",
                "C:\\doc_gen",
                "C:/doc_gen",
                "c:doc_gen",
                "../out",
                ".. /out",
                "a/ .. /b",
                "a/   /b",
                "a/../../out",
                "${'$'}{module}/doc_gen",
            )) {
            assertThrows<GradleException>("path '$badPath' should fail") {
                mps.makeModulesSeparately { extraOutputs { language(validId) { directory(badPath) } } }
            }
        }

        assertThrows<GradleException>("re-entrant makeModulesSeparately should fail") {
            mps.makeModulesSeparately { mps.makeModulesSeparately() }
        }
        val emptyBuildsProject = pluginProject(workDir.resolve("empty-builds"))
        val emptyMps = mps(emptyBuildsProject)
        val buildsFromSolutionsError =
            assertThrows<GradleException>("buildsFromBuildSolutions inside makeModulesSeparately should fail") {
                emptyMps.makeModulesSeparately {
                    emptyMps.buildsFromBuildSolutions(
                        workDir.resolve(
                            "solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd"
                        )
                    )
                }
            }
        assertThat(buildsFromSolutionsError.message, containsString("must be called before"))
        val createBuildError =
            assertThrows<GradleException>("creating a build inside makeModulesSeparately should fail") {
                emptyMps.makeModulesSeparately { emptyMps.builds.create("extra", MainBuild::class.java) }
            }
        assertThat(createBuildError.message, containsString("cannot be created after"))

        var abortedOptions: MakeModulesSeparatelyOptions? = null
        var abortedOutputs: ExtraOutputs? = null
        var abortedDirs: ExtraOutputDirectories? = null
        assertThrows<GradleException> {
            mps.makeModulesSeparately {
                abortedOptions = this
                extraOutputs {
                    abortedOutputs = this
                    language(validId) {
                        abortedDirs = this
                        directory(".")
                    }
                }
            }
        }
        assertThrows<GradleException> { abortedOptions!!.extraOutputs { language(validId) { directory("out") } } }
        assertThrows<GradleException> { abortedOutputs!!.language(validId) { directory("out") } }
        assertThrows<GradleException> { abortedOutputs!!.devkit(validId) { directory("out") } }
        assertThrows<GradleException> { abortedDirs!!.directory("out") }

        var capturedOptions: MakeModulesSeparatelyOptions? = null
        var capturedOutputs: ExtraOutputs? = null
        var capturedDirs: ExtraOutputDirectories? = null
        mps.makeModulesSeparately {
            capturedOptions = this
            extraOutputs {
                capturedOutputs = this
                language("$validId(sample)") {
                    capturedDirs = this
                    directory("./doc_gen/")
                    directory("a/../b")
                }
                devkit("$validId(sample.devkit)") { directory("kit_out") }
                module("~foreign(foreign module)") { directory("out") }
            }
        }

        assertThrows<GradleException> { mps.makeModulesSeparately() }
        assertThrows<GradleException> {
            mps.makeModulesSeparately { extraOutputs { language(validId) { directory("out") } } }
        }
        assertThrows<GradleException> {
            capturedOptions!!.extraOutputs { language(validId) { directory("out") } }
        }
        assertThrows<GradleException> { capturedOutputs!!.language(validId) { directory("out") } }
        assertThrows<GradleException> { capturedOutputs!!.devkit(validId) { directory("out") } }
        assertThrows<GradleException> { capturedOutputs!!.module(validId) { directory("out") } }
        assertThrows<GradleException> { capturedDirs!!.directory("out") }
    }

    @Test
    fun `multiple calls merge additively and wire task inputs and outputs`(@TempDir tempDir: File) {
        val workDir = tempDir.canonicalFile
        val docId = "2374bc90-7e37-41f1-a9c4-c2e35194c36a"
        val kitId = "33333333-3333-3333-3333-333333333333"
        val aId = "4078ebaa-02fd-430a-ab03-975592a2372c"
        val modules = TestModules(workDir)
        val doc = modules.language("doc", id = docId)
        val a = modules.solution("a", id = aId)
        modules.model(a, "a.m1", languages = listOf(docId), devKits = listOf(kitId))
        val b = modules.solution("b")
        val buildSolution = modules.buildSolution(buildProjects = mapOf("main" to listOf(doc, a, b)))

        val project = pluginProject(workDir)
        mps(project).buildsFromBuildSolutions(buildSolution)
        mps(project).makeModulesSeparately {
            extraOutputs { language("${docId.uppercase()}(doc)") { directory("doc_gen\\html/") } }
            extraOutputs { devkit("${kitId.uppercase()}(ext.kit)") { directory("kit_gen") } }
            extraOutputs { module(aId.uppercase()) { directory("custom_out") } }
        }
        (project as ProjectInternal).evaluate()

        val makeA = project.tasks.getByName("make_a") as MakeModuleCycle
        val makeB = project.tasks.getByName("make_b") as MakeModuleCycle
        assertEquals(
            mapOf(aId to listOf("custom_out", "doc_gen/html", "kit_gen")),
            makeA.extraOutputPathsByModule.get(),
        )
        assertEquals(emptyMap<String, List<String>>(), makeB.extraOutputPathsByModule.get())
        assertThat(
            makeA.outputDirectories.files.toList(),
            hasItems(
                workDir.resolve("a/doc_gen/html"),
                workDir.resolve("a/kit_gen"),
                workDir.resolve("a/custom_out"),
            ),
        )
    }

    @Test
    fun `applies to generateBuildScripts and downstream dependencyOutputs when opted in`(@TempDir tempDir: File) {
        val workDir = tempDir.canonicalFile.resolve("opted-in")
        MpsProjectBuilder()
            .apply {
                solution("a")
                solution("c", dependsOn = "a")
            }
            .writeTo(workDir, workDir.resolve("build-cache"))
        val buildId = UUID.nameUUIDFromBytes("build".toByteArray()).toString()
        val aId = UUID.nameUUIDFromBytes("a".toByteArray()).toString()

        val nonOptedInDir = tempDir.canonicalFile.resolve("non-opted-in").also { workDir.copyRecursively(it) }
        val nonOptedIn = pluginProject(nonOptedInDir)
        createScenarioBuilds(nonOptedIn, nonOptedInDir)
        (nonOptedIn as ProjectInternal).evaluate()
        val unoptedGenerateBuildScripts = nonOptedIn.tasks.getByName("generateBuildScripts") as MakeBuildSolutions
        assertEquals(emptyMap<String, List<String>>(), unoptedGenerateBuildScripts.extraOutputPathsByModule.get())
        assertThat(
            unoptedGenerateBuildScripts.outputDirectories.files.toList(),
            not(hasItem(nonOptedInDir.resolve("solutions/build/build_extra"))),
        )

        val optedIn = pluginProject(workDir)
        createScenarioBuilds(optedIn, workDir)
        mps(optedIn).makeModulesSeparately {
            extraOutputs {
                module(buildId) { directory("build_extra") }
                module(aId) { directory("doc_gen") }
            }
        }
        (optedIn as ProjectInternal).evaluate()

        val optedGenerateBuildScripts = optedIn.tasks.getByName("generateBuildScripts") as MakeBuildSolutions
        assertEquals(
            mapOf(buildId to listOf("build_extra")),
            optedGenerateBuildScripts.extraOutputPathsByModule.get(),
        )
        assertThat(
            optedGenerateBuildScripts.outputDirectories.files.toList(),
            hasItem(workDir.resolve("solutions/build/build_extra")),
        )
        val makeC = optedIn.tasks.getByName("make_c") as MakeModuleCycle
        assertThat(makeC.dependencyOutputs.files.toList(), hasItem(workDir.resolve("solutions/a/doc_gen")))
    }

    @Test
    fun `works with buildsFromBuildSolutions`(@TempDir tempDir: File) {
        val workDir = tempDir.canonicalFile
        val modules = TestModules(workDir)
        val docId = "2374bc90-7e37-41f1-a9c4-c2e35194c36a"
        val aId = "4078ebaa-02fd-430a-ab03-975592a2372c"
        val doc = modules.language("doc", id = docId)
        val a = modules.solution("a", id = aId, usedLanguages = listOf(docId))
        val buildSolution = modules.buildSolution(buildProjects = mapOf("main" to listOf(doc, a)))

        val project = pluginProject(workDir)
        mps(project).buildsFromBuildSolutions(buildSolution)
        mps(project).makeModulesSeparately { extraOutputs { language("$docId(doc)") { directory("doc_gen") } } }
        (project as ProjectInternal).evaluate()

        val makeA = project.tasks.getByName("make_a") as MakeModuleCycle
        assertEquals(mapOf(aId to listOf("doc_gen")), makeA.extraOutputPathsByModule.get())
        assertThat(makeA.outputDirectories.files.toList(), hasItem(workDir.resolve("a/doc_gen")))
    }

    @Test
    fun `works in Groovy DSL`(@TempDir tempDir: File) {
        val workDir = tempDir.canonicalFile
        val modules = TestModules(workDir)
        val docId = "2374bc90-7e37-41f1-a9c4-c2e35194c36a"
        val kitId = "33333333-3333-3333-3333-333333333333"
        val aId = "4078ebaa-02fd-430a-ab03-975592a2372c"
        val doc = modules.language("doc", id = docId)
        val a = modules.solution("a", id = aId)
        modules.model(a, "a.m1", languages = listOf(docId), devKits = listOf(kitId))
        val buildSolution = modules.buildSolution(buildProjects = mapOf("main" to listOf(doc, a)))

        workDir.resolve("settings.gradle").writeText("rootProject.name = 'groovy-extra-outputs'\n")
        workDir
            .resolve("build.gradle")
            .writeText(
                """
                plugins {
                    id 'com.specificlanguages.mps'
                }

                mps {
                    mpsHome = layout.projectDirectory.dir('fake-mps')

                    builds {
                        main(com.specificlanguages.mps.MainBuild) {
                            buildSolutionDescriptor = file('${buildSolution.relativeTo(workDir).invariantSeparatorsPath}')
                            antBuildScript = file('main.xml')
                            artifactsDirectory = layout.buildDirectory.dir('artifacts/main')
                        }
                    }

                    makeModulesSeparately {
                        extraOutputs {
                            language('$docId(doc)') {
                                directory('doc_gen')
                            }
                            devkit('$kitId(ext.kit)') {
                                directory('kit_gen')
                            }
                            module('$aId(a)') {
                                directory('extra_out')
                            }
                        }
                    }
                }

                tasks.register('verifyExtraOutputs') {
                    def makeA = tasks.named('make_a', com.specificlanguages.mps.MakeModuleCycle)
                    doLast {
                        println('extraOutputPathsByModule=' + makeA.get().extraOutputPathsByModule.get())
                        println('hasDocGen=' + makeA.get().outputDirectories.files.contains(file('a/doc_gen')))
                        println('hasKitGen=' + makeA.get().outputDirectories.files.contains(file('a/kit_gen')))
                        println('hasExtraOut=' + makeA.get().outputDirectories.files.contains(file('a/extra_out')))
                    }
                }
                """
                    .trimIndent()
            )

        val result =
            GradleRunner.create()
                .withProjectDir(workDir)
                .withPluginClasspath()
                .withArguments("verifyExtraOutputs")
                .build()

        assertThat(result.output, containsString("extraOutputPathsByModule=[$aId:[doc_gen, extra_out, kit_gen]]"))
        assertThat(result.output, containsString("hasDocGen=true"))
        assertThat(result.output, containsString("hasKitGen=true"))
        assertThat(result.output, containsString("hasExtraOut=true"))
    }
}
