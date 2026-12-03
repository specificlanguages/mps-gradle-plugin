package com.specificlanguages.mps.internal.modulemake

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class ModuleDescriptorsTest {
    private val moduleDirectory = File("/project/languages/my.lang")

    private fun parse(content: String) =
        parseModuleDescriptor(moduleDirectory.resolve("my.lang.mpl"), content.trimIndent().toByteArray())

    @Test
    fun `names output folders by module and path relative to the module folder`() {
        val language = parse(
            """
            <language namespace="my.lang" uuid="11111111-1111-1111-1111-111111111111">
              <facets>
                <facet type="java" compile="mps"><classes generated="true" path="${'$'}{module}/classes_gen" /></facet>
                <facet type="tests" />
              </facets>
              <generators>
                <generator namespace="my.lang.gen" uuid="22222222-2222-2222-2222-222222222222">
                  <facets>
                    <facet type="java" compile="mps"><classes generated="true" path="${'$'}{module}/generator/classes_gen" /></facet>
                  </facets>
                </generator>
              </generators>
            </language>
            """
        )

        assertEquals(
            mapOf(
                "my.lang/source_gen" to moduleDirectory.resolve("source_gen"),
                "my.lang/source_gen.caches" to moduleDirectory.resolve("source_gen.caches"),
                "my.lang/classes_gen" to moduleDirectory.resolve("classes_gen"),
                "my.lang/test_gen" to moduleDirectory.resolve("test_gen"),
                "my.lang/test_gen.caches" to moduleDirectory.resolve("test_gen.caches"),
            ),
            language.namedOutputDirectories()
        )
        assertEquals(
            mapOf(
                "my.lang.gen/generator/source_gen" to moduleDirectory.resolve("generator/source_gen"),
                "my.lang.gen/generator/source_gen.caches" to moduleDirectory.resolve("generator/source_gen.caches"),
                "my.lang.gen/generator/classes_gen" to moduleDirectory.resolve("generator/classes_gen"),
            ),
            language.generators.single().namedOutputDirectories()
        )
    }

    @Test
    fun `keeps model roots and libraries inside the module, drops those under other path macros`() {
        val solution = parse(
            """
            <solution name="my.lang" uuid="11111111-1111-1111-1111-111111111111">
              <models>
                <modelRoot contentPath="${'$'}{module}" type="default"><sourceRoot location="models" /></modelRoot>
                <modelRoot contentPath="${'$'}{module}" type="java_classes"><sourceRoot location="lib/a.jar" /></modelRoot>
                <modelRoot contentPath="${'$'}{mps_home}/lib" type="java_classes"><sourceRoot path="${'$'}{mps_home}/lib/b.jar" /></modelRoot>
              </models>
              <facets>
                <facet type="java" compile="ext">
                  <library location="${'$'}{module}/lib/a.jar" />
                  <library location="${'$'}{mps_home}/lib/b.jar" />
                </facet>
              </facets>
            </solution>
            """
        )

        assertEquals(
            listOf(moduleDirectory.resolve("models"), moduleDirectory.resolve("lib/a.jar")),
            solution.modelRootDirectories
        )
        assertEquals(listOf(moduleDirectory.resolve("lib/a.jar")), solution.libraries)
    }
}
