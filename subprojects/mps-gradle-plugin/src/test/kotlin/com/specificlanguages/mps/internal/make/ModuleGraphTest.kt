package com.specificlanguages.mps.internal.make

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ModuleGraphTest {

    @Test
    fun `loads the project modules that the roots depend on, transitively`(@TempDir projectDir: File) {
        val build = solution(projectDir, "build", "1", dependencies = listOf("2"))
        val runtime = solution(projectDir, "runtime", "2", dependencies = listOf("3", "jdk"))
        val util = solution(projectDir, "util", "3")
        solution(projectDir, "unrelated", "4")
        val modules = moduleList(projectDir, build, runtime, util, projectDir.resolve("unrelated/unrelated.msd"))

        assertEquals(listOf(runtime, util), graph(modules).dependencies(listOf(build)))
    }

    @Test
    fun `follows module dependencies, not used languages`(@TempDir projectDir: File) {
        val build = solution(projectDir, "build", "1", usedLanguages = listOf("2"))
        val language = language(projectDir, "lang", "2")
        val modules = moduleList(projectDir, build, language)

        assertEquals(emptyList<File>(), graph(modules).dependencies(listOf(build)))
    }

    @Test
    fun `loads a language with the dependencies of its generators`(@TempDir projectDir: File) {
        val build = solution(projectDir, "build", "1", dependencies = listOf("2"))
        val language = language(projectDir, "lang", "2", generatorDependencies = listOf("3"))
        val runtime = solution(projectDir, "runtime", "3")
        val modules = moduleList(projectDir, build, language, runtime)

        assertEquals(listOf(language, runtime), graph(modules).dependencies(listOf(build)))
    }

    @Test
    fun `reads modules from module lists and other descriptors`(@TempDir dir: File) {
        val ownProject = dir.resolve("own")
        val otherProject = dir.resolve("other")
        val build = solution(ownProject, "build", "1", dependencies = listOf("2"))
        val otherBuild = solution(otherProject, "build", "2", dependencies = listOf("3"))
        val otherRuntime = solution(otherProject, "runtime", "3")
        val ownModules = moduleList(ownProject, build)
        val otherModules = moduleList(otherProject, otherRuntime)

        assertEquals(
            listOf(otherBuild, otherRuntime),
            graph(ownModules, otherModules, descriptors = listOf(otherBuild)).dependencies(listOf(build)),
        )
    }

    @Test
    fun `loads a module once and never a root`(@TempDir projectDir: File) {
        val build = solution(projectDir, "build", "1", dependencies = listOf("2", "3"))
        val otherBuild = solution(projectDir, "other-build", "2", dependencies = listOf("1", "3"))
        val runtime = solution(projectDir, "runtime", "3")
        val modules = moduleList(projectDir, build, otherBuild, runtime)

        val graph = graph(modules, descriptors = listOf(runtime))

        assertEquals(listOf(runtime), graph.dependencies(listOf(build, otherBuild)))
    }

    @Test
    fun `skips modules that a module list names but that do not exist`(@TempDir projectDir: File) {
        val build = solution(projectDir, "build", "1", dependencies = listOf("2"))
        val modules = moduleList(projectDir, build, projectDir.resolve("missing/missing.msd"))

        assertEquals(emptyList<File>(), graph(modules).dependencies(listOf(build)))
    }

    @Test
    fun `treats a missing module list as listing no modules`(@TempDir projectDir: File) {
        val build = solution(projectDir, "build", "1", dependencies = listOf("2"))

        val missingModules = projectDir.resolve(".mps/modules.xml")

        assertEquals(emptyList<File>(), graph(missingModules).dependencies(listOf(build)))
    }

    @Test
    fun `leaves out descriptors that do not exist`(@TempDir projectDir: File) {
        val missing = projectDir.resolve("missing/missing.msd")

        assertNull(graph(descriptors = listOf(missing)).module(missing))
    }

    private fun graph(vararg moduleLists: File, descriptors: List<File> = emptyList()) =
        ModuleGraph.read(moduleLists.toList(), descriptors)

    private fun solution(
        projectDir: File,
        name: String,
        id: String,
        dependencies: List<String> = emptyList(),
        usedLanguages: List<String> = emptyList(),
    ): File =
        write(
            projectDir.resolve("$name/$name.msd"),
            """
        <solution name="$name" uuid="$id">
          ${dependencies(dependencies)}
          <languageVersions>
            ${usedLanguages.joinToString("\n") { """<language slang="l:$it:$it" version="0" />""" }}
          </languageVersions>
        </solution>
        """,
        )

    private fun language(
        projectDir: File,
        name: String,
        id: String,
        generatorDependencies: List<String> = emptyList(),
    ): File =
        write(
            projectDir.resolve("$name/$name.mpl"),
            """
        <language namespace="$name" uuid="$id">
          <generators>
            <generator namespace="$name.generator" uuid="$id-generator">
              ${dependencies(generatorDependencies)}
            </generator>
          </generators>
        </language>
        """,
        )

    private fun dependencies(ids: List<String>) =
        ids.joinToString("", "<dependencies>", "</dependencies>") { "<dependency>$it($it)</dependency>" }

    private fun moduleList(projectDir: File, vararg descriptors: File): File =
        write(
            projectDir.resolve(".mps/modules.xml"),
            """
        <project version="4">
          <component name="MPSProject">
            <projectModules>
              ${descriptors.joinToString("\n") { modulePath(projectDir, it) }}
            </projectModules>
          </component>
        </project>
        """,
        )

    private fun modulePath(projectDir: File, descriptor: File) =
        """<modulePath path="${'$'}PROJECT_DIR${'$'}/${descriptor.relativeTo(projectDir).invariantSeparatorsPath}" />"""

    private fun write(file: File, content: String): File {
        file.parentFile.mkdirs()
        file.writeText("""<?xml version="1.0" encoding="UTF-8"?>""" + "\n" + content.trimIndent())
        return file
    }
}
