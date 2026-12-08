package com.specificlanguages.mpsplatformcache

import java.io.File
import org.apache.tools.ant.Project
import org.apache.tools.ant.taskdefs.Tar
import org.apache.tools.ant.taskdefs.Zip

/**
 * Creates the directory of module [group]:[artifact]:[version] in the Maven repository at [repo], with a POM that has
 * no dependencies, and returns the directory.
 */
internal fun createTestModule(repo: File, group: String, artifact: String, version: String): File {
    val moduleDir = repo.resolve("${group.replace('.', '/')}/$artifact/$version")
    moduleDir.mkdirs()
    moduleDir
        .resolve("$artifact-$version.pom")
        .writeText(
            """
        <project>
            <modelVersion>4.0.0</modelVersion>
            <groupId>$group</groupId>
            <artifactId>$artifact</artifactId>
            <version>$version</version>
        </project>
        """
                .trimIndent()
        )
    return moduleDir
}

/** Writes a gzip-compressed tar archive of the files in [baseDir] matching [includes] to [destFile]. */
internal fun writeTarGz(baseDir: File, destFile: File, includes: String = "**") {
    Tar().apply {
        project = Project().apply { init() }
        setBasedir(baseDir)
        setIncludes(includes)
        setDestFile(destFile)
        setCompression(Tar.TarCompressionMethod().apply { value = "gzip" })
        execute()
    }
}

/** Writes a zip archive of the files in [baseDir] to [destFile]. */
internal fun writeZip(baseDir: File, destFile: File) {
    Zip().apply {
        project = Project().apply { init() }
        setBasedir(baseDir)
        setDestFile(destFile)
        execute()
    }
}
