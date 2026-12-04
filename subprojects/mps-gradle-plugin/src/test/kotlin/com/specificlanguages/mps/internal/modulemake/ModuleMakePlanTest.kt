package com.specificlanguages.mps.internal.modulemake

import com.specificlanguages.mps.modelparser.JavaCompile
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleKind
import org.gradle.api.GradleException
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.Optional

class ModuleMakePlanTest {
    private fun module(
        name: String,
        file: File,
        kind: ModuleKind = ModuleKind.SOLUTION,
        dependencies: List<String> = emptyList(),
    ) = ModuleDescriptor(
        /* kind = */ kind, /* name = */ name, /* uuid = */ "uuid-$name", /* file = */ file.toPath(),
        /* dependencies = */ dependencies.map { "uuid-$it" }, /* usedLanguages = */ emptyList(),
        /* extendedLanguages = */ emptyList(), /* runtimes = */ emptyList(), /* generators = */ emptyList(),
        /* externalTemplateGenerators = */ emptyList(), /* javaCompile = */ JavaCompile.MPS,
        /* classesDirectory = */ Optional.empty(), /* hasTestsFacet = */ false,
        /* modelRootDirectories = */ emptyList(), /* exportedLanguages = */ emptyList(),
        /* exportedSolutions = */ emptyList(), /* extendedDevKits = */ emptyList(),
    )

    private class FakeFiles(
        private val descriptors: Map<File, ModuleDescriptor>,
        private val projectModules: List<ModuleDescriptor> = emptyList(),
        private val antBuildScripts: Map<String, List<Path>> = emptyMap(),
    ) : MpsFiles {
        override fun moduleDescriptor(file: Path, description: String) = descriptors.getValue(file.toFile())
        override fun projectModules(projectDirectory: Path) = projectModules
        override fun antBuildScripts(buildSolution: ModuleDescriptor, pathVariables: Map<String, Path>) =
            antBuildScripts[buildSolution.name].orEmpty()
    }

    @Test
    fun `the build script make makes the build solutions and the project modules they need`(@TempDir dir: File) {
        val solutionFile = dir.resolve("build.msd").apply { writeText("") }
        val solution = module("build", solutionFile, dependencies = listOf("plugin", "kit"))
        val plugin = module("plugin", dir.resolve("plugin.msd"))
        val kit = module("kit", dir.resolve("kit.devkit"), kind = ModuleKind.DEVKIT)
        val scripts = listOf(dir.resolve("a.xml").toPath(), dir.resolve("b.xml").toPath())
        val files = FakeFiles(
            mapOf(solutionFile to solution),
            projectModules = listOf(plugin, kit, module("other", dir.resolve("other.msd"))),
            antBuildScripts = mapOf("build" to scripts),
        )
        val builds = listOf(PlannedBuild("a", solutionFile, dir), PlannedBuild("b", solutionFile, dir))

        val make = planBuildScriptMake(builds, emptyMap(), files)

        assertEquals(listOf("build", "plugin"), make.targets.map { it.name })
        assertEquals(listOf("kit"), make.closure.map { it.name })
        assertEquals(scripts, make.antBuildScripts)
        assertEquals(
            listOf("build", "plugin").flatMap {
                listOf(dir.resolve("source_gen"), dir.resolve("source_gen.caches"), dir.resolve("classes_gen"))
            }.map(File::toPath) + scripts,
            make.outputs,
        )
    }

    @Test
    fun `the build script make fails for a missing build solution`(@TempDir dir: File) {
        val builds = listOf(PlannedBuild("main", dir.resolve("missing.msd"), dir))

        val e = assertThrows<GradleException> { planBuildScriptMake(builds, emptyMap(), FakeFiles(emptyMap())) }
        assertThat(e.message, containsString("not found"))
    }
}
