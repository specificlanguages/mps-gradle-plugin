package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.BuildGeneratorOptionsDeps
import com.specificlanguages.mps.deps.BuildProjectDeps
import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.GenerationPlanDeps
import com.specificlanguages.mps.deps.GeneratorDeps
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ListedModuleDeps
import com.specificlanguages.mps.deps.ListedModuleKind
import com.specificlanguages.mps.deps.ModuleDeps
import com.specificlanguages.mps.deps.ModuleDepsFile
import com.specificlanguages.mps.deps.ModuleDepsJson
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.deps.NodeReference
import com.specificlanguages.mps.deps.PathSpec
import com.specificlanguages.mps.deps.SolutionDeps
import com.specificlanguages.mps.scenario.BuildModelXml
import com.specificlanguages.mps.scenario.buildModelXml
import com.specificlanguages.mps.scenario.filePerRootBuildModelXml
import java.io.File
import java.util.UUID

/**
 * Writes module descriptors, sibling `<descriptor>.deps.json` files, and build solutions into [dir], for tests of the
 * module graph and of make task planning. Module IDs are the given IDs; descriptors refer to other modules by ID, with
 * the ID as name.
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
        val descriptor =
            write(
                "$name/$name.msd",
                """
                <solution name="$name" uuid="$id">
                  ${models(modelRoot)}
                  ${javaFacet(compile, libraries = javaLibraries)}
                  ${dependenciesXml(dependencies, design = design, byScope = scopedDependencies)}
                </solution>
                """,
            )
        val outputs = standardOutputs(compile, "")
        val deps =
            SolutionDeps(
                name,
                ModuleId(id),
                compile != null && compile != "ext",
                (listOf(modelRoot) + javaLibraries).map { PathSpec.Relative(it) },
                if (compile != null) PathSpec.Relative("source_gen") else null,
                outputs.map { PathSpec.Relative(it) },
                dependenciesMap(dependencies, design = design, byScope = scopedDependencies),
                usedLanguages.map(::ModuleId),
                emptyList(),
                emptyList(),
                emptyList(),
            )
        writeDeps(descriptor, listOf(deps))
        return descriptor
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
        val descriptor =
            write(
                "$name/$name.mpl",
                """
                <language namespace="$name" uuid="$id">
                  ${models("models")}
                  ${javaFacet(compile)}
                  <generators>${if (generator) "" else "<!--"}
                    <generator namespace="$name.generator" uuid="$id-generator">
                      ${if (!hasGeneratorModels) "" else generatorModels()}
                      ${javaFacet(generatorCompile, "generator/")}
                      ${dependenciesXml(generatorDependencies, design = generatorDesign)}
                      <external-templates>
                        ${generatorExternalTemplates.joinToString("") { """<generator generatorUID="$it($it)" />""" }}
                      </external-templates>
                    </generator>${if (generator) "" else "-->"}
                  </generators>
                  ${dependenciesXml(dependencies, generateInto = generateInto)}
                  <runtime>${runtimes.joinToString("") { "<dependency>$it($it)</dependency>" }}</runtime>
                  <extendedLanguages>
                    ${extended.joinToString("") { "<extendedLanguage>$it($it)</extendedLanguage>" }}
                  </extendedLanguages>
                </language>
                """,
            )
        val generatorIds = if (generator) listOf(ModuleId("$id-generator")) else emptyList()
        val langDeps =
            LanguageDeps(
                name,
                ModuleId(id),
                compile != null && compile != "ext",
                listOf(PathSpec.Relative("models")),
                if (compile != null) PathSpec.Relative("source_gen") else null,
                standardOutputs(compile, "").map { PathSpec.Relative(it) },
                dependenciesMap(dependencies, generateInto = generateInto),
                usedLanguages.map(::ModuleId),
                emptyList(),
                emptyList(),
                extended.map(::ModuleId),
                runtimes.map(::ModuleId),
                generatorIds,
            )
        val entries =
            buildList<ModuleDeps> {
                add(langDeps)
                if (generator) {
                    add(
                        GeneratorDeps(
                            "$name.generator",
                            ModuleId("$id-generator"),
                            ModuleId(id),
                            generatorCompile != null && generatorCompile != "ext",
                            if (hasGeneratorModels) listOf(PathSpec.Relative("generator/templates")) else emptyList(),
                            if (generatorCompile != null) PathSpec.Relative("generator/source_gen") else null,
                            standardOutputs(generatorCompile, "generator/").map { PathSpec.Relative(it) },
                            dependenciesMap(generatorDependencies, design = generatorDesign),
                            generatorUsedLanguages.map(::ModuleId),
                            generatorDevKits.map(::ModuleId),
                            generatorEngagedLanguages.map(::ModuleId),
                            generatorExternalTemplates.map(::ModuleId),
                        )
                    )
                }
            }
        writeDeps(descriptor, entries)
        return descriptor
    }

    fun devkit(
        name: String,
        id: String = name,
        exportedLanguages: List<String> = emptyList(),
        exportedSolutions: List<String> = emptyList(),
        extended: List<String> = emptyList(),
        generationPlan: GenerationPlanDeps? = null,
    ): File {
        val descriptor =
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
        writeDeps(
            descriptor,
            listOf(
                DevKitDeps(
                    name,
                    ModuleId(id),
                    exportedLanguages.map(::ModuleId),
                    exportedSolutions.map(::ModuleId),
                    extended.map(::ModuleId),
                    generationPlan,
                )
            ),
        )
        return descriptor
    }

    /**
     * A model [name] in the model root `models` of the module with the descriptor [module], whose header uses the
     * languages [languages] and the devkits [devKits] and engages the languages [engaged] on generation. Also merges
     * those imports into [module]'s sibling `.deps.json` file.
     */
    fun model(
        module: File,
        name: String,
        languages: List<String> = emptyList(),
        devKits: List<String> = emptyList(),
        engaged: List<String> = emptyList(),
    ): File {
        val modelFile =
            writeModel(
                "${module.parentFile.relativeTo(dir).invariantSeparatorsPath}/models",
                name,
                languages,
                devKits,
                engaged,
            )
        val depsPath = ModuleDepsFile.depsFileFor(module.toPath())
        if (depsPath.toFile().isFile) {
            val existing = ModuleDepsJson.read(depsPath)
            val updated =
                existing.modules().mapIndexed { index, entry ->
                    if (index != 0) entry
                    else
                        when (entry) {
                            is SolutionDeps ->
                                SolutionDeps(
                                    entry.name(),
                                    entry.id(),
                                    entry.made(),
                                    entry.sources(),
                                    entry.outputRoot(),
                                    entry.outputs(),
                                    entry.dependencies(),
                                    entry.usedLanguages() + languages.map(::ModuleId),
                                    entry.importedDevKits() + devKits.map(::ModuleId),
                                    entry.engagedLanguages() + engaged.map(::ModuleId),
                                    entry.buildProjects(),
                                )
                            is LanguageDeps ->
                                LanguageDeps(
                                    entry.name(),
                                    entry.id(),
                                    entry.made(),
                                    entry.sources(),
                                    entry.outputRoot(),
                                    entry.outputs(),
                                    entry.dependencies(),
                                    entry.usedLanguages() + languages.map(::ModuleId),
                                    entry.importedDevKits() + devKits.map(::ModuleId),
                                    entry.engagedLanguages() + engaged.map(::ModuleId),
                                    entry.extendedLanguages(),
                                    entry.runtimes(),
                                    entry.generators(),
                                )
                            else -> entry
                        }
                }
            ModuleDepsJson.write(depsPath, ModuleDepsFile.v1(updated))
        }
        return modelFile
    }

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
     * A build solution [name] whose build model and sibling `.deps.json` have one MPS build project per entry of
     * [buildProjects], named after the key, with the Ant build script `<key>.xml` in [dir], and listing the modules
     * with the descriptors of the value.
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
            BuildModelXml.MpsBuildProject(
                name = mpsBuildProject,
                baseDirectory = "..",
                antBuildScript = "$mpsBuildProject.xml",
                modules = modules.map(::listedModuleXml),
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
        val buildSolDir = descriptor.parentFile.toPath()
        val modelId = "r:${UUID.nameUUIDFromBytes(name.toByteArray())}"
        val buildProjectDeps =
            buildProjects.entries.mapIndexed { idx, (bpName, modules) ->
                val setting = settings[bpName]
                BuildProjectDeps(
                    NodeReference(modelId, "bp-$idx"),
                    bpName,
                    "../$bpName.xml",
                    false,
                    emptyList(),
                    setting?.let { BuildGeneratorOptionsDeps(true, it.parallelThreads, false, false, true) },
                    setting?.javaLevel,
                    emptyMap(),
                    modules.map { listedModuleDeps(it, buildSolDir) },
                )
            }
        val depsPath = ModuleDepsFile.depsFileFor(descriptor.toPath())
        val existing = ModuleDepsJson.read(depsPath).modules().single() as SolutionDeps
        val updated =
            SolutionDeps(
                existing.name(),
                existing.id(),
                existing.made(),
                existing.sources(),
                existing.outputRoot(),
                existing.outputs(),
                existing.dependencies(),
                existing.usedLanguages(),
                existing.importedDevKits(),
                existing.engagedLanguages(),
                buildProjectDeps,
            )
        ModuleDepsJson.write(depsPath, ModuleDepsFile.v1(listOf(updated)))
        return descriptor
    }

    private fun listedModuleXml(descriptor: File): BuildModelXml.ListedModule {
        val kind =
            when (descriptor.extension) {
                "mpl" -> BuildModelXml.ListedModule.Kind.LANGUAGE
                "devkit" -> BuildModelXml.ListedModule.Kind.DEVKIT
                else -> BuildModelXml.ListedModule.Kind.SOLUTION
            }
        val parsed = readPrimaryDeps(descriptor)
        return BuildModelXml.ListedModule(
            parsed?.id()?.value() ?: descriptor.nameWithoutExtension,
            descriptor.nameWithoutExtension,
            kind,
            descriptor.relativeTo(dir).invariantSeparatorsPath,
            (parsed as? LanguageDeps)?.generators().orEmpty().map { it.value() },
        )
    }

    private fun listedModuleDeps(descriptor: File, buildSolDir: java.nio.file.Path): ListedModuleDeps {
        val kind =
            when (descriptor.extension) {
                "mpl" -> ListedModuleKind.LANGUAGE
                "devkit" -> ListedModuleKind.DEVKIT
                else -> ListedModuleKind.SOLUTION
            }
        val parsed = readPrimaryDeps(descriptor)
        val relPath = buildSolDir.relativize(descriptor.toPath()).toString().replace('\\', '/')
        return ListedModuleDeps(
            parsed?.id() ?: ModuleId(descriptor.nameWithoutExtension),
            descriptor.nameWithoutExtension,
            kind,
            PathSpec.Relative(relPath),
            (parsed as? LanguageDeps)?.generators().orEmpty(),
        )
    }

    private fun readPrimaryDeps(descriptor: File): ModuleDeps? {
        val depsFile = ModuleDepsFile.depsFileFor(descriptor.toPath()).toFile()
        return if (depsFile.isFile) ModuleDepsJson.read(depsFile.toPath()).modules().firstOrNull() else null
    }

    /** The generator threads and the Java level of an MPS build project. */
    class BuildSettings(val parallelThreads: Int, val javaLevel: String)

    /** The MPS builds of the MPS build projects of [buildSolution], named after them, as [buildSolution] wrote them. */
    fun builds(buildSolution: File, vararg names: String): List<ResolvedMpsBuild> = names.map {
        ResolvedMpsBuild(it, buildSolution, dir.resolve("$it.xml"))
    }

    private fun standardOutputs(compile: String?, prefix: String): List<String> =
        when (compile) {
            null -> emptyList()
            "mps" -> listOf("${prefix}source_gen", "${prefix}source_gen.caches", "${prefix}classes_gen")
            else -> listOf("${prefix}source_gen", "${prefix}source_gen.caches")
        }

    private fun dependenciesMap(
        ids: List<String>,
        design: List<String> = emptyList(),
        generateInto: List<String> = emptyList(),
        byScope: Map<String, List<String>> = emptyMap(),
    ): Map<String, List<ModuleId>> {
        val result = linkedMapOf<String, MutableList<ModuleId>>()
        fun add(scope: String, values: List<String>) {
            if (values.isNotEmpty()) {
                result.getOrPut(scope) { mutableListOf() }.addAll(values.map(::ModuleId))
            }
        }
        add(ModuleDeps.SCOPE_DEFAULT, ids)
        add(ModuleDeps.SCOPE_DESIGN, design)
        add(ModuleDeps.SCOPE_GENERATE_INTO, generateInto)
        for ((scope, targets) in byScope) add(scope, targets)
        return result
    }

    private fun writeDeps(descriptor: File, entries: List<ModuleDeps>) {
        ModuleDepsJson.write(ModuleDepsFile.depsFileFor(descriptor.toPath()), ModuleDepsFile.v1(entries))
    }

    private fun models(location: String) =
        """
        <models>
          <modelRoot contentPath="${'$'}{module}" type="default"><sourceRoot location="$location" /></modelRoot>
        </models>
        """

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

    private fun dependenciesXml(
        ids: List<String>,
        design: List<String> = emptyList(),
        generateInto: List<String> = emptyList(),
        byScope: Map<String, List<String>> = emptyMap(),
    ): String {
        val scoped =
            listOf(
                ModuleDeps.SCOPE_DESIGN to design,
                ModuleDeps.SCOPE_GENERATE_INTO to generateInto,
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
