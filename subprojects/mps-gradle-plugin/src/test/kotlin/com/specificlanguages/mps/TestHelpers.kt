package com.specificlanguages.mps

import java.io.File
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.gradle.testkit.runner.GradleRunner

/**
 * The cache root shared with the outer Gradle build. The `mps-platform-cache` plugin in test projects uses this
 * directory to avoid re-downloading MPS for every test run.
 *
 * Must be set via the `test.mps-platform-cache.cacheRoot` system property in
 * `subprojects/mps-gradle-plugin/build.gradle.kts`.
 */
private val mpsPlatformCacheRoot: File by lazy {
    File(
        System.getProperty("test.mps-platform-cache.cacheRoot")
            ?: error(
                "System property 'test.mps-platform-cache.cacheRoot' is not set. " +
                    "Configure it in subprojects/mps-gradle-plugin/build.gradle.kts."
            )
    )
}

/**
 * Writes `gradle.properties` in [projectDir] pointing `mps-platform-cache` at [mpsPlatformCacheRoot].
 *
 * Writes the property through [Properties] rather than as plain text: a Windows path contains backslashes, which are
 * escape characters in a properties file and are dropped when read back.
 */
internal fun writeMpsCacheGradleProperties(projectDir: File) {
    projectDir.resolve("gradle.properties").outputStream().use {
        val properties = Properties()
        properties["com.specificlanguages.mps-platform-cache.cacheRoot"] = mpsPlatformCacheRoot.absolutePath
        properties.store(it, null)
    }
}

internal val ISOLATED_PROJECTS_ARGS: Array<String> =
    arrayOf("--configuration-cache", "-Dorg.gradle.unsafe.isolated-projects=true")

internal fun runner(projectDir: File, vararg arguments: String): GradleRunner =
    GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)

internal fun writeZip(file: File, entryName: String) = writeZip(file, mapOf(entryName to "marker"))

internal fun writeZip(file: File, entries: Map<String, String>) {
    file.parentFile.mkdirs()
    ZipOutputStream(file.outputStream()).use { zip ->
        entries.forEach { (name, content) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(content.toByteArray())
            zip.closeEntry()
        }
    }
}

internal fun echoBuildXml(vararg properties: String): String = echoBuildXml(properties.asList())

internal fun echoBuildXml(properties: Iterable<String>, extraTargets: String = ""): String {
    val echoes = properties.joinToString("\n") { """        <echo message="$it=${'$'}{$it}"/>""" }
    val extraSection = if (extraTargets.isEmpty()) "" else "\n$extraTargets"
    return """
        |<project name="echo">
        |    <target name="echo">
        |$echoes
        |    </target>$extraSection
        |</project>
        """
        .trimMargin()
}

/**
 * Gradle Kotlin DSL snippet registering [taskName] to print each input file of [targetTaskName] (typed as
 * [targetTaskType]) that lives under `rootDir`, formatted as `input=<relative/path>`.
 */
internal fun printTaskInputsTask(
    taskName: String,
    targetTaskName: String,
    targetTaskType: String = "com.specificlanguages.mps.MakeModuleCycle",
): String =
    """
    tasks.register("$taskName") {
        val targetTask = tasks.named<$targetTaskType>("$targetTaskName")
        val root = rootDir
        doLast {
            val files = targetTask.get().inputs.files.files
                .filter { it.startsWith(root) }
                .map { it.relativeTo(root).invariantSeparatorsPath }
                .sorted()
            for (f in files) println("input=" + f)
        }
    }
    """
        .trimIndent()

/** Reads all `.properties` records written by test probe workers under `[probeDir]/records`. */
internal fun readProbeRecords(probeDir: File): List<Properties> =
    probeDir
        .resolve("records")
        .listFiles { file -> file.extension == "properties" }
        .orEmpty()
        .map { file -> Properties().apply { file.inputStream().use(::load) } }
