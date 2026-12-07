package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.ModuleDescriptors
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.file.Path

class OutputDirectoriesTest {
    private val file = Path.of("/project/languages/l/l.mpl").toAbsolutePath()
    private val directory = file.parent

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
    fun `finds the output directories of a language`() {
        assertEquals(
            listOf(
                directory.resolve("source_gen"),
                directory.resolve("source_gen.caches"),
                directory.resolve("classes_gen"),
                directory.resolve("test_gen"),
                directory.resolve("test_gen.caches"),
            ),
            outputDirectoriesOf(language),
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
            outputDirectoriesOf(language.generators()[0]),
        )
        assertEquals(
            listOf(
                directory.resolve("gen2/source_gen"),
                directory.resolve("gen2/source_gen.caches"),
                directory.resolve("gen2/classes_gen"),
            ),
            outputDirectoriesOf(language.generators()[1]),
        )
    }
}
