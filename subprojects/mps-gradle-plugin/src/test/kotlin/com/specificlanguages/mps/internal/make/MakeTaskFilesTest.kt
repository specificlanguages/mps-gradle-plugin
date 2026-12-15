package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MakeBuildSolutions
import com.specificlanguages.mps.MakeModuleCycle
import com.specificlanguages.mps.modelparser.Generator
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleDescriptors
import com.specificlanguages.mps.modelparser.ModuleId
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

    /** The modules of a descriptor: the module, followed by the generators of a language. */
    private fun parse(path: String, xml: String): List<ModuleDescriptor> =
        ModuleDescriptors.parse(projectDirectory.resolve(path).toPath(), xml.trimIndent().toByteArray())

    /** A language with models in `models`, a Java library, and a generator with templates in `generator/templates`. */
    private val languageModules =
        parse(
            "languages/l/l.mpl",
            """
        <language namespace="l" uuid="11111111-1111-1111-1111-111111111111">
          <models>
            <modelRoot contentPath="${'$'}{module}" type="default"><sourceRoot location="models" /></modelRoot>
          </models>
          <facets>
            <facet type="java" compile="mps">
              <classes generated="true" path="${'$'}{module}/classes_gen" />
              <library location="${'$'}{module}/lib/library.jar" />
            </facet>
          </facets>
          <generators>
            <generator namespace="l#main" uuid="22222222-2222-2222-2222-222222222222">
              <models>
                <modelRoot contentPath="${'$'}{module}/generator" type="default">
                  <sourceRoot location="templates" />
                </modelRoot>
              </models>
              <facets>
                <facet type="java" compile="mps">
                  <classes generated="true" path="${'$'}{module}/generator/classes_gen" />
                </facet>
              </facets>
            </generator>
          </generators>
        </language>
        """,
        )
    private val languageDirectory = projectDirectory.resolve("languages/l")
    private val language = languageModules[0]
    private val generator = languageModules.filterIsInstance<Generator>().single()

    /** A solution with models in `models`. */
    private val solution =
        parse(
                "solutions/s/s.msd",
                """
        <solution name="s" uuid="33333333-3333-3333-3333-333333333333">
          <models>
            <modelRoot contentPath="${'$'}{module}" type="default"><sourceRoot location="models" /></modelRoot>
          </models>
          <facets>
            <facet type="java" compile="mps"><classes generated="true" path="${'$'}{module}/classes_gen" /></facet>
          </facets>
        </solution>
        """,
            )
            .single()
    private val solutionDirectory = projectDirectory.resolve("solutions/s")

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
                    listOf(languageDirectory.resolve("models"), languageDirectory.resolve("lib/library.jar")),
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
                languageDirectory.resolve("source_gen"),
                languageDirectory.resolve("source_gen.caches"),
                languageDirectory.resolve("classes_gen"),
            ),
            makeTaskFiles(listOf(language), emptyList()).outputDirectories,
        )

        val files = makeTaskFiles(listOf(generator), emptyList())

        assertEquals(
            listOf(
                languageDirectory.resolve("generator/source_gen"),
                languageDirectory.resolve("generator/source_gen.caches"),
                languageDirectory.resolve("generator/classes_gen"),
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
                languageDirectory.resolve("source_gen"),
                languageDirectory.resolve("source_gen.caches"),
                languageDirectory.resolve("classes_gen"),
                languageDirectory.resolve("generator/source_gen"),
                languageDirectory.resolve("generator/source_gen.caches"),
                languageDirectory.resolve("generator/classes_gen"),
            ),
            files.dependencyOutputs,
        )
        assertEquals(
            listOf(
                solutionDirectory.resolve("source_gen"),
                solutionDirectory.resolve("source_gen.caches"),
                solutionDirectory.resolve("classes_gen"),
            ),
            files.outputDirectories,
        )
    }

    @Test
    fun `a devkit has no sources or output directories`() {
        val devKit =
            parse("devkits/d/d.devkit", """<dev-kit name="d" uuid="44444444-4444-4444-4444-444444444444" />""").single()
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
