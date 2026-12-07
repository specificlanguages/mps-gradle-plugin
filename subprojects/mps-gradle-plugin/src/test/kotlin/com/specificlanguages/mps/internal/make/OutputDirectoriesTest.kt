package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.ModuleDescriptors
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.file.Path

class OutputDirectoriesTest {
    private val file = Path.of("/project/languages/l/l.mpl").toAbsolutePath()
    private val directory = file.parent.toFile()

    private val language = ModuleDescriptors.parse(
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
        """.trimIndent().toByteArray(),
    )

    @Test
    fun `names the output directories of a language by module and path relative to the module directory`() {
        assertEquals(
            mapOf(
                "l/source_gen" to directory.resolve("source_gen"),
                "l/source_gen.caches" to directory.resolve("source_gen.caches"),
                "l/classes_gen" to directory.resolve("classes_gen"),
                "l/test_gen" to directory.resolve("test_gen"),
                "l/test_gen.caches" to directory.resolve("test_gen.caches"),
            ),
            namedOutputDirectoriesOf(language),
        )
    }

    @Test
    fun `takes the output directories of generators from their descriptors`() {
        assertEquals(
            mapOf(
                "l#main/generator/source_gen" to directory.resolve("generator/source_gen"),
                "l#main/generator/source_gen.caches" to directory.resolve("generator/source_gen.caches"),
                "l#main/generator/classes_gen" to directory.resolve("generator/classes_gen"),
            ),
            namedOutputDirectoriesOf(language.generators()[0]),
        )
        assertEquals(
            mapOf(
                "l#g2/gen2/source_gen" to directory.resolve("gen2/source_gen"),
                "l#g2/gen2/source_gen.caches" to directory.resolve("gen2/source_gen.caches"),
                "l#g2/gen2/classes_gen" to directory.resolve("gen2/classes_gen"),
            ),
            namedOutputDirectoriesOf(language.generators()[1]),
        )
    }

    @Test
    fun `includes the output directories of plain text and documentation facets`() {
        val solutionFile = Path.of("/project/solutions/s/s.msd").toAbsolutePath()
        val solution = ModuleDescriptors.parse(
            solutionFile,
            """
            <solution name="s" uuid="44444444-4444-4444-4444-444444444444">
              <facets>
                <facet type="plaintext" root="${'$'}{module}/text_gen" />
                <facet type="documentation" />
              </facets>
            </solution>
            """.trimIndent().toByteArray(),
        )
        val solutionDirectory = solutionFile.parent.toFile()

        assertEquals(
            mapOf(
                "s/text_gen" to solutionDirectory.resolve("text_gen"),
                "s/text_gen.caches" to solutionDirectory.resolve("text_gen.caches"),
                "s/doc_gen" to solutionDirectory.resolve("doc_gen"),
            ),
            namedOutputDirectoriesOf(solution),
        )
    }

    @Test
    fun `a module without facets that MPS generates into has no output directories`() {
        val solution = ModuleDescriptors.parse(
            Path.of("/project/solutions/s/s.msd").toAbsolutePath(),
            """<solution name="s" uuid="44444444-4444-4444-4444-444444444444" />""".toByteArray(),
        )

        assertEquals(emptyList<Path>(), outputDirectoriesOf(solution))
    }
}
