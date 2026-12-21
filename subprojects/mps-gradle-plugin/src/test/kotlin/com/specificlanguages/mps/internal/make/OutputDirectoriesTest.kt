package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.ExtraOutputRules
import com.specificlanguages.mps.modelparser.ModelLanguageImports
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleDescriptors
import com.specificlanguages.mps.modelparser.ModuleId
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

    /** A language, followed by its generators. */
    private val modules =
        ModuleDescriptors.parse(
            file,
            """
            <language namespace="l" uuid="11111111-1111-1111-1111-111111111111">
              <facets>
                <facet type="java" compile="mps"><classes generated="true" path="${'$'}{module}/classes_gen" /></facet>
                <facet type="tests" />
              </facets>
              <generators>
                <generator namespace="l#main" uuid="22222222-2222-2222-2222-222222222222">
                  <facets>
                    <facet type="java" compile="mps">
                      <classes generated="true" path="${'$'}{module}/generator/classes_gen" />
                    </facet>
                  </facets>
                </generator>
                <generator namespace="l#g2" uuid="33333333-3333-3333-3333-333333333333"
                           generatorOutputPath="${'$'}{module}/gen2/source_gen">
                  <facets>
                    <facet type="java" compile="mps"><classes generated="true" path="${'$'}{module}/gen2/classes_gen" /></facet>
                  </facets>
                </generator>
              </generators>
            </language>
            """
                .trimIndent()
                .toByteArray(),
        )
    private val language = modules[0]

    private fun parseModule(path: String, xml: String): ModuleDescriptor =
        ModuleDescriptors.parse(Path.of(path).toAbsolutePath(), xml.trimIndent().toByteArray()).single()

    @Test
    fun `finds the output directories of a language in its module directory`() {
        assertEquals(
            listOf(
                directory.resolve("source_gen"),
                directory.resolve("source_gen.caches"),
                directory.resolve("classes_gen"),
                directory.resolve("test_gen"),
                directory.resolve("test_gen.caches"),
            ),
            OutputDirectories.STANDARD.of(language).map { it.toFile() },
        )
    }

    @Test
    fun `takes the output directories of generators from their descriptors`() {
        assertEquals(
            listOf(
                directory.resolve("generator/source_gen"),
                directory.resolve("generator/source_gen.caches"),
                directory.resolve("generator/classes_gen"),
            ),
            OutputDirectories.STANDARD.of(modules[1]).map { it.toFile() },
        )
        assertEquals(
            listOf(
                directory.resolve("gen2/source_gen"),
                directory.resolve("gen2/source_gen.caches"),
                directory.resolve("gen2/classes_gen"),
            ),
            OutputDirectories.STANDARD.of(modules[2]).map { it.toFile() },
        )
    }

    @Test
    fun `includes the output directories of plain text and documentation facets`() {
        val solution =
            parseModule(
                "/project/solutions/s/s.msd",
                """
                <solution name="s" uuid="44444444-4444-4444-4444-444444444444">
                  <facets>
                    <facet type="plaintext" root="${'$'}{module}/text_gen" />
                    <facet type="documentation" />
                  </facets>
                </solution>
                """,
            )
        val solutionDirectory = solution.moduleDirectory().toFile()

        assertEquals(
            listOf(
                solutionDirectory.resolve("text_gen"),
                solutionDirectory.resolve("text_gen.caches"),
                solutionDirectory.resolve("doc_gen"),
            ),
            OutputDirectories.STANDARD.of(solution).map { it.toFile() },
        )
    }

    @Test
    fun `a module without facets that MPS generates into has no output directories`() {
        val solution =
            parseModule(
                "/project/solutions/s/s.msd",
                """<solution name="s" uuid="44444444-4444-4444-4444-444444444444" />""",
            )

        assertEquals(emptyList<Path>(), OutputDirectories.STANDARD.of(solution))
    }

    @Test
    fun `a devkit has no output directories`() {
        val devKit =
            parseModule(
                "/project/devkits/d/d.devkit",
                """<dev-kit name="d" uuid="55555555-5555-5555-5555-555555555555" />""",
            )

        assertEquals(emptyList<Path>(), OutputDirectories.STANDARD.of(devKit))
    }

    @Test
    fun `resolves extra output directories relative to the parent of each module's output root`() {
        val docLangId = ModuleId("2374bc90-7e37-41f1-a9c4-c2e35194c36a")
        val outputs =
            OutputDirectories(
                extraOutputsFor = { module ->
                    if (
                        module.id() == language.id() || module.id() == modules[1].id() || module.id() == modules[2].id()
                    ) {
                        listOf("doc_gen")
                    } else {
                        emptyList()
                    }
                }
            )
        // Language: default outputRoot ${module}/source_gen -> ${module}/doc_gen
        assertEquals(
            listOf(
                directory.resolve("source_gen"),
                directory.resolve("source_gen.caches"),
                directory.resolve("classes_gen"),
                directory.resolve("test_gen"),
                directory.resolve("test_gen.caches"),
                directory.resolve("doc_gen"),
            ),
            outputs.of(language).map { it.toFile() },
        )
        // First generator: default outputRoot ${module}/generator/source_gen -> ${module}/generator/doc_gen
        assertEquals(
            listOf(
                directory.resolve("generator/source_gen"),
                directory.resolve("generator/source_gen.caches"),
                directory.resolve("generator/classes_gen"),
                directory.resolve("generator/doc_gen"),
            ),
            outputs.of(modules[1]).map { it.toFile() },
        )
        // Second generator: custom outputRoot ${module}/gen2/source_gen -> ${module}/gen2/doc_gen
        assertEquals(
            listOf(
                directory.resolve("gen2/source_gen"),
                directory.resolve("gen2/source_gen.caches"),
                directory.resolve("gen2/classes_gen"),
                directory.resolve("gen2/doc_gen"),
            ),
            outputs.of(modules[2]).map { it.toFile() },
        )
        assertEquals(
            mapOf(language.id() to listOf("doc_gen")),
            outputs.extraOutputPathsByModuleOf(listOf(language)),
        )
        assertEquals(
            listOf(directory.resolve("doc_gen")),
            outputs.extraOutputDirectoriesOf(listOf(language)),
        )
        // Graph-backed helper combines language, devkit, and module rules
        val devKitId = ModuleId("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")
        val graph =
            ModuleGraph(
                modules,
                mapOf(
                    language.id() to ModelLanguageImports(sortedSetOf(docLangId), sortedSetOf(devKitId), sortedSetOf())
                ),
            )
        val rules =
            ExtraOutputRules(
                byLanguage = mapOf(docLangId to listOf("doc_gen")),
                byDevKit = mapOf(devKitId to listOf("kit_gen")),
                byModule = mapOf(language.id() to listOf("extra")),
            )
        assertEquals(
            listOf(directory.resolve("doc_gen"), directory.resolve("extra"), directory.resolve("kit_gen")),
            outputDirectories(graph, rules).extraOutputDirectoriesOf(listOf(language)),
        )
    }

    @Test
    fun `deduplicates an extra output directory that matches a documentation facet`() {
        val solution =
            parseModule(
                "/project/solutions/s/s.msd",
                """
                <solution name="s" uuid="44444444-4444-4444-4444-444444444444">
                  <facets><facet type="documentation" /></facets>
                </solution>
                """,
            )
        val outputs = OutputDirectories(extraOutputsFor = { listOf("doc_gen") })

        assertEquals(
            listOf(solution.moduleDirectory().toFile().resolve("doc_gen")),
            outputs.of(solution).map { it.toFile() },
        )
    }

    @Test
    fun `skips extra outputs when outputRoot is missing, uses another path variable, or is outside module directory`() {
        fun solution(outputPathAttr: String) =
            parseModule(
                "/project/solutions/s/s.msd",
                """
                <solution name="s" uuid="44444444-4444-4444-4444-444444444444" $outputPathAttr>
                  <facets><facet type="java" compile="mps" /></facets>
                </solution>
                """,
            )

        val outputs = OutputDirectories(extraOutputsFor = { listOf("doc_gen") })
        for (attr in
            listOf(
                """generatorOutputPath=""""",
                """generatorOutputPath="${'$'}{other}/src"""",
                """generatorOutputPath="${'$'}{module}/../outside/src"""",
            )) {
            val module = solution(attr)
            assertEquals(emptyList<File>(), outputs.extraOutputDirectoriesOf(listOf(module)))
            assertEquals(emptyMap<ModuleId, List<String>>(), outputs.extraOutputPathsByModuleOf(listOf(module)))
        }
    }

    @Test
    fun `fails when an extra output applies to a module whose outputRoot is the module directory`() {
        val solution =
            parseModule(
                "/project/solutions/s/s.msd",
                """
                <solution name="s" uuid="44444444-4444-4444-4444-444444444444" generatorOutputPath="${'$'}{module}">
                  <facets><facet type="java" compile="mps" /></facets>
                </solution>
                """,
            )
        val outputs = OutputDirectories(extraOutputsFor = { listOf("doc_gen") })

        val error = assertThrows<GradleException> { outputs.of(solution) }
        assertThat(error.message, containsString("module directory"))
    }

    @Test
    fun `skips extra outputs for modules that make tasks do not make`() {
        val extSolution =
            parseModule(
                "/project/solutions/ext/ext.msd",
                """
                <solution name="ext" uuid="66666666-6666-6666-6666-666666666666">
                  <facets><facet type="java" compile="ext" /></facets>
                </solution>
                """,
            )
        val facetLess =
            parseModule(
                "/project/solutions/plain/plain.msd",
                """<solution name="plain" uuid="77777777-7777-7777-7777-777777777777" />""",
            )
        val devKit =
            parseModule(
                "/project/devkits/d/d.devkit",
                """<dev-kit name="d" uuid="55555555-5555-5555-5555-555555555555" />""",
            )
        val outputs = OutputDirectories(extraOutputsFor = { listOf("doc_gen") })

        assertEquals(emptyList<File>(), outputs.extraOutputDirectoriesOf(listOf(extSolution, facetLess, devKit)))
        assertEquals(
            emptyMap<ModuleId, List<String>>(),
            outputs.extraOutputPathsByModuleOf(listOf(extSolution, facetLess, devKit)),
        )
        assertThat(
            outputs.of(extSolution).map { it.toFile() },
            not(hasItem(extSolution.moduleDirectory().toFile().resolve("doc_gen"))),
        )
        assertEquals(emptyList<Path>(), outputs.of(facetLess))
        assertEquals(emptyList<Path>(), outputs.of(devKit))
    }
}
