package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.ModuleDescriptors
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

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
            outputDirectoriesOf(language).map { it.toFile() },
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
            outputDirectoriesOf(modules[1]).map { it.toFile() },
        )
        assertEquals(
            listOf(
                directory.resolve("gen2/source_gen"),
                directory.resolve("gen2/source_gen.caches"),
                directory.resolve("gen2/classes_gen"),
            ),
            outputDirectoriesOf(modules[2]).map { it.toFile() },
        )
    }

    @Test
    fun `includes the output directories of plain text and documentation facets`() {
        val solutionFile = Path.of("/project/solutions/s/s.msd").toAbsolutePath()
        val solution =
            ModuleDescriptors.parse(
                    solutionFile,
                    """
                    <solution name="s" uuid="44444444-4444-4444-4444-444444444444">
                      <facets>
                        <facet type="plaintext" root="${'$'}{module}/text_gen" />
                        <facet type="documentation" />
                      </facets>
                    </solution>
                    """
                        .trimIndent()
                        .toByteArray(),
                )
                .single()
        val solutionDirectory = solutionFile.parent.toFile()

        assertEquals(
            listOf(
                solutionDirectory.resolve("text_gen"),
                solutionDirectory.resolve("text_gen.caches"),
                solutionDirectory.resolve("doc_gen"),
            ),
            outputDirectoriesOf(solution).map { it.toFile() },
        )
    }

    @Test
    fun `a module without facets that MPS generates into has no output directories`() {
        val solution =
            ModuleDescriptors.parse(
                    Path.of("/project/solutions/s/s.msd").toAbsolutePath(),
                    """<solution name="s" uuid="44444444-4444-4444-4444-444444444444" />""".toByteArray(),
                )
                .single()

        assertEquals(emptyList<Path>(), outputDirectoriesOf(solution))
    }

    @Test
    fun `a devkit has no output directories`() {
        val devKit =
            ModuleDescriptors.parse(
                    Path.of("/project/devkits/d/d.devkit").toAbsolutePath(),
                    """<dev-kit name="d" uuid="55555555-5555-5555-5555-555555555555" />""".toByteArray(),
                )
                .single()

        assertEquals(emptyList<Path>(), outputDirectoriesOf(devKit))
    }
}
