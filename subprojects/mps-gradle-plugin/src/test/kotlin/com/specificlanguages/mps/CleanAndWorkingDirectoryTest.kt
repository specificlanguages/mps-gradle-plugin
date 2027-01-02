package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.TestModules
import java.io.File
import java.nio.file.Files
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class CleanAndWorkingDirectoryTest {

    @Test
    fun `cleanMpsGenerated searches only the MPS project directories`(
        @TempDir projectDir: File,
        @TempDir outsideDir: File,
    ) {
        projectDir
            .resolve("settings.gradle.kts")
            .writeText(
                """
                rootProject.name = "clean-test"
                include("sub", "plain")
                project(":sub").projectDir = file("code/sub")
                project(":plain").projectDir = file("code/plain")
                """
                    .trimIndent()
            )
        fun mpsProject(mpsProjectDirectory: String) =
            """
            import com.specificlanguages.mps.MainBuild

            plugins {
                id("com.specificlanguages.mps")
            }

            mps.builds {
                create<MainBuild>("main") {
                    mpsProjectDirectory = layout.projectDirectory.dir("$mpsProjectDirectory")
                }
            }
        """
                .trimIndent()
        projectDir
            .resolve("build.gradle.kts")
            .writeText(mpsProject("code") + "\n\nlayout.buildDirectory = layout.projectDirectory.dir(\"code/build\")\n")
        projectDir.resolve("code/sub").mkdirs()
        projectDir.resolve("code/sub/build.gradle.kts").writeText(mpsProject("."))
        projectDir.resolve("code/plain").mkdirs()

        fun generatedDir(path: String) = projectDir.resolve(path).also { it.mkdirs() }

        val rootGenerated = generatedDir("code/solutions/root/source_gen")
        val outsideMpsProject = generatedDir("other/solutions/other/source_gen")
        val hidden = generatedDir("code/.hidden/source_gen")
        val inBuildDirectory = generatedDir("code/build/unpacked/source_gen")
        val subGenerated = generatedDir("code/sub/solutions/sub/source_gen")
        val plainGenerated = generatedDir("code/plain/solutions/plain/source_gen")
        val outsideGenerated = outsideDir.resolve("solutions/outside/source_gen").also { it.mkdirs() }
        Files.createSymbolicLink(projectDir.resolve("code/linked").toPath(), outsideDir.toPath())

        runner(projectDir, ":cleanMpsGenerated", *ISOLATED_PROJECTS_ARGS).build()

        assertFalse(rootGenerated.exists(), "$rootGenerated should be deleted")
        assertTrue(outsideMpsProject.exists(), "$outsideMpsProject should be kept, it is outside the MPS project")
        assertTrue(hidden.exists(), "$hidden should be kept, it is in a hidden directory")
        assertTrue(inBuildDirectory.exists(), "$inBuildDirectory should be kept, it is in the build directory")
        assertTrue(subGenerated.exists(), "$subGenerated should be kept, it belongs to a subproject")
        assertTrue(plainGenerated.exists(), "$plainGenerated should be kept, it belongs to a subproject")
        assertTrue(outsideGenerated.exists(), "$outsideGenerated should be kept, it is behind a symbolic link")

        // Second run reuses the configuration cache under Isolated Projects and still deletes recreated outputs.
        rootGenerated.mkdirs()
        val secondRoot = runner(projectDir, ":cleanMpsGenerated", *ISOLATED_PROJECTS_ARGS).build()
        assertTrue(secondRoot.output.contains("Reusing configuration cache."), secondRoot.output)
        assertFalse(rootGenerated.exists(), "$rootGenerated should be deleted on cached cleanMpsGenerated run")
        assertTrue(subGenerated.exists(), "$subGenerated should still be kept on cached cleanMpsGenerated run")

        val result = runner(projectDir, ":sub:clean", *ISOLATED_PROJECTS_ARGS).build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":sub:cleanMpsGenerated")?.outcome)
        assertFalse(subGenerated.exists(), "$subGenerated should be deleted by the subproject's clean")
    }

    @Test
    fun `cleanMpsGenerated cleans directories registered in mpsProjectDirectories`(@TempDir projectDir: File) {
        projectDir
            .resolve("settings.gradle.kts")
            .writeText(
                """
                rootProject.name = "clean-mps-project-dirs"
                include("sub")
                project(":sub").projectDir = file("siblingA/sub")
                """
                    .trimIndent()
            )
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                }

                mps {
                    mpsProjectDirectories.from(
                        layout.projectDirectory.dir("siblingA"),
                        layout.projectDirectory.dir("siblingB"),
                    )
                    builds {
                        create<MainBuild>("main") {
                            mpsProjectDirectory = layout.projectDirectory.dir("buildMps")
                        }
                    }
                }
                """
                    .trimIndent()
            )
        projectDir.resolve("siblingA/sub").mkdirs()
        projectDir
            .resolve("siblingA/sub/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                }

                mps {
                    mpsProjectDirectories.setFrom(layout.projectDirectory.dir("extra"))
                    builds {
                        create<MainBuild>("main") {
                            mpsProjectDirectory = layout.projectDirectory.dir("buildMps")
                        }
                    }
                }
                """
                    .trimIndent()
            )

        fun generatedDir(path: String) = projectDir.resolve(path).also { it.mkdirs() }

        val buildMpsGenerated = generatedDir("buildMps/solutions/a/source_gen")
        val siblingAGenerated = generatedDir("siblingA/solutions/b/source_gen")
        val siblingAClasses = generatedDir("siblingA/solutions/b/classes_gen")
        val siblingBGenerated = generatedDir("siblingB/solutions/c/test_gen")
        val subBuildMpsGenerated = generatedDir("siblingA/sub/buildMps/solutions/s/source_gen")
        val subExtraGenerated = generatedDir("siblingA/sub/extra/solutions/e/source_gen")
        val unregisteredGenerated = generatedDir("unregistered/solutions/u/source_gen")

        runner(projectDir, ":cleanMpsGenerated", *ISOLATED_PROJECTS_ARGS).build()

        assertFalse(buildMpsGenerated.exists(), "$buildMpsGenerated should be deleted")
        assertFalse(siblingAGenerated.exists(), "$siblingAGenerated should be deleted")
        assertFalse(siblingAClasses.exists(), "$siblingAClasses should be deleted")
        assertFalse(siblingBGenerated.exists(), "$siblingBGenerated should be deleted")
        assertTrue(subBuildMpsGenerated.exists(), "$subBuildMpsGenerated should be kept, it belongs to a subproject")
        assertTrue(subExtraGenerated.exists(), "$subExtraGenerated should be kept, it belongs to a subproject")
        assertTrue(unregisteredGenerated.exists(), "$unregisteredGenerated should be kept, it is unregistered")

        // Second run reuses the configuration cache under Isolated Projects and still cleans recreated directories.
        siblingAGenerated.mkdirs()
        val secondRoot = runner(projectDir, ":cleanMpsGenerated", *ISOLATED_PROJECTS_ARGS).build()
        assertTrue(secondRoot.output.contains("Reusing configuration cache."), secondRoot.output)
        assertFalse(siblingAGenerated.exists(), "$siblingAGenerated should be deleted on cached run")
        assertTrue(subExtraGenerated.exists(), "$subExtraGenerated should still be kept on cached run")

        // setFrom(...) on mpsProjectDirectories still keeps each MPS build's mpsProjectDirectory cleaned too.
        runner(projectDir, ":sub:cleanMpsGenerated", *ISOLATED_PROJECTS_ARGS).build()
        assertFalse(subBuildMpsGenerated.exists(), "$subBuildMpsGenerated should be deleted by :sub:cleanMpsGenerated")
        assertFalse(subExtraGenerated.exists(), "$subExtraGenerated should be deleted by :sub:cleanMpsGenerated")
    }

    @Test
    fun `cleanMpsGenerated deletes planned extra output directories in opted-in projects`(@TempDir tempDir: File) {
        val projectDir = tempDir.canonicalFile
        val optedInDir = projectDir.resolve("opted")
        val modules = TestModules(optedInDir)
        val moduleId = "4078ebaa-02fd-430a-ab03-975592a2372c"
        val docUser = modules.solution("docUser", id = moduleId)
        val buildId = "b0da2755-2091-3e23-9d61-5e2a747528f1"
        val buildSolution = modules.buildSolution(id = buildId, buildProjects = mapOf("main" to listOf(docUser)))
        optedInDir.resolve("buildMps").mkdirs()
        optedInDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"clean-extra-outputs\"\n")
        val nonOptedDir = projectDir.resolve("unopted").also { optedInDir.copyRecursively(it) }

        val cachingBlock =
            """
            mps {
                caching {
                    extraOutputs {
                        module("$moduleId(docUser)") { directory("doc_gen") }
                        module("$buildId(build)") { directory("build_extra") }
                    }
                }
            }
            """
                .trimIndent()

        fun buildScript(optIn: Boolean) =
            """
            import com.specificlanguages.mps.MainBuild

            plugins {
                id("com.specificlanguages.mps")
            }

            mps {
                mpsHome = layout.projectDirectory.dir("fake-mps")

                builds {
                    create<MainBuild>("main") {
                        // The module and build solution live outside mpsProjectDirectory, like MPS-extensions :platform.
                        mpsProjectDirectory = layout.projectDirectory.dir("buildMps")
                        buildSolutionDescriptor = layout.projectDirectory.file("${buildSolution.relativeTo(optedInDir).invariantSeparatorsPath}")
                        antBuildScript = layout.projectDirectory.file("main.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }
            }

            $cachingBlock
            ${if (optIn) "mps.makeModulesSeparately()" else ""}
            """
                .trimIndent()

        optedInDir.resolve("build.gradle.kts").writeText(buildScript(optIn = true))
        nonOptedDir.resolve("build.gradle.kts").writeText(buildScript(optIn = false))

        val extraDir =
            optedInDir.resolve("docUser/doc_gen").also {
                it.mkdirs()
                it.resolve("Doc.html").writeText("html")
            }
        val buildExtraDir =
            optedInDir.resolve("build/build_extra").also {
                it.mkdirs()
                it.resolve("out.txt").writeText("build")
            }
        val unrelatedDir =
            optedInDir.resolve("other/doc_gen").also {
                it.mkdirs()
                it.resolve("keep.txt").writeText("keep")
            }

        runner(optedInDir, "cleanMpsGenerated", "--configuration-cache").build()
        assertFalse(extraDir.exists(), "$extraDir should be deleted by cleanMpsGenerated")
        assertFalse(buildExtraDir.exists(), "$buildExtraDir should be deleted by cleanMpsGenerated")
        assertTrue(unrelatedDir.exists(), "$unrelatedDir should be kept")

        // Second run reuses the configuration cache and deletes recreated extra outputs too.
        extraDir.mkdirs()
        extraDir.resolve("Doc.html").writeText("html2")
        val second = runner(optedInDir, "cleanMpsGenerated", "--configuration-cache").build()
        assertTrue(second.output.contains("Reusing configuration cache."), second.output)
        assertFalse(extraDir.exists(), "$extraDir should be deleted on cached cleanMpsGenerated run")

        // Without makeModulesSeparately(), extraOutputs rules do not make cleanMpsGenerated delete extra directories.
        val unoptedExtraDir =
            nonOptedDir.resolve("docUser/doc_gen").also {
                it.mkdirs()
                it.resolve("Doc.html").writeText("keep")
            }
        runner(nonOptedDir, "cleanMpsGenerated", "--configuration-cache").build()
        assertTrue(unoptedExtraDir.exists(), "$unoptedExtraDir must not be deleted when not opted in")
    }

    @Test
    fun `RunAnt deletes only its default working directory`(@TempDir projectDir: File) {
        writeAntTestGradleBuild(
            projectDir,
            projectName = "run-ant-test",
            imports = listOf("com.specificlanguages.mps.RunAnt"),
            body =
                """
                tasks.register<RunAnt>("defaultWorkingDirectory") {
                    buildFile = layout.projectDirectory.file("build.xml")
                    targets = listOf("hello")
                }

                tasks.register<RunAnt>("buildWorkingDirectory") {
                    buildFile = layout.projectDirectory.file("build.xml")
                    targets = listOf("hello")
                    workingDirectory = layout.buildDirectory
                }
                """,
        )
        projectDir
            .resolve("build.xml")
            .writeText(
                """
                <project name="hello">
                    <target name="hello">
                        <echo message="Hello from Ant"/>
                    </target>
                </project>
                """
                    .trimIndent()
            )

        runner(projectDir, "defaultWorkingDirectory", "--configuration-cache").build()

        val temporaryDir = projectDir.resolve("build/tmp/defaultWorkingDirectory")
        val workFile = temporaryDir.resolve("work/previous-run.txt").also { it.writeText("") }
        val systemFile =
            temporaryDir.resolve("system/cache.txt").also {
                it.parentFile.mkdirs()
                it.writeText("")
            }
        val buildFile = projectDir.resolve("build/keep.txt").also { it.writeText("") }

        runner(projectDir, "defaultWorkingDirectory", "buildWorkingDirectory", "--configuration-cache").build()

        assertFalse(workFile.exists(), "$workFile should be deleted with the default working directory")
        assertTrue(systemFile.exists(), "$systemFile should be kept because it is outside the working directory")
        assertTrue(buildFile.exists(), "$buildFile should be kept because a custom working directory is preserved")
    }
}
