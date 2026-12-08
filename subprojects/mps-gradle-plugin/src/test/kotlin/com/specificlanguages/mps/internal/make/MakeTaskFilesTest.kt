package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MakeBuildSolutions
import com.specificlanguages.mps.MakeModuleCycle
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleDescriptors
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

    private fun parse(path: String, xml: String): ModuleDescriptor =
        ModuleDescriptors.parse(projectDirectory.resolve(path).toPath(), xml.trimIndent().toByteArray())

    /** A language with models in `models`, a Java library, and a generator with templates in `generator/templates`. */
    private val language =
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

    /** A solution whose model root is its module directory, which holds the directories that MPS writes too. */
    private val solution =
        parse(
            "solutions/s/s.msd",
            """
        <solution name="s" uuid="33333333-3333-3333-3333-333333333333">
          <models><modelRoot contentPath="${'$'}{module}" type="default" /></models>
          <facets>
            <facet type="java" compile="mps"><classes generated="true" path="${'$'}{module}/classes_gen" /></facet>
          </facets>
        </solution>
        """,
        )
    private val solutionDirectory = projectDirectory.resolve("solutions/s")

    /** A solution whose model root is the `solutions` directory, which holds the directories that MPS writes for s. */
    private val solutions =
        parse(
            "solutions/all/all.msd",
            """
        <solution name="all" uuid="44444444-4444-4444-4444-444444444444">
          <models>
            <modelRoot contentPath="${'$'}{module}" type="default"><sourceRoot location=".." /></modelRoot>
          </models>
        </solution>
        """,
        )

    private val context = MakeTaskContext(listOf(language, solution, solutions))

    @Test
    fun `the descriptors of the modules to make and of the modules to load are inputs`() {
        val files = makeTaskFiles(listOf(solution), listOf(language, language), context)

        assertEquals(listOf(solutionDirectory.resolve("s.msd")), files.moduleDescriptors)
        assertEquals(listOf(languageDirectory.resolve("l.mpl")), files.modulesToLoad)
    }

    @Test
    fun `the model roots and Java libraries of a module and its generators are its sources`() {
        val files = makeTaskFiles(listOf(language), emptyList(), context)

        assertEquals(
            listOf(
                ModuleSourceFiles(
                    "11111111-1111-1111-1111-111111111111",
                    listOf(
                        SourceDirectory(languageDirectory.resolve("models"), emptyList()),
                        SourceJar(languageDirectory.resolve("lib/library.jar")),
                        SourceDirectory(languageDirectory.resolve("generator/templates"), emptyList()),
                    ),
                )
            ),
            files.moduleSources,
        )
    }

    @Test
    fun `other files in the module directory, such as icons, are not inputs`() {
        val files = makeTaskFiles(listOf(language), emptyList(), context)

        val icon = languageDirectory.resolve("icons/concept.png")
        val locations = files.moduleSources.single().locations
        assertTrue(locations.isNotEmpty())
        assertFalse(locations.any { icon.startsWith(it.file) })
    }

    @Test
    fun `the directories that MPS writes are left out of a model root that contains them`() {
        val files = makeTaskFiles(listOf(solution), emptyList(), context)

        assertEquals(
            listOf(
                SourceDirectory(
                    solutionDirectory,
                    listOf("source_gen/**", "source_gen.caches/**", "classes_gen/**"),
                )
            ),
            files.moduleSources.single().locations,
        )
    }

    @Test
    fun `the directories that MPS writes for other modules are left out of a model root too`() {
        val files = makeTaskFiles(listOf(solutions), emptyList(), context)

        assertEquals(
            listOf(
                SourceDirectory(
                    projectDirectory.resolve("solutions"),
                    listOf("s/source_gen/**", "s/source_gen.caches/**", "s/classes_gen/**"),
                )
            ),
            files.moduleSources.single().locations,
        )
    }

    @Test
    fun `the directories that MPS writes for a language and its generators are outputs`() {
        val files = makeTaskFiles(listOf(language), emptyList(), context)

        assertEquals(
            listOf(
                languageDirectory.resolve("source_gen"),
                languageDirectory.resolve("source_gen.caches"),
                languageDirectory.resolve("classes_gen"),
                languageDirectory.resolve("generator/source_gen"),
                languageDirectory.resolve("generator/source_gen.caches"),
                languageDirectory.resolve("generator/classes_gen"),
            ),
            files.outputDirectories,
        )
    }

    @Test
    fun `the modules to load contribute sources and outputs as inputs, and only the modules to make have outputs`() {
        val files = makeTaskFiles(listOf(solution), listOf(language), context)

        assertEquals(listOf("11111111-1111-1111-1111-111111111111"), files.dependencySources.map { it.moduleId })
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
    fun `a module cycle make task makes the modules of its cycle and loads their dependencies`() {
        val cycle = ModuleCycle(listOf(solution), "main", listOf(language), emptyList(), false)

        val makeTask = PlannedModuleCycleMakeTask(cycle, GeneratorOptions.DEFAULTS, null)

        val files = makeTaskFiles(makeTask, context)

        assertEquals(makeTaskFiles(listOf(solution), listOf(language), context), files)
    }

    @Test
    fun `the build solution make task doesn't read the outputs of the modules it loads and writes the build scripts`() {
        val buildScript = projectDirectory.resolve("build.xml")
        val makeTask =
            PlannedBuildSolutionMakeTask(
                buildSolutions = listOf(solution),
                dependencies = listOf(language),
                antBuildScripts = listOf(buildScript),
                buildModuleDescriptors = listOf(languageDirectory.resolve("l.mpl")),
            )

        val files = makeTaskFiles(makeTask, context)

        assertEquals(makeTaskFiles(listOf(solution), emptyList(), context).moduleSources, files.moduleSources)
        assertEquals(listOf("11111111-1111-1111-1111-111111111111"), files.dependencySources.map { it.moduleId })
        assertEquals(emptyList<File>(), files.dependencyOutputs)
        assertEquals(listOf(buildScript), files.antBuildScripts)
        assertEquals(listOf(languageDirectory.resolve("l.mpl")), files.buildModuleDescriptors)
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
