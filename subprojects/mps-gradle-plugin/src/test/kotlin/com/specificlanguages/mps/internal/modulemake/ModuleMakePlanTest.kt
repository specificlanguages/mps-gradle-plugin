package com.specificlanguages.mps.internal.modulemake

import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import org.gradle.api.GradleException
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ModuleMakePlanTest {
    private fun module(name: String, file: File, dependencies: List<String> = emptyList()) = ModuleDescriptor(
        kind = ModuleKind.SOLUTION, name = name, uuid = "uuid-$name", file = file,
        dependencies = dependencies.map { "uuid-$it" }, usedLanguages = emptyList(), javaCompile = JavaCompile.MPS,
    )

    private class FakeFiles(
        private val descriptors: Map<File, ModuleDescriptor>,
        private val buildProjects: List<BuildProjectInfo> = emptyList(),
        private val projectModules: List<ModuleDescriptor> = emptyList(),
    ) : MpsFiles {
        override fun moduleDescriptor(file: File, what: String) = descriptors.getValue(file)
        override fun buildProjects(buildSolution: ModuleDescriptor, pathVariables: Map<String, File>) = buildProjects
        override fun projectModules(projectDirectory: File) = projectModules
    }

    @Test
    fun `the build script make makes the build solutions and the modules of the MPS project they need`(@TempDir dir: File) {
        val solutionFile = dir.resolve("build.msd").apply { writeText("") }
        val solution = module("build", solutionFile, dependencies = listOf("plugin"))
        val plugin = module("plugin", dir.resolve("plugin.msd"), dependencies = listOf("listed"))
        val listed = module("listed", dir.resolve("listed.msd"))
        val files = FakeFiles(
            mapOf(solutionFile to solution),
            projectModules = listOf(plugin, listed, module("other", dir.resolve("other.msd"))),
        )
        val builds = listOf(
            PlannedBuild("a", true, solutionFile, dir.resolve("a.xml"), dir),
            PlannedBuild("b", false, solutionFile, dir.resolve("b.xml"), dir),
        )

        val make = planBuildScriptMake(builds, madeSeparately = setOf("uuid-listed"), files = files)

        assertEquals(listOf("build", "plugin"), make.targets.map { it.name })
        assertEquals(listOf("listed"), make.closure.map { it.name })
        assertEquals(setOf("uuid-listed"), make.madeSeparately)
        assertEquals(listOf(dir.resolve("a.xml"), dir.resolve("b.xml")), make.buildFiles)
    }

    @Test
    fun `the build script make fails for a missing build solution`(@TempDir dir: File) {
        val builds = listOf(PlannedBuild("main", true, dir.resolve("missing.msd"), dir.resolve("build.xml"), dir))

        val e = assertThrows<GradleException> { planBuildScriptMake(builds, emptySet(), FakeFiles(emptyMap())) }
        assertThat(e.message, containsString("not found"))
    }

    @Test
    fun `main builds get makes of their modules with the build's options`(@TempDir dir: File) {
        val solutionFile = dir.resolve("build.msd").apply { writeText("") }
        val langFile = dir.resolve("lang.msd")
        val buildFile = dir.resolve("build.xml")
        val options = GeneratorOptions(/* strict = */ false, /* parallelThreads = */ 1, /* inplace = */ false, /* hideWarnings = */ false, /* createStaticRefs = */ true)
        val buildProject = BuildProjectInfo(
            name = "main", buildFile = buildFile, modules = listOf(BuildModuleEntry("lang", BuildModuleKind.SOLUTION, langFile)),
            generatorOptions = options, javaLevel = "17", appliesModuleTestsPlugin = false, folderMacros = emptyMap(),
        )
        val files = FakeFiles(
            mapOf(solutionFile to module("build", solutionFile), langFile to module("lang", langFile)),
            buildProjects = listOf(buildProject),
        )

        val makes = planModuleMakes(listOf(PlannedBuild("main", true, solutionFile, buildFile, dir)), emptyMap(), files)

        val lang = makes.single()
        assertEquals("make_lang", lang.cycle.taskName)
        assertEquals("main", lang.cycle.buildName)
        assertEquals(options, lang.generatorOptions)
        assertEquals("17", lang.javaLevel)
    }
}
