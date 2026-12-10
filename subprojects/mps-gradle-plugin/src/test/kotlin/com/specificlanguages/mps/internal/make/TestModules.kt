package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.scenario.BuildModelXml
import com.specificlanguages.mps.scenario.buildModelXml
import java.io.File

/**
 * Writes module descriptors and build solutions with build models into [dir], for tests of the module graph and of make
 * task planning. Module IDs are the given IDs; descriptors refer to other modules by ID, with the ID as name.
 *
 * Modules get a Java facet with the given `compile` mode, if any, and a model root `models` in their directory.
 */
internal class TestModules(private val dir: File) {
    fun solution(
        name: String,
        id: String = name,
        dependencies: List<String> = emptyList(),
        design: List<String> = emptyList(),
        usedLanguages: List<String> = emptyList(),
        compile: String? = "mps",
        modelRoot: String = "models",
        javaLibraries: List<String> = emptyList(),
    ): File =
        write(
            "$name/$name.msd",
            """
            <solution name="$name" uuid="$id">
              ${models(modelRoot)}
              ${javaFacet(compile, libraries = javaLibraries)}
              ${dependencies(dependencies, design = design)}
              ${languageVersions(usedLanguages)}
            </solution>
            """,
        )

    /** A language with one generator, if [generator], whose ID is the language ID followed by `-generator`. */
    fun language(
        name: String,
        id: String = name,
        generator: Boolean = true,
        dependencies: List<String> = emptyList(),
        usedLanguages: List<String> = emptyList(),
        runtimes: List<String> = emptyList(),
        extended: List<String> = emptyList(),
        generateInto: List<String> = emptyList(),
        compile: String? = "mps",
        generatorCompile: String? = "mps",
        generatorDependencies: List<String> = emptyList(),
        generatorDesign: List<String> = emptyList(),
        generatorUsedLanguages: List<String> = emptyList(),
        generatorExternalTemplates: List<String> = emptyList(),
    ): File =
        write(
            "$name/$name.mpl",
            """
            <language namespace="$name" uuid="$id">
              ${models("models")}
              ${javaFacet(compile)}
              <generators>${if (generator) "" else "<!--"}
                <generator namespace="$name.generator" uuid="$id-generator">
                  ${javaFacet(generatorCompile, "generator/")}
                  ${dependencies(generatorDependencies, design = generatorDesign)}
                  ${languageVersions(generatorUsedLanguages)}
                  <external-templates>
                    ${generatorExternalTemplates.joinToString("") { """<generator generatorUID="$it($it)" />""" }}
                  </external-templates>
                </generator>${if (generator) "" else "-->"}
              </generators>
              ${dependencies(dependencies, generateInto = generateInto)}
              ${languageVersions(usedLanguages)}
              <runtime>${runtimes.joinToString("") { "<dependency>$it($it)</dependency>" }}</runtime>
              <extendedLanguages>
                ${extended.joinToString("") { "<extendedLanguage>$it($it)</extendedLanguage>" }}
              </extendedLanguages>
            </language>
            """,
        )

    fun devkit(
        name: String,
        id: String = name,
        exportedLanguages: List<String> = emptyList(),
        exportedSolutions: List<String> = emptyList(),
        extended: List<String> = emptyList(),
    ): File =
        write(
            "$name/$name.devkit",
            """
            <dev-kit name="$name" uuid="$id">
              <extendedDevKits>
                ${extended.joinToString("") { "<extendedDevKit>$it($it)</extendedDevKit>" }}
              </extendedDevKits>
              ${exportedLanguages.joinToString("") { """<exported-language name="$it($it)" />""" }}
              <exported-solutions>
                ${exportedSolutions.joinToString("") { "<exported-solution>$it($it)</exported-solution>" }}
              </exported-solutions>
            </dev-kit>
            """,
        )

    /**
     * A build solution [name] whose build model has one MPS build project per entry of [buildProjects], named after the
     * key, with the Ant build script `<key>.xml` in [dir], and listing the modules with the descriptors of the value.
     * The MPS build projects take the generator options and Java level of [settings], if there is an entry for them.
     */
    fun buildSolution(
        name: String = "build",
        buildProjects: Map<String, List<File>>,
        dependencies: List<String> = emptyList(),
        settings: Map<String, BuildSettings> = emptyMap(),
    ): File {
        val descriptor = solution(name, dependencies = dependencies)
        val mpsBuildProjects = buildProjects.map { (mpsBuildProject, modules) ->
            // The base directory is [dir], the parent of the build solution directory.
            BuildModelXml.MpsBuildProject(
                name = mpsBuildProject,
                baseDirectory = "..",
                buildFile = "$mpsBuildProject.xml",
                modules = modules.map(::listedModule),
                parallelThreads = settings[mpsBuildProject]?.parallelThreads,
                javaLevel = settings[mpsBuildProject]?.javaLevel,
            )
        }
        write("$name/models/$name.mps", buildModelXml(name, mpsBuildProjects))
        return descriptor
    }

    private fun listedModule(descriptor: File): BuildModelXml.ListedModule {
        val kind =
            when (descriptor.extension) {
                "mpl" -> BuildModelXml.ListedModule.Kind.LANGUAGE
                "devkit" -> BuildModelXml.ListedModule.Kind.DEVKIT
                else -> BuildModelXml.ListedModule.Kind.SOLUTION
            }
        return BuildModelXml.ListedModule(
            descriptor.nameWithoutExtension,
            kind,
            descriptor.relativeTo(dir).invariantSeparatorsPath,
        )
    }

    /** The generator threads and the Java level of an MPS build project. */
    class BuildSettings(val parallelThreads: Int, val javaLevel: String)

    /** The MPS builds of the MPS build projects of [buildSolution], named after them, as [buildSolution] wrote them. */
    fun builds(buildSolution: File, vararg names: String): List<ResolvedMpsBuild> = names.map {
        ResolvedMpsBuild(it, buildSolution, dir.resolve("$it.xml"))
    }

    private fun models(location: String) =
        """
        <models>
          <modelRoot contentPath="${'$'}{module}" type="default"><sourceRoot location="$location" /></modelRoot>
        </models>
        """

    /** A Java facet, with Java libraries at the [libraries] paths relative to the module directory. */
    private fun javaFacet(compile: String?, prefix: String = "", libraries: List<String> = emptyList()) =
        if (compile == null) ""
        else
            """
            <facets>
              <facet type="java" compile="$compile">
                <classes generated="true" path="${'$'}{module}/${prefix}classes_gen" />
                ${libraries.joinToString("") { """<library location="${'$'}{module}/$it" />""" }}
              </facet>
            </facets>
            """

    private fun dependencies(
        ids: List<String>,
        design: List<String> = emptyList(),
        generateInto: List<String> = emptyList(),
    ): String {
        val dependencies = buildList {
            ids.mapTo(this) { "<dependency>$it($it)</dependency>" }
            design.mapTo(this) { """<dependency scope="design">$it($it)</dependency>""" }
            generateInto.mapTo(this) { """<dependency scope="generate-into">$it($it)</dependency>""" }
        }
        return dependencies.joinToString("", "<dependencies>", "</dependencies>")
    }

    private fun languageVersions(ids: List<String>) =
        ids.joinToString("", "<languageVersions>", "</languageVersions>") {
            """<language slang="l:$it:$it" version="0" />"""
        }

    private fun write(path: String, content: String): File {
        val file = dir.resolve(path)
        file.parentFile.mkdirs()
        file.writeText("""<?xml version="1.0" encoding="UTF-8"?>""" + "\n" + content.trimIndent())
        return file
    }
}
