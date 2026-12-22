package com.specificlanguages.mps

import java.io.File

internal const val ANT_VERSION = "1.10.15"

/** Gradle build-script snippet declaring an `antLibraries` configuration with real Ant from Maven Central. */
internal fun antLibrariesDeclaration(): String =
    """
    val antLibraries = configurations.create("antLibraries")

    dependencies {
        antLibraries("org.apache.ant:ant-launcher:$ANT_VERSION")
        antLibraries("org.apache.ant:ant:$ANT_VERSION")
    }
    """
        .trimIndent()

/** Writes a single-project `settings.gradle.kts` resolving dependencies from Maven Central. */
internal fun writeMavenCentralSettings(projectDir: File, projectName: String) {
    projectDir
        .resolve("settings.gradle.kts")
        .writeText(
            """
            rootProject.name = "$projectName"

            dependencyResolutionManagement {
                repositories {
                    mavenCentral()
                }
            }
            """
                .trimIndent()
        )
}

/**
 * Gradle build-script snippet that resolves real Ant from Maven Central and wires `mps.antClasspath` and
 * `mps.javaLauncher` (requiring `java-base` to be applied).
 */
internal fun antClasspathBuildScript(mpsHomeLine: String = ""): String {
    val mpsHome = if (mpsHomeLine.isEmpty()) "" else "$mpsHomeLine\n        "
    return antLibrariesDeclaration() +
        "\n\n" +
        """
        mps {
            ${mpsHome}javaLauncher = the<JavaToolchainService>().launcherFor { }
            antClasspath.setFrom(antLibraries)
        }
        """
            .trimIndent()
}

/**
 * Writes a single-project Gradle build in [projectDir] configured to run real Ant tasks through [RunAnt] without
 * resolving an MPS distribution.
 */
internal fun writeAntTestGradleBuild(
    projectDir: File,
    projectName: String,
    imports: List<String> = emptyList(),
    body: String,
) {
    writeMavenCentralSettings(projectDir, projectName)
    val importLines = imports.joinToString("\n") { "import $it" }
    val header = if (importLines.isEmpty()) "" else "$importLines\n\n"
    projectDir
        .resolve("build.gradle.kts")
        .writeText(
            header +
                """
                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                """
                    .trimIndent() +
                antClasspathBuildScript("""mpsHome = layout.projectDirectory.dir("fake-mps")""") +
                "\n\n" +
                body.trimIndent() +
                "\n"
        )
}
