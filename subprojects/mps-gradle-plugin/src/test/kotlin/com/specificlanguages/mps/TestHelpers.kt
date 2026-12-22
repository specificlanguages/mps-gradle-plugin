package com.specificlanguages.mps

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.gradle.testkit.runner.GradleRunner

internal fun runner(projectDir: File, vararg arguments: String): GradleRunner =
    GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)

internal fun writeZip(file: File, entryName: String) {
    file.parentFile.mkdirs()
    ZipOutputStream(file.outputStream()).use { zip ->
        zip.putNextEntry(ZipEntry(entryName))
        zip.write("marker".toByteArray())
        zip.closeEntry()
    }
}
