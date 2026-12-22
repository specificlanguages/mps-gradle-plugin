package com.specificlanguages.mps

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.gradle.testkit.runner.GradleRunner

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
