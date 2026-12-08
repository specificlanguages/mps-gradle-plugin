package com.specificlanguages.mps

import java.io.File
import java.util.Properties
import org.gradle.testkit.runner.GradleRunner
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** Runs a real Ant through [RunAnt] with a build file that echoes the properties it sees. */
class RunAntPropertiesTest {

    @TempDir lateinit var projectDir: File

    @BeforeEach
    fun setUp() {
        projectDir
            .resolve("settings.gradle.kts")
            .writeText(
                """
                rootProject.name = "run-ant-properties-test"

                dependencyResolutionManagement {
                    repositories {
                        mavenCentral()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun `path and value properties reach Ant without being passed on the command line`() {
        writeBuild(
            taskConfiguration =
                """
                pathProperties.put("my.path", layout.projectDirectory.dir("some/dir").asFile)
                valueProperties.put("my.value", "hello")
            """,
            echoedProperties = listOf("my.path", "my.value"),
        )

        val output = runner("echoProperties", "--info").build().output
        val lines = output.lines().map { it.trim() }

        assertThat(
            lines,
            hasItems(
                "[echo] my.path=${projectDir.canonicalFile.resolve("some/dir").path}",
                "[echo] my.value=hello",
            ),
        )
        assertThat(output, not(containsString("-Dmy.path=")))
        assertThat(output, not(containsString("-Dmy.value=")))
        val antCommandLine = lines.single { it.contains("org.apache.tools.ant.launch.Launcher") }
        assertThat(Regex("-propertyfile").findAll(antCommandLine).count(), equalTo(1))
    }

    @Test
    fun `values reach Ant verbatim, also in antcall without inherited properties`() {
        val awkwardValue = """C:\dir\sub key=value: #not a comment ${'$'}{not.expanded} Žluťoučký kůň"""
        writeBuild(
            taskConfiguration =
                """
                valueProperties.put("my.value", ${kotlinString(awkwardValue)})
            """,
            echoedProperties = emptyList(),
            extraTargets =
                """
                <target name="dump">
                    <echoproperties destfile="${'$'}{basedir}/main.properties" prefix="my."/>
                    <antcall target="dumpInAntcall" inheritall="false"/>
                </target>
                <target name="dumpInAntcall">
                    <echoproperties destfile="${'$'}{basedir}/antcall.properties" prefix="my."/>
                </target>
            """,
            targets = listOf("dump"),
        )

        runner("echoProperties").build()

        assertThat(loadProperties("main.properties").getProperty("my.value"), equalTo(awkwardValue))
        assertThat(loadProperties("antcall.properties").getProperty("my.value"), equalTo(awkwardValue))
    }

    @Test
    fun `artifacts directories become artifacts properties, other properties take precedence`() {
        projectDir.resolve("libs/libA/marker.txt").apply { parentFile.mkdirs() }.writeText("A")
        projectDir.resolve("libs/libB/marker.txt").apply { parentFile.mkdirs() }.writeText("B")
        writeBuild(
            taskConfiguration =
                """
                artifactsDirectories.from(extractLibs.flatMap { it.destinationDirectory }.map { dir ->
                    dir.asFile.listFiles()!!.filter { it.isDirectory }
                })
                pathProperties.put("artifacts.libB", layout.projectDirectory.dir("override").asFile)
            """,
            echoedProperties = listOf("artifacts.libA", "artifacts.libB"),
            extraBuildScript =
                """
                val extractLibs = tasks.register<Sync>("extractLibs") {
                    from("libs")
                    into(layout.buildDirectory.dir("libs"))
                }
            """,
        )

        val lines = runner("echoProperties").build().output.lines().map { it.trim() }

        val root = projectDir.canonicalFile
        assertThat(
            lines,
            hasItems(
                "[echo] artifacts.libA=${root.resolve("build/libs/libA").path}",
                "[echo] artifacts.libB=${root.resolve("override").path}",
            ),
        )
    }

    private fun loadProperties(name: String): Properties =
        Properties().also { properties -> projectDir.resolve(name).inputStream().use { properties.load(it) } }

    /** A Kotlin string literal for [value], for embedding into the generated build script. */
    private fun kotlinString(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\${'$'}") + "\""

    private fun writeBuild(
        taskConfiguration: String,
        echoedProperties: List<String>,
        extraTargets: String = "",
        targets: List<String> = listOf("echo"),
        extraBuildScript: String = "",
    ) {
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
            import com.specificlanguages.mps.RunAnt

            plugins {
                `java-base`
                id("com.specificlanguages.mps")
            }

            val antLibraries = configurations.create("antLibraries")

            dependencies {
                antLibraries("org.apache.ant:ant-launcher:1.10.15")
                antLibraries("org.apache.ant:ant:1.10.15")
            }

            mpsDefaults {
                mpsHome = layout.projectDirectory.dir("fake-mps")
                javaLauncher = javaToolchains.launcherFor { }
                antClasspath.from(antLibraries)
            }

            ${extraBuildScript.trimIndent().replaceIndent("            ").trimStart()}

            tasks.register<RunAnt>("echoProperties") {
                buildFile = layout.projectDirectory.file("build.xml")
                targets = listOf(${targets.joinToString { "\"$it\"" }})
                ${taskConfiguration.trimIndent().replaceIndent("                ").trimStart()}
            }
            """
                    .trimIndent()
            )

        val echoes = echoedProperties.joinToString("\n") { """        <echo message="$it=${'$'}{$it}"/>""" }
        projectDir
            .resolve("build.xml")
            .writeText(
                """
            |<project name="echo">
            |    <target name="echo">
            |$echoes
            |    </target>
            |$extraTargets
            |</project>
            """
                    .trimMargin()
            )
    }

    private fun runner(vararg arguments: String): GradleRunner =
        GradleRunner.create()
            .withProjectDir(projectDir)
            .withPluginClasspath()
            .withArguments(*arguments, "--configuration-cache")
}
