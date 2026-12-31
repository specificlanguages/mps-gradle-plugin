package com.specificlanguages.mps.scenario

import com.specificlanguages.mps.writeMpsCacheGradleProperties
import java.io.File

/**
 * The `mps-json` test project with `mps.makeModulesSeparately()`, made by the MPS that its build script declares, from
 * the MPS platform cache of the plugin's own build. Its make tasks are `make_com.specificlanguages.json`,
 * `make_com.specificlanguages.json.build.common` and `makeBuildSolutionsUsingWorker`.
 */
internal object MpsJsonFixture : ScenarioMpsProject {
    const val LANGUAGE = "com.specificlanguages.json"

    /** The directory of the Gradle build in the test projects. */
    val directory = File("etc/test-projects/mps-json")

    /** Writes the project into [projectDir], without a build cache. */
    fun writeTo(projectDir: File) {
        directory.copyRecursively(projectDir)
        writeMpsCacheGradleProperties(projectDir)
        projectDir.resolve("build.gradle.kts").appendText("\nmps { makeModulesSeparately() }\n")
    }

    override fun writeTo(projectDir: File, buildCache: File) {
        writeTo(projectDir)
        projectDir
            .resolve("settings.gradle.kts")
            .appendText("\nbuildCache { local { directory = file(\"${buildCache.invariantSeparatorsPath}\") } }\n")
    }

    override fun moduleDirectory(module: String): String {
        require(module == LANGUAGE) { "No module $module in mps-json." }
        return "languages/$LANGUAGE"
    }

    override fun model(module: String): String = "${moduleDirectory(module)}/models/$LANGUAGE.editor.mps"
}
