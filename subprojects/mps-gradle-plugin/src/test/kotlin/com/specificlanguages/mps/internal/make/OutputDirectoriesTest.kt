package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.ExtraOutputRules
import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.GeneratorDeps
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.deps.PathSpec
import com.specificlanguages.mps.deps.SolutionDeps
import java.io.File
import java.nio.file.Path
import org.gradle.api.GradleException
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class OutputDirectoriesTest {
    private val file = Path.of("/project/languages/l/l.mpl").toAbsolutePath()
    private val directory = file.parent.toFile()

    private val language =
        LoadedModule(
            file,
            LanguageDeps(
                "l",
                ModuleId("11111111-1111-1111-1111-111111111111"),
                true,
                emptyList(),
                PathSpec.Relative("source_gen"),
                listOf(
                    PathSpec.Relative("source_gen"),
                    PathSpec.Relative("source_gen.caches"),
                    PathSpec.Relative("classes_gen"),
                    PathSpec.Relative("test_gen"),
                    PathSpec.Relative("test_gen.caches"),
                ),
                emptyMap(),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
                listOf(
                    ModuleId("22222222-2222-2222-2222-222222222222"),
                    ModuleId("33333333-3333-3333-3333-333333333333"),
                ),
            ),
        )
    private val gen1 =
        LoadedModule(
            file,
            GeneratorDeps(
                "l#main",
                ModuleId("22222222-2222-2222-2222-222222222222"),
                language.id,
                true,
                emptyList(),
                PathSpec.Relative("generator/source_gen"),
                listOf(
                    PathSpec.Relative("generator/source_gen"),
                    PathSpec.Relative("generator/source_gen.caches"),
                    PathSpec.Relative("generator/classes_gen"),
                ),
                emptyMap(),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
            ),
        )
    private val gen2 =
        LoadedModule(
            file,
            GeneratorDeps(
                "l#g2",
                ModuleId("33333333-3333-3333-3333-333333333333"),
                language.id,
                true,
                emptyList(),
                PathSpec.Relative("gen2/source_gen"),
                listOf(
                    PathSpec.Relative("gen2/source_gen"),
                    PathSpec.Relative("gen2/source_gen.caches"),
                    PathSpec.Relative("gen2/classes_gen"),
                ),
                emptyMap(),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
            ),
        )
    private val modules = listOf(language, gen1, gen2)

    private fun solution(
        path: String,
        id: String,
        made: Boolean = true,
        outputRoot: PathSpec? = PathSpec.Relative("source_gen"),
        outputs: List<PathSpec> = emptyList(),
        usedLanguages: List<ModuleId> = emptyList(),
        importedDevKits: List<ModuleId> = emptyList(),
    ): LoadedModule =
        LoadedModule(
            Path.of(path).toAbsolutePath(),
            SolutionDeps(
                "s",
                ModuleId(id),
                made,
                emptyList(),
                outputRoot,
                outputs,
                emptyMap(),
                usedLanguages,
                importedDevKits,
                emptyList(),
                emptyList(),
            ),
        )

    @Test
    fun `finds the output directories of a language in its module directory`() {
        assertEquals(
            listOf(
                directory.resolve("classes_gen"),
                directory.resolve("source_gen"),
                directory.resolve("source_gen.caches"),
                directory.resolve("test_gen"),
                directory.resolve("test_gen.caches"),
            ),
            OutputDirectories.STANDARD.of(language).map { it.toFile() },
        )
    }

    @Test
    fun `takes the output directories of generators from their deps`() {
        assertEquals(
            listOf(
                directory.resolve("generator/classes_gen"),
                directory.resolve("generator/source_gen"),
                directory.resolve("generator/source_gen.caches"),
            ),
            OutputDirectories.STANDARD.of(gen1).map { it.toFile() },
        )
        assertEquals(
            listOf(
                directory.resolve("gen2/classes_gen"),
                directory.resolve("gen2/source_gen"),
                directory.resolve("gen2/source_gen.caches"),
            ),
            OutputDirectories.STANDARD.of(gen2).map { it.toFile() },
        )
    }

    @Test
    fun `includes the output directories of plain text and documentation facets`() {
        val sol =
            solution(
                "/project/solutions/s/s.msd",
                "44444444-4444-4444-4444-444444444444",
                outputs =
                    listOf(
                        PathSpec.Relative("doc_gen"),
                        PathSpec.Relative("text_gen"),
                        PathSpec.Relative("text_gen.caches"),
                    ),
            )
        val solutionDirectory = sol.moduleDirectory.toFile()

        assertEquals(
            listOf(
                solutionDirectory.resolve("doc_gen"),
                solutionDirectory.resolve("text_gen"),
                solutionDirectory.resolve("text_gen.caches"),
            ),
            OutputDirectories.STANDARD.of(sol).map { it.toFile() },
        )
    }

    @Test
    fun `a module without outputs has no output directories`() {
        val sol = solution("/project/solutions/s/s.msd", "44444444-4444-4444-4444-444444444444", made = false)
        assertEquals(emptyList<Path>(), OutputDirectories.STANDARD.of(sol))
    }

    @Test
    fun `a devkit has no output directories`() {
        val devKit =
            LoadedModule(
                Path.of("/project/devkits/d/d.devkit").toAbsolutePath(),
                DevKitDeps(
                    "d",
                    ModuleId("55555555-5555-5555-5555-555555555555"),
                    emptyList(),
                    emptyList(),
                    emptyList(),
                    null,
                ),
            )
        assertEquals(emptyList<Path>(), OutputDirectories.STANDARD.of(devKit))
    }

    @Test
    fun `resolves extra output directories relative to the parent of each module's output root`() {
        val docLangId = ModuleId("2374bc90-7e37-41f1-a9c4-c2e35194c36a")
        val outputs =
            OutputDirectories(
                extraOutputsFor = { module ->
                    if (module.id == language.id || module.id == gen1.id || module.id == gen2.id) listOf("doc_gen")
                    else emptyList()
                }
            )
        assertThat(outputs.of(language).map { it.toFile() }, hasItem(directory.resolve("doc_gen")))
        assertThat(outputs.of(gen1).map { it.toFile() }, hasItem(directory.resolve("generator/doc_gen")))
        assertThat(outputs.of(gen2).map { it.toFile() }, hasItem(directory.resolve("gen2/doc_gen")))
        assertEquals(
            mapOf(language.id to listOf("doc_gen")),
            outputs.extraOutputPathsByModuleOf(listOf(language)),
        )
        assertEquals(
            listOf(directory.resolve("doc_gen")),
            outputs.extraOutputDirectoriesOf(listOf(language)),
        )

        val devKitId = ModuleId("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")
        val langWithImports =
            LoadedModule(
                file,
                LanguageDeps(
                    "l",
                    language.id,
                    true,
                    emptyList(),
                    PathSpec.Relative("source_gen"),
                    emptyList(),
                    emptyMap(),
                    listOf(docLangId),
                    listOf(devKitId),
                    emptyList(),
                    emptyList(),
                    emptyList(),
                    emptyList(),
                ),
            )
        val graph = ModuleGraph(listOf(langWithImports))
        val rules =
            ExtraOutputRules(
                byLanguage = mapOf(docLangId to listOf("doc_gen")),
                byDevKit = mapOf(devKitId to listOf("kit_gen")),
                byModule = mapOf(language.id to listOf("extra")),
            )
        assertEquals(
            listOf(directory.resolve("doc_gen"), directory.resolve("extra"), directory.resolve("kit_gen")),
            outputDirectories(graph, rules).extraOutputDirectoriesOf(listOf(langWithImports)),
        )
    }

    @Test
    fun `deduplicates an extra output directory that matches a documentation facet`() {
        val sol =
            solution(
                "/project/solutions/s/s.msd",
                "44444444-4444-4444-4444-444444444444",
                outputs = listOf(PathSpec.Relative("doc_gen")),
            )
        val outputs = OutputDirectories(extraOutputsFor = { listOf("doc_gen") })

        assertEquals(
            listOf(sol.moduleDirectory.toFile().resolve("doc_gen")),
            outputs.of(sol).map { it.toFile() },
        )
    }

    @Test
    fun `skips extra outputs when outputRoot is missing, uses an unresolved macro, or is outside module directory`() {
        val outputs = OutputDirectories(extraOutputsFor = { listOf("doc_gen") })
        for (outputRoot in
            listOf(
                null,
                PathSpec.MacroRelative("other", "src"),
                PathSpec.Relative("../outside/src"),
            )) {
            val module =
                solution("/project/solutions/s/s.msd", "44444444-4444-4444-4444-444444444444", outputRoot = outputRoot)
            assertEquals(emptyList<File>(), outputs.extraOutputDirectoriesOf(listOf(module)))
            assertEquals(emptyMap<ModuleId, List<String>>(), outputs.extraOutputPathsByModuleOf(listOf(module)))
        }
    }

    @Test
    fun `fails when an extra output applies to a module whose outputRoot is the module directory`() {
        val sol =
            solution(
                "/project/solutions/s/s.msd",
                "44444444-4444-4444-4444-444444444444",
                outputRoot = PathSpec.Relative(""),
            )
        val outputs = OutputDirectories(extraOutputsFor = { listOf("doc_gen") })

        val error = assertThrows<GradleException> { outputs.of(sol) }
        assertThat(error.message, containsString("module directory"))
    }

    @Test
    fun `skips extra outputs for modules that make tasks do not make`() {
        val extSolution =
            solution(
                "/project/solutions/ext/ext.msd",
                "66666666-6666-6666-6666-666666666666",
                made = false,
                outputs = listOf(PathSpec.Relative("source_gen")),
            )
        val facetLess =
            solution("/project/solutions/plain/plain.msd", "77777777-7777-7777-7777-777777777777", made = false)
        val devKit =
            LoadedModule(
                Path.of("/project/devkits/d/d.devkit").toAbsolutePath(),
                DevKitDeps(
                    "d",
                    ModuleId("55555555-5555-5555-5555-555555555555"),
                    emptyList(),
                    emptyList(),
                    emptyList(),
                    null,
                ),
            )
        val outputs = OutputDirectories(extraOutputsFor = { listOf("doc_gen") })

        assertEquals(emptyList<File>(), outputs.extraOutputDirectoriesOf(listOf(extSolution, facetLess, devKit)))
        assertEquals(
            emptyMap<ModuleId, List<String>>(),
            outputs.extraOutputPathsByModuleOf(listOf(extSolution, facetLess, devKit)),
        )
        assertThat(
            outputs.of(extSolution).map { it.toFile() },
            not(hasItem(extSolution.moduleDirectory.toFile().resolve("doc_gen"))),
        )
        assertEquals(emptyList<Path>(), outputs.of(facetLess))
        assertEquals(emptyList<Path>(), outputs.of(devKit))
    }

    @Test
    fun `assembleInputsOf excludes caches and gates classes_gen on includeClasses`() {
        val rules = ExtraOutputRules(byModule = mapOf(language.id to listOf("doc_gen", "doc_gen.caches")))
        val outputs = OutputDirectories(extraOutputsFor = { rules.directoriesFor(it.id, emptyList(), emptyList()) })

        assertEquals(
            listOf(
                directory.resolve("source_gen"),
                directory.resolve("test_gen"),
                directory.resolve("doc_gen"),
                directory.resolve("generator/source_gen"),
            ),
            outputs.assembleInputsOf(listOf(language, gen1), includeClasses = false),
        )
        assertEquals(
            listOf(
                directory.resolve("classes_gen"),
                directory.resolve("source_gen"),
                directory.resolve("test_gen"),
                directory.resolve("doc_gen"),
                directory.resolve("generator/classes_gen"),
                directory.resolve("generator/source_gen"),
            ),
            outputs.assembleInputsOf(listOf(language, gen1), includeClasses = true),
        )
    }
}
