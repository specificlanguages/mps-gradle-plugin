package com.specificlanguages.mps

import java.io.File
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** Tests [MpsExtension.antClasspath] and [RunAnt.classpath] append (`from`) and replace (`setFrom`) behaviour. */
class AntClasspathTest {

    @Test
    fun `antClasspath from configuration appends to MPS Ant convention while excluding ant-mps jar and tracking late mpsHome`(
        @TempDir projectDir: File
    ) {
        writeZip(projectDir.resolve("extra.jar"), "extra.marker")
        writeZip(projectDir.resolve("ant-mps.jar"), "ant-mps.marker")
        projectDir.resolve("readme.txt").writeText("not a jar")

        writeClasspathTestBuild(
            projectDir,
            projectName = "ant-classpath-append",
            fakeMpsFiles = listOf("antLibraries", """file("ant-mps.jar")""", """file("readme.txt")"""),
            extraConfig =
                """
                val extraAnt = configurations.create("extraAnt")
                dependencies {
                    extraAnt(files("extra.jar"))
                }

                mps {
                    javaLauncher = javaToolchains.launcherFor { }
                    // Configured before mpsHome is set to verify convention tracks mpsHome lazily.
                    antClasspath.from(extraAnt)
                    mpsHome = prepareFakeMps.flatMap { it.destinationDirectory }
                }
                """,
            antVerifyBody =
                """
                <available resource="extra.marker" property="extra.found" />
                <fail unless="extra.found" message="extra.jar was not on Ant classpath" />
                <available resource="ant-mps.marker" property="ant.mps.found" />
                <fail if="ant.mps.found" message="ant-mps.jar should be excluded" />
                """,
        )

        val first = runner(projectDir, "verifyClasspath", "--configuration-cache").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":prepareFakeMps")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":verifyClasspath")?.outcome)

        val second = runner(projectDir, "verifyClasspath", "--configuration-cache").build()
        assertThat(second.output, containsString("Reusing configuration cache."))
        assertEquals(TaskOutcome.SUCCESS, second.task(":verifyClasspath")?.outcome)
    }

    @Test
    fun `per-task RunAnt classpath from appends to mps antClasspath without losing MPS Ant or extension extras`(
        @TempDir projectDir: File
    ) {
        writeZip(projectDir.resolve("extension-extra.jar"), "extension-extra.marker")
        writeZip(projectDir.resolve("task-extra.jar"), "task-extra.marker")

        writeClasspathTestBuild(
            projectDir,
            projectName = "ant-classpath-per-task-append",
            fakeMpsFiles = listOf("antLibraries"),
            extraConfig =
                """
                mps {
                    mpsHome = prepareFakeMps.flatMap { it.destinationDirectory }
                    javaLauncher = javaToolchains.launcherFor { }
                    antClasspath.from(files("extension-extra.jar"))
                }
                """,
            taskExtraConfig = """classpath.from(files("task-extra.jar"))""",
            antVerifyBody =
                """
                <available resource="extension-extra.marker" property="extension.extra.found" />
                <fail unless="extension.extra.found" message="extension-extra.jar missing" />
                <available resource="task-extra.marker" property="task.extra.found" />
                <fail unless="task.extra.found" message="task-extra.jar missing" />
                """,
        )

        val first = runner(projectDir, "verifyClasspath", "--configuration-cache").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":prepareFakeMps")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":verifyClasspath")?.outcome)

        val second = runner(projectDir, "verifyClasspath", "--configuration-cache").build()
        assertThat(second.output, containsString("Reusing configuration cache."))
        assertEquals(TaskOutcome.SUCCESS, second.task(":verifyClasspath")?.outcome)
    }

    @Test
    fun `antClasspath setFrom replaces MPS Ant convention completely without triggering mpsHome task`(
        @TempDir projectDir: File
    ) {
        writeZip(projectDir.resolve("from-mps.jar"), "from-mps.marker")
        writeZip(projectDir.resolve("custom-extra.jar"), "custom-extra.marker")

        writeClasspathTestBuild(
            projectDir,
            projectName = "ant-classpath-replace",
            fakeMpsFiles = listOf("""file("from-mps.jar")"""),
            extraConfig =
                """
                mps {
                    mpsHome = prepareFakeMps.flatMap { it.destinationDirectory }
                    javaLauncher = javaToolchains.launcherFor { }
                    antClasspath.setFrom(antLibraries, files("custom-extra.jar"))
                }
                """,
            antVerifyBody =
                """
                <available resource="custom-extra.marker" property="custom.found" />
                <fail unless="custom.found" message="custom-extra.jar missing" />
                <available resource="from-mps.marker" property="from.mps.found" />
                <fail if="from.mps.found" message="MPS Ant should have been replaced" />
                """,
        )

        val first = runner(projectDir, "verifyClasspath", "--configuration-cache").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":verifyClasspath")?.outcome)
        assertNull(first.task(":prepareFakeMps"), "setFrom should drop the mpsHome task dependency")

        val second = runner(projectDir, "verifyClasspath", "--configuration-cache").build()
        assertThat(second.output, containsString("Reusing configuration cache."))
        assertEquals(TaskOutcome.SUCCESS, second.task(":verifyClasspath")?.outcome)
        assertNull(second.task(":prepareFakeMps"))
    }

    @Test
    fun `per-task RunAnt classpath setFrom replaces MPS Ant and extension extras without triggering mpsHome task`(
        @TempDir projectDir: File
    ) {
        writeZip(projectDir.resolve("from-mps.jar"), "from-mps.marker")
        writeZip(projectDir.resolve("extension-extra.jar"), "extension-extra.marker")
        writeZip(projectDir.resolve("task-custom.jar"), "task-custom.marker")

        writeClasspathTestBuild(
            projectDir,
            projectName = "ant-classpath-per-task-replace",
            fakeMpsFiles = listOf("""file("from-mps.jar")"""),
            extraConfig =
                """
                mps {
                    mpsHome = prepareFakeMps.flatMap { it.destinationDirectory }
                    javaLauncher = javaToolchains.launcherFor { }
                    antClasspath.from(files("extension-extra.jar"))
                }
                """,
            taskExtraConfig = """classpath.setFrom(antLibraries, files("task-custom.jar"))""",
            antVerifyBody =
                """
                <available resource="task-custom.marker" property="task.custom.found" />
                <fail unless="task.custom.found" message="task-custom.jar missing" />
                <available resource="from-mps.marker" property="from.mps.found" />
                <fail if="from.mps.found" message="MPS Ant should have been replaced" />
                <available resource="extension-extra.marker" property="extension.extra.found" />
                <fail if="extension.extra.found" message="extension-extra.jar should have been replaced" />
                """,
        )

        val first = runner(projectDir, "verifyClasspath", "--configuration-cache").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":verifyClasspath")?.outcome)
        assertNull(first.task(":prepareFakeMps"), "per-task setFrom should drop the mpsHome task dependency")

        val second = runner(projectDir, "verifyClasspath", "--configuration-cache").build()
        assertThat(second.output, containsString("Reusing configuration cache."))
        assertEquals(TaskOutcome.SUCCESS, second.task(":verifyClasspath")?.outcome)
        assertNull(second.task(":prepareFakeMps"))
    }

    @Test
    fun `Groovy DSL antClasspath from appends and setFrom replaces`(@TempDir projectDir: File) {
        writeZip(projectDir.resolve("fake-mps/lib/ant/lib/mps-ant.jar"), "mps-ant.marker")
        writeZip(projectDir.resolve("fake-mps/lib/ant/lib/ant-mps.jar"), "ant-mps.marker")
        writeZip(projectDir.resolve("extra.jar"), "extra.marker")

        projectDir.resolve("settings.gradle").writeText("rootProject.name = 'groovy-ant-classpath'")

        fun writeBuildGradle(antClasspathLine: String) {
            projectDir
                .resolve("build.gradle")
                .writeText(
                    """
                    plugins {
                        id 'com.specificlanguages.mps'
                    }

                    mps {
                        mpsHome = layout.projectDirectory.dir('fake-mps')
                        $antClasspathLine
                    }

                    tasks.register('printClasspath') {
                        def cp = mps.antClasspath
                        doLast {
                            println 'cp=' + cp.files.collect { it.name }.sort()
                        }
                    }
                    """
                        .trimIndent()
                )
        }

        writeBuildGradle("antClasspath.from(files('extra.jar'))")
        val appendFirst = runner(projectDir, "printClasspath", "--configuration-cache").build()
        assertThat(appendFirst.output, containsString("cp=[extra.jar, mps-ant.jar]"))
        val appendSecond = runner(projectDir, "printClasspath", "--configuration-cache").build()
        assertThat(appendSecond.output, containsString("Reusing configuration cache."))
        assertThat(appendSecond.output, containsString("cp=[extra.jar, mps-ant.jar]"))

        writeBuildGradle("antClasspath.setFrom(files('extra.jar'))")
        val replaceFirst = runner(projectDir, "printClasspath", "--configuration-cache").build()
        assertThat(replaceFirst.output, containsString("cp=[extra.jar]"))
        val replaceSecond = runner(projectDir, "printClasspath", "--configuration-cache").build()
        assertThat(replaceSecond.output, containsString("Reusing configuration cache."))
        assertThat(replaceSecond.output, containsString("cp=[extra.jar]"))
    }

    private fun writeClasspathTestBuild(
        projectDir: File,
        projectName: String,
        fakeMpsFiles: List<String>,
        extraConfig: String,
        taskExtraConfig: String = "",
        antVerifyBody: String,
    ) {
        writeMavenCentralSettings(projectDir, projectName)
        val fromLines = fakeMpsFiles.joinToString("\n") { "        from($it)" }
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.RunAnt

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                ${antLibrariesDeclaration().replaceIndent("                ").trimStart()}

                val prepareFakeMps = tasks.register<Sync>("prepareFakeMps") {
                    into(layout.buildDirectory.dir("fake-mps"))
                    into("lib/ant/lib") {
                $fromLines
                    }
                }

                tasks.register<RunAnt>("verifyClasspath") {
                    buildFile = layout.projectDirectory.file("build.xml")
                    targets = listOf("verify")
                    ${taskExtraConfig.trimIndent().replaceIndent("                    ").trimStart()}
                }

                ${extraConfig.trimIndent().replaceIndent("                ").trimStart()}
                """
                    .trimIndent()
            )
        projectDir
            .resolve("build.xml")
            .writeText(
                """
                <project name="verify-classpath">
                    <target name="verify">
                        ${antVerifyBody.trimIndent().replaceIndent("                        ").trimStart()}
                    </target>
                </project>
                """
                    .trimIndent()
            )
    }
}
