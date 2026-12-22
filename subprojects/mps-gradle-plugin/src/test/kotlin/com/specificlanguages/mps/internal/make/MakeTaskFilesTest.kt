package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MakeBuildSolutions
import com.specificlanguages.mps.MakeModuleCycle
import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.GeneratorDeps
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.deps.PathSpec
import com.specificlanguages.mps.deps.SolutionDeps
import java.io.File
import java.nio.file.Path
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The rules that decide which files make tasks read and write, and so their cache keys and cached outputs. */
class MakeTaskFilesTest {
    private val projectDirectory = Path.of("/project").toAbsolutePath().toFile()
    private val languageFile = projectDirectory.resolve("languages/l/l.mpl").toPath()
    private val languageDirectory = projectDirectory.resolve("languages/l")
    private val language =
        LoadedModule(
            languageFile,
            LanguageDeps(
                "l",
                ModuleId("11111111-1111-1111-1111-111111111111"),
                true,
                listOf(PathSpec.Relative("models"), PathSpec.Relative("lib/library.jar")),
                PathSpec.Relative("source_gen"),
                listOf(
                    PathSpec.Relative("classes_gen"),
                    PathSpec.Relative("source_gen"),
                    PathSpec.Relative("source_gen.caches"),
                ),
                emptyMap(),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
                listOf(ModuleId("22222222-2222-2222-2222-222222222222")),
            ),
        )
    private val generator =
        LoadedModule(
            languageFile,
            GeneratorDeps(
                "l#main",
                ModuleId("22222222-2222-2222-2222-222222222222"),
                language.id,
                true,
                listOf(PathSpec.Relative("generator/templates")),
                PathSpec.Relative("generator/source_gen"),
                listOf(
                    PathSpec.Relative("generator/classes_gen"),
                    PathSpec.Relative("generator/source_gen"),
                    PathSpec.Relative("generator/source_gen.caches"),
                ),
                emptyMap(),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
            ),
        )

    private val solutionDirectory = projectDirectory.resolve("solutions/s")
    private val solution =
        LoadedModule(
            solutionDirectory.resolve("s.msd").toPath(),
            SolutionDeps(
                "s",
                ModuleId("33333333-3333-3333-3333-333333333333"),
                true,
                listOf(PathSpec.Relative("models")),
                PathSpec.Relative("source_gen"),
                listOf(
                    PathSpec.Relative("classes_gen"),
                    PathSpec.Relative("source_gen"),
                    PathSpec.Relative("source_gen.caches"),
                ),
                emptyMap(),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
            ),
        )

    @Test
    fun `the descriptors of the modules to make and of the modules to load are inputs`() {
        val files = makeTaskFiles(listOf(solution), listOf(language, language))

        assertEquals(
            listOf(solutionDirectory.resolve("s.msd"), languageDirectory.resolve("l.mpl")),
            files.modulesToLoad,
        )
    }

    @Test
    fun `the model roots and Java libraries of a module are its sources`() {
        val files = makeTaskFiles(listOf(language, generator), emptyList())

        assertEquals(
            listOf(
                ModuleSourceFiles(
                    ModuleId("11111111-1111-1111-1111-111111111111"),
                    listOf(languageDirectory.resolve("lib/library.jar"), languageDirectory.resolve("models")),
                ),
                ModuleSourceFiles(
                    ModuleId("22222222-2222-2222-2222-222222222222"),
                    listOf(languageDirectory.resolve("generator/templates")),
                ),
            ),
            files.moduleSources,
        )
        assertEquals(listOf(languageDirectory.resolve("l.mpl")), files.modulesToLoad)
    }

    @Test
    fun `a generator is made through the descriptor of its language, which is loaded once`() {
        val files = makeTaskFiles(listOf(generator), listOf(language))

        assertEquals(listOf(languageDirectory.resolve("l.mpl")), files.modulesToLoad)
        assertEquals(
            listOf(ModuleId("11111111-1111-1111-1111-111111111111")),
            files.dependencySources.map { it.moduleId },
        )
    }

    @Test
    fun `other files in the module directory, such as icons, are not inputs`() {
        val files = makeTaskFiles(listOf(language), emptyList())

        val icon = languageDirectory.resolve("icons/concept.png")
        val locations = files.moduleSources.single().locations
        assertTrue(locations.isNotEmpty())
        assertFalse(locations.any { icon.startsWith(it) })
    }

    @Test
    fun `the directories that MPS writes for the modules to make are outputs`() {
        assertEquals(
            listOf(
                languageDirectory.resolve("classes_gen"),
                languageDirectory.resolve("source_gen"),
                languageDirectory.resolve("source_gen.caches"),
            ),
            makeTaskFiles(listOf(language), emptyList()).outputDirectories,
        )

        val files = makeTaskFiles(listOf(generator), emptyList())

        assertEquals(
            listOf(
                languageDirectory.resolve("generator/classes_gen"),
                languageDirectory.resolve("generator/source_gen"),
                languageDirectory.resolve("generator/source_gen.caches"),
            ),
            files.outputDirectories,
        )
    }

    @Test
    fun `the modules to load contribute sources and outputs as inputs, and only the modules to make have outputs`() {
        val files = makeTaskFiles(listOf(solution), listOf(language, generator))

        assertEquals(
            listOf(ModuleId("11111111-1111-1111-1111-111111111111"), ModuleId("22222222-2222-2222-2222-222222222222")),
            files.dependencySources.map { it.moduleId },
        )
        assertEquals(
            listOf(
                languageDirectory.resolve("classes_gen"),
                languageDirectory.resolve("source_gen"),
                languageDirectory.resolve("source_gen.caches"),
                languageDirectory.resolve("generator/classes_gen"),
                languageDirectory.resolve("generator/source_gen"),
                languageDirectory.resolve("generator/source_gen.caches"),
            ),
            files.dependencyOutputs,
        )
        assertEquals(
            listOf(
                solutionDirectory.resolve("classes_gen"),
                solutionDirectory.resolve("source_gen"),
                solutionDirectory.resolve("source_gen.caches"),
            ),
            files.outputDirectories,
        )
    }

    @Test
    fun `a devkit has no sources or output directories`() {
        val devKit =
            LoadedModule(
                projectDirectory.resolve("devkits/d/d.devkit").toPath(),
                DevKitDeps(
                    "d",
                    ModuleId("44444444-4444-4444-4444-444444444444"),
                    emptyList(),
                    emptyList(),
                    emptyList(),
                    null,
                ),
            )
        val files = makeTaskFiles(listOf(solution), listOf(devKit))

        assertEquals(
            listOf(ModuleSourceFiles(ModuleId("44444444-4444-4444-4444-444444444444"), emptyList())),
            files.dependencySources,
        )
        assertEquals(emptyList<File>(), files.dependencyOutputs)
    }

    @Test
    fun `every file input of a make task is fingerprinted by its path relative to its root`() {
        for (taskType in listOf(MakeModuleCycle::class.java, MakeBuildSolutions::class.java)) {
            val fileInputs = taskType.methods.filter { it.isAnnotationPresent(InputFiles::class.java) }
            assertTrue(fileInputs.isNotEmpty())
            for (input in fileInputs) {
                assertEquals(
                    PathSensitivity.RELATIVE,
                    input.getAnnotation(PathSensitive::class.java)?.value,
                    "${taskType.simpleName}.${input.name}",
                )
            }
        }
    }
}
