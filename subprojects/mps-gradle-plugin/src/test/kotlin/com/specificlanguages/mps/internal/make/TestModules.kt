package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.Language
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleDescriptors
import com.specificlanguages.mps.scenario.BuildModelXml
import com.specificlanguages.mps.scenario.buildModelXml
import com.specificlanguages.mps.scenario.filePerRootBuildModelXml
import java.io.File

/**
 * Writes module descriptors and build solutions with build models into [dir], for tests of the module graph and of make
 * task planning. Module IDs are the given IDs; descriptors refer to other modules by ID, with the ID as name.
 *
 * Modules get a Java facet with the given `compile` mode, if any, and a model root `models` in their directory. A
 * module with used languages gets a model that uses them in its model root, since the languages that modules use are
 * read from model headers.
 */
internal class TestModules(private val dir: File) {
    fun solution(
        name: String,
        id: String = name,
        dependencies: List<String> = emptyList(),
        design: List<String> = emptyList(),
        scopedDependencies: Map<String, List<String>> = emptyMap(),
        usedLanguages: List<String> = emptyList(),
        compile: String? = "mps",
        modelRoot: String = "models",
        javaLibraries: List<String> = emptyList(),
    ): File {
        modelUsingLanguages("$name/$modelRoot", name, usedLanguages)
        return write(
            "$name/$name.msd",
            """
            <solution name="$name" uuid="$id">
              ${models(modelRoot)}
              ${javaFacet(compile, libraries = javaLibraries)}
              ${dependencies(dependencies, design = design, byScope = scopedDependencies)}
            </solution>
            """,
        )
    }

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
        generatorDevKits: List<String> = emptyList(),
        generatorEngagedLanguages: List<String> = emptyList(),
        generatorExternalTemplates: List<String> = emptyList(),
    ): File {
        modelUsingLanguages("$name/models", name, usedLanguages)
        val hasGeneratorModels =
            generatorUsedLanguages.isNotEmpty() ||
                generatorDevKits.isNotEmpty() ||
                generatorEngagedLanguages.isNotEmpty()
        if (hasGeneratorModels) {
            writeModel(
                "$name/generator/templates",
                "$name.generator.uses",
                generatorUsedLanguages,
                devKits = generatorDevKits,
                engaged = generatorEngagedLanguages,
            )
        }
        return write(
            "$name/$name.mpl",
            """
            <language namespace="$name" uuid="$id">
              ${models("models")}
              ${javaFacet(compile)}
              <generators>${if (generator) "" else "<!--"}
                <generator namespace="$name.generator" uuid="$id-generator">
                  ${if (!hasGeneratorModels) "" else generatorModels()}
                  ${javaFacet(generatorCompile, "generator/")}
                  ${dependencies(generatorDependencies, design = generatorDesign)}
                  <external-templates>
                    ${generatorExternalTemplates.joinToString("") { """<generator generatorUID="$it($it)" />""" }}
                  </external-templates>
                </generator>${if (generator) "" else "-->"}
              </generators>
              ${dependencies(dependencies, generateInto = generateInto)}
              <runtime>${runtimes.joinToString("") { "<dependency>$it($it)</dependency>" }}</runtime>
              <extendedLanguages>
                ${extended.joinToString("") { "<extendedLanguage>$it($it)</extendedLanguage>" }}
              </extendedLanguages>
            </language>
            """,
        )
    }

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
     * A model [name] in the model root `models` of the module with the descriptor [module], whose header uses the
     * languages [languages] and the devkits [devKits] and engages the languages [engaged] on generation.
     */
    fun model(
        module: File,
        name: String,
        languages: List<String> = emptyList(),
        devKits: List<String> = emptyList(),
        engaged: List<String> = emptyList(),
    ): File =
        writeModel(
            "${module.parentFile.relativeTo(dir).invariantSeparatorsPath}/models",
            name,
            languages,
            devKits,
            engaged,
        )

    /** A model `<name>.uses` in [directory] that uses [languages], unless there are none. */
    private fun modelUsingLanguages(directory: String, name: String, languages: List<String>) {
        if (languages.isNotEmpty()) writeModel(directory, "$name.uses", languages)
    }

    private fun writeModel(
        directory: String,
        name: String,
        languages: List<String>,
        devKits: List<String> = emptyList(),
        engaged: List<String> = emptyList(),
    ): File =
        write(
            "$directory/$name.mps",
            """
            <model ref="r:$name($name)">
              <persistence version="9" />
              <languages>
                ${languages.joinToString("") { """<use id="$it" name="$it" version="0" />""" }}
                ${devKits.joinToString("") { """<devkit ref="$it($it)" />""" }}
                ${engaged.joinToString("") { """<engage id="$it" name="$it" />""" }}
              </languages>
            </model>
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
        usedLanguages: List<String> = emptyList(),
        settings: Map<String, BuildSettings> = emptyMap(),
        filePerRoot: Boolean = false,
    ): File {
        val descriptor = solution(name, dependencies = dependencies, usedLanguages = usedLanguages)
        val mpsBuildProjects = buildProjects.map { (mpsBuildProject, modules) ->
            // The base directory is [dir], the parent of the build solution directory.
            BuildModelXml.MpsBuildProject(
                name = mpsBuildProject,
                baseDirectory = "..",
                antBuildScript = "$mpsBuildProject.xml",
                modules = modules.map(::listedModule),
                parallelThreads = settings[mpsBuildProject]?.parallelThreads,
                javaLevel = settings[mpsBuildProject]?.javaLevel,
            )
        }
        if (filePerRoot) {
            filePerRootBuildModelXml(name, mpsBuildProjects).forEach { (fileName, content) ->
                write("$name/models/$name/$fileName", content)
            }
        } else {
            write("$name/models/$name.mps", buildModelXml(name, mpsBuildProjects))
        }
        return descriptor
    }

    private fun listedModule(descriptor: File): BuildModelXml.ListedModule {
        val kind =
            when (descriptor.extension) {
                "mpl" -> BuildModelXml.ListedModule.Kind.LANGUAGE
                "devkit" -> BuildModelXml.ListedModule.Kind.DEVKIT
                else -> BuildModelXml.ListedModule.Kind.SOLUTION
            }
        val module =
            if (descriptor.isFile) ModuleDescriptors.parse(descriptor.toPath(), descriptor.readBytes()).first()
            else null
        return BuildModelXml.ListedModule(
            module?.id()?.value() ?: descriptor.nameWithoutExtension,
            descriptor.nameWithoutExtension,
            kind,
            descriptor.relativeTo(dir).invariantSeparatorsPath,
            (module as? Language)?.generators().orEmpty().map { it.value() },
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
        byScope: Map<String, List<String>> = emptyMap(),
    ): String {
        val scoped =
            listOf(
                ModuleDescriptor.SCOPE_DESIGN to design,
                ModuleDescriptor.SCOPE_GENERATE_INTO to generateInto,
            ) + byScope.entries.map { (scope, targets) -> scope to targets }
        val dependencies = buildList {
            ids.mapTo(this) { "<dependency>$it($it)</dependency>" }
            for ((scope, targets) in scoped) {
                targets.mapTo(this) { """<dependency scope="$scope">$it($it)</dependency>""" }
            }
        }
        return dependencies.joinToString("", "<dependencies>", "</dependencies>")
    }

    private fun generatorModels() =
        """
        <models>
          <modelRoot contentPath="${'$'}{module}/generator" type="default"><sourceRoot location="templates" /></modelRoot>
        </models>
        """

    private fun write(path: String, content: String): File {
        val file = dir.resolve(path)
        file.parentFile.mkdirs()
        file.writeText("""<?xml version="1.0" encoding="UTF-8"?>""" + "\n" + content.trimIndent())
        return file
    }
}
