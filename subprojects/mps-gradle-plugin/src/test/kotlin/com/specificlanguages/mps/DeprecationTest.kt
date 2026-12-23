package com.specificlanguages.mps

import java.io.File
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class DeprecationTest {

    @Test
    fun `applying the plugin emits no deprecation warnings`(@TempDir projectDir: File) {
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "deprecation-test"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                plugins {
                    id("com.specificlanguages.mps")
                }
                """
                    .trimIndent()
            )

        runner(projectDir, "help", "--warning-mode=fail").build()
    }
}
