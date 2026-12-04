package com.specificlanguages.mps.internal.modulemake

import org.gradle.api.GradleException
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ModuleMakePlanTest {
    private fun module(
        name: String,
        file: File,
        kind: ModuleKind = ModuleKind.SOLUTION,
        dependencies: List<String> = emptyList(),
    ) = ModuleDescriptor(
        kind = kind, name = name, uuid = "uuid-$name", file = file,
        dependencies = dependencies.map { "uuid-$it" }, usedLanguages = emptyList(), javaCompile = JavaCompile.MPS,
    )

    private class FakeFiles(
        private val descriptors: Map<File, ModuleDescriptor>,
        private val projectModules: List<ModuleDescriptor> = emptyList(),
    ) : MpsFiles {
        override fun moduleDescriptor(file: File, what: String) = descriptors.getValue(file)
        override fun projectModules(projectDirectory: File) = projectModules
    }

    @Test
    fun `the build script make makes the build solutions and the modules of the MPS project they need`(@TempDir dir: File) {
        val solutionFile = dir.resolve("build.msd").apply { writeText("") }
        val solution = module("build", solutionFile, dependencies = listOf("plugin", "kit"))
        val plugin = module("plugin", dir.resolve("plugin.msd"))
        val kit = module("kit", dir.resolve("kit.devkit"), kind = ModuleKind.DEVKIT)
        val files = FakeFiles(
            mapOf(solutionFile to solution),
            projectModules = listOf(plugin, kit, module("other", dir.resolve("other.msd"))),
        )
        val builds = listOf(
            PlannedBuild("a", solutionFile, dir.resolve("a.xml"), dir),
            PlannedBuild("b", solutionFile, dir.resolve("b.xml"), dir),
        )

        val make = planBuildScriptMake(builds, files)

        assertEquals(listOf("build", "plugin"), make.targets.map { it.name })
        assertEquals(listOf("kit"), make.closure.map { it.name })
        assertEquals(listOf(dir.resolve("a.xml"), dir.resolve("b.xml")), make.buildFiles)
    }

    @Test
    fun `the build script make fails for a missing build solution`(@TempDir dir: File) {
        val builds = listOf(PlannedBuild("main", dir.resolve("missing.msd"), dir.resolve("build.xml"), dir))

        val e = assertThrows<GradleException> { planBuildScriptMake(builds, FakeFiles(emptyMap())) }
        assertThat(e.message, containsString("not found"))
    }
}
