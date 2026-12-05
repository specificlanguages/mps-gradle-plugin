package com.specificlanguages.mps.internal.modulemake

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class FileSystemMpsFilesTest {
    private val mpsJson = File("etc/test-projects/mps-json").absoluteFile.toPath()

    @Test
    fun `Ant build scripts come from the build models of the build solution`() {
        val files = FileSystemMpsFiles()
        val solution = files.moduleDescriptor(
            mpsJson.resolve("solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd"),
            "build solution",
        )

        assertEquals(listOf(mpsJson.resolve("build.xml")), files.antBuildScripts(solution, emptyMap()))
    }
}
