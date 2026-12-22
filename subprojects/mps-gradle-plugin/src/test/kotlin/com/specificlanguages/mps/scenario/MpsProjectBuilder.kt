package com.specificlanguages.mps.scenario

import com.specificlanguages.mps.deps.BuildGeneratorOptionsDeps
import com.specificlanguages.mps.deps.BuildProjectDeps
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
import java.io.File
import java.util.UUID

/**
 * A small MPS project to write into a directory: solutions and languages with one model each, a build solution with the
 * MPS build projects of [MpsBuildProject], and a Gradle build that makes the modules separately with [FakeMps].
 * Solutions and languages belong to [MpsBuildProject.MAIN], test solutions to [MpsBuildProject.TESTS]. Test solutions
 * have the tests facet.
 *
 * Module `x` lives in `solutions/x` or `languages/x`, with its model `x.m1` in `models/`. Its make task is `make_x`.
 *
 * The MPS project lists all modules in `.mps/modules.xml`, or only the build solution if [listsOnlyBuildSolution].
 */
@ScenarioDsl
internal class MpsProjectBuilder(private val listsOnlyBuildSolution: Boolean = false) : ScenarioMpsProject {
    private class Module(
        val name: String,
        val kind: Kind,
        val dependsOn: List<String>,
        val mpsBuildProject: MpsBuildProject = MpsBuildProject.MAIN,
        val usedLanguages: List<String> = emptyList(),
        val uuid: UUID = UUID.nameUUIDFromBytes(name.toByteArray()),
    ) {
        enum class Kind(val directory: String, val extension: String) {
            SOLUTION("solutions", "msd"),
            LANGUAGE("languages", "mpl"),
        }

        val directory
            get() = "${kind.directory}/$name"

        val descriptor
            get() = "$directory/$name.${kind.extension}"
    }

    private val modules = mutableListOf<Module>()
    private var extraOutputsBlock: String = ""

    fun solution(name: String, dependsOn: List<String> = emptyList(), usedLanguages: List<String> = emptyList()) =
        add(Module(name, Module.Kind.SOLUTION, dependsOn, usedLanguages = usedLanguages))

    fun solution(name: String, dependsOn: String) = solution(name, listOf(dependsOn))

    fun testSolution(
        name: String,
        dependsOn: List<String> = emptyList(),
        usedLanguages: List<String> = emptyList(),
    ) = add(Module(name, Module.Kind.SOLUTION, dependsOn, MpsBuildProject.TESTS, usedLanguages = usedLanguages))

    fun testSolution(name: String, dependsOn: String) = testSolution(name, listOf(dependsOn))

    fun language(
        name: String,
        dependsOn: List<String> = emptyList(),
        uuid: UUID = UUID.nameUUIDFromBytes(name.toByteArray()),
    ) = add(Module(name, Module.Kind.LANGUAGE, dependsOn, uuid = uuid))

    fun language(name: String, dependsOn: String) = language(name, listOf(dependsOn))

    fun extraOutputs(block: String) {
        extraOutputsBlock = block
    }

    fun moduleReference(name: String): String {
        val module = modules.singleOrNull { it.name == name } ?: error("No module $name in the project.")
        return "${module.uuid}(${module.name})"
    }

    private fun add(module: Module) {
        require(modules.none { it.name == module.name }) { "Module ${module.name} is defined twice." }
        modules += module
    }

    override fun moduleDirectory(module: String): String =
        modules.singleOrNull { it.name == module }?.directory ?: error("No module $module in the project.")

    override fun model(module: String): String = "${moduleDirectory(module)}/models/$module.m1.mps"

    override fun writeTo(projectDir: File, buildCache: File) {
        for (module in modules) {
            for (dependency in module.dependsOn) moduleDirectory(dependency)
            val descFile = projectDir.resolve(module.descriptor)
            descFile.write(descriptor(module))
            ModuleDepsJson.write(
                ModuleDepsFile.depsFileFor(descFile.toPath()),
                ModuleDepsFile.v1(listOf(moduleDeps(module))),
            )
            projectDir
                .resolve("${module.directory}/models/${module.name}.m1.mps")
                .write(modelXml("${module.name}.m1", module.usedLanguages))
        }
        val buildSolution = Module(BUILD_SOLUTION, Module.Kind.SOLUTION, emptyList())
        check(buildSolution.descriptor == BUILD_SOLUTION_DESCRIPTOR)
        val buildDescFile = projectDir.resolve(buildSolution.descriptor)
        buildDescFile.write(descriptor(buildSolution))
        ModuleDepsJson.write(
            ModuleDepsFile.depsFileFor(buildDescFile.toPath()),
            ModuleDepsFile.v1(listOf(buildSolutionDeps(buildSolution))),
        )
        projectDir.resolve("${buildSolution.directory}/models/$BUILD_SOLUTION.mps").write(buildModel())
        val projectModules = if (listsOnlyBuildSolution) listOf(buildSolution) else modules + buildSolution
        projectDir.resolve(".mps/modules.xml").write(moduleList(projectModules))
        projectDir
            .resolve("settings.gradle.kts")
            .write(
                """
            rootProject.name = "scenario"
            buildCache { local { directory = file("${buildCache.invariantSeparatorsPath}") } }
            """
                    .trimIndent()
            )
        projectDir
            .resolve("build.gradle.kts")
            .write(
                """
            import com.specificlanguages.mps.MainBuild
            import com.specificlanguages.mps.TestBuild

            plugins {
                `java-base`
                id("com.specificlanguages.mps")
            }

            dependencies {
                mpsMakeWorker(files("${FakeMps.workerJar.invariantSeparatorsPath}"))
            }

            mps {
                mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                javaLauncher = javaToolchains.launcherFor { }

                builds {
                    val main = create<MainBuild>("${MpsBuildProject.MAIN.buildName}") {
                        buildSolutionDescriptor = file("$BUILD_SOLUTION_DESCRIPTOR")
                        antBuildScript = layout.projectDirectory.file("${MpsBuildProject.MAIN.antBuildScript}")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                    create<TestBuild>("${MpsBuildProject.TESTS.buildName}") {
                        dependsOn(main)
                        buildSolutionDescriptor = file("$BUILD_SOLUTION_DESCRIPTOR")
                        antBuildScript = layout.projectDirectory.file("${MpsBuildProject.TESTS.antBuildScript}")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/tests")
                    }
                }

            }

            ${makeModulesSeparatelyBlock(extraOutputsBlock)}
            """
                    .trimIndent()
            )
    }

    private fun File.write(text: String) {
        parentFile.mkdirs()
        writeText(text)
    }

    private fun descriptor(module: Module): String {
        val dependencies =
            module.dependsOn.joinToString("\n") { name ->
                val dependency = modules.single { it.name == name }
                """    <dependency reexport="false">${dependency.uuid}(${dependency.name})</dependency>"""
            }
        val header =
            when (module.kind) {
                Module.Kind.SOLUTION -> """<solution name="${module.name}" uuid="${module.uuid}" moduleVersion="0">"""
                Module.Kind.LANGUAGE ->
                    """<language namespace="${module.name}" uuid="${module.uuid}" languageVersion="0" moduleVersion="0">"""
            }
        val testsFacet = if (module.mpsBuildProject == MpsBuildProject.TESTS) "\n    <facet type=\"tests\" />" else ""
        return """
            |<?xml version="1.0" encoding="UTF-8"?>
            |$header
            |  <models>
            |    <modelRoot contentPath="${'$'}{module}" type="default">
            |      <sourceRoot location="models" />
            |    </modelRoot>
            |  </models>
            |  <facets>
            |    <facet type="java" compile="mps" classes="mps" ext="no">
            |      <classes generated="true" path="${'$'}{module}/classes_gen" />
            |    </facet>$testsFacet
            |  </facets>
            |  <dependencies>
            |$dependencies
            |  </dependencies>
            |</${module.kind.name.lowercase()}>
            |"""
            .trimMargin()
    }

    private fun modelXml(name: String, usedLanguages: List<String> = emptyList()): String {
        val uses =
            usedLanguages.joinToString("\n|    ") { langName ->
                val lang = modules.single { it.name == langName }
                """<use id="${lang.uuid}" name="${lang.name}" version="0" />"""
            }
        val languagesElement = if (uses.isEmpty()) "<languages />" else "<languages>\n|    $uses\n|  </languages>"
        return """
            |<?xml version="1.0" encoding="UTF-8"?>
            |<model ref="r:${UUID.nameUUIDFromBytes(name.toByteArray())}($name)">
            |  <persistence version="9" />
            |  $languagesElement
            |  <imports />
            |  <registry />
            |</model>
            """
            .trimMargin() + "\n"
    }

    private fun moduleList(modules: List<Module>): String {
        val paths =
            modules.joinToString("\n") {
                """      <modulePath path="${'$'}PROJECT_DIR${'$'}/${it.descriptor}" folder="" />"""
            }
        return """
            |<?xml version="1.0" encoding="UTF-8"?>
            |<project version="4">
            |  <component name="MPSProject">
            |    <projectModules>
            |$paths
            |    </projectModules>
            |  </component>
            |</project>
            |"""
            .trimMargin()
    }

    private fun moduleDeps(module: Module): ModuleDeps {
        val depIds = module.dependsOn.map { name -> ModuleId(modules.single { it.name == name }.uuid.toString()) }
        val depsMap = if (depIds.isEmpty()) emptyMap() else mapOf(ModuleDeps.SCOPE_DEFAULT to depIds)
        val usedLangIds =
            module.usedLanguages.map { langName -> ModuleId(modules.single { it.name == langName }.uuid.toString()) }
        val outputs = buildList {
            add(PathSpec.Relative("source_gen"))
            add(PathSpec.Relative("source_gen.caches"))
            add(PathSpec.Relative("classes_gen"))
            if (module.mpsBuildProject == MpsBuildProject.TESTS) {
                add(PathSpec.Relative("test_gen"))
                add(PathSpec.Relative("test_gen.caches"))
            }
        }
        return when (module.kind) {
            Module.Kind.SOLUTION ->
                SolutionDeps(
                    module.name,
                    ModuleId(module.uuid.toString()),
                    true,
                    listOf(PathSpec.Relative("models")),
                    PathSpec.Relative("source_gen"),
                    outputs,
                    depsMap,
                    usedLangIds,
                    emptyList(),
                    emptyList(),
                    emptyList(),
                )
            Module.Kind.LANGUAGE ->
                LanguageDeps(
                    module.name,
                    ModuleId(module.uuid.toString()),
                    true,
                    listOf(PathSpec.Relative("models")),
                    PathSpec.Relative("source_gen"),
                    outputs,
                    depsMap,
                    usedLangIds,
                    emptyList(),
                    emptyList(),
                    emptyList(),
                    emptyList(),
                    emptyList(),
                )
        }
    }

    private fun buildSolutionDeps(buildSolution: Module): SolutionDeps {
        val modelId = "r:${UUID.nameUUIDFromBytes(BUILD_SOLUTION.toByteArray())}"
        val buildProjects =
            MpsBuildProject.entries.mapIndexed { idx, bp ->
                val tests = bp == MpsBuildProject.TESTS
                BuildProjectDeps(
                    NodeReference(modelId, "bp-$idx"),
                    bp.buildName,
                    "../../${bp.antBuildScript}",
                    tests,
                    emptyList(),
                    if (tests) BuildGeneratorOptionsDeps(true, TESTS_PARALLEL_THREADS, false, false, false) else null,
                    TESTS_JAVA_LEVEL.takeIf { tests },
                    emptyMap(),
                    modules
                        .filter { it.mpsBuildProject == bp }
                        .map { module ->
                            val kind =
                                if (module.kind == Module.Kind.LANGUAGE) ListedModuleKind.LANGUAGE
                                else ListedModuleKind.SOLUTION
                            ListedModuleDeps(
                                ModuleId(module.uuid.toString()),
                                module.name,
                                kind,
                                PathSpec.Relative("../../${module.descriptor}"),
                                emptyList(),
                            )
                        },
                )
            }
        return SolutionDeps(
            buildSolution.name,
            ModuleId(buildSolution.uuid.toString()),
            true,
            listOf(PathSpec.Relative("models")),
            PathSpec.Relative("source_gen"),
            listOf(
                PathSpec.Relative("source_gen"),
                PathSpec.Relative("source_gen.caches"),
                PathSpec.Relative("classes_gen"),
            ),
            emptyMap(),
            emptyList(),
            emptyList(),
            emptyList(),
            buildProjects,
        )
    }

    /** The build model with the MPS build projects of [MpsBuildProject], which list the modules that belong to them. */
    private fun buildModel(): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            "\n" +
            buildModelXml(
                BUILD_SOLUTION,
                MpsBuildProject.entries.map { mpsBuildProject ->
                    val tests = mpsBuildProject == MpsBuildProject.TESTS
                    BuildModelXml.MpsBuildProject(
                        name = mpsBuildProject.buildName,
                        baseDirectory = "../..",
                        antBuildScript = mpsBuildProject.antBuildScript,
                        modules =
                            modules
                                .filter { it.mpsBuildProject == mpsBuildProject }
                                .map { module ->
                                    val kind =
                                        if (module.kind == Module.Kind.LANGUAGE)
                                            BuildModelXml.ListedModule.Kind.LANGUAGE
                                        else BuildModelXml.ListedModule.Kind.SOLUTION
                                    BuildModelXml.ListedModule(
                                        module.uuid.toString(),
                                        module.name,
                                        kind,
                                        module.descriptor,
                                    )
                                },
                        parallelThreads = TESTS_PARALLEL_THREADS.takeIf { tests },
                        javaLevel = TESTS_JAVA_LEVEL.takeIf { tests },
                        moduleTestsPlugin = tests,
                    )
                },
            )

    /**
     * An MPS build project in the build model, whose Ant build script is [antBuildScript] in the project directory, and
     * the MPS build named [buildName] that the Gradle build declares for it.
     */
    enum class MpsBuildProject(val buildName: String, val antBuildScript: String) {
        MAIN("main", "build.xml"),
        TESTS("tests", "tests.xml"),
    }

    companion object {
        private const val BUILD_SOLUTION = "build"

        /** The descriptor of the build solution, relative to the project directory. */
        const val BUILD_SOLUTION_DESCRIPTOR = "solutions/$BUILD_SOLUTION/$BUILD_SOLUTION.msd"

        /** The generator threads of [MpsBuildProject.TESTS]; [MpsBuildProject.MAIN] has no generator options. */
        const val TESTS_PARALLEL_THREADS = 3

        /** The Java level of [MpsBuildProject.TESTS]; [MpsBuildProject.MAIN] has no Java options. */
        const val TESTS_JAVA_LEVEL = "17"
    }
}

internal fun makeModulesSeparatelyBlock(extraOutputsDsl: String): String =
    if (extraOutputsDsl.isBlank()) "mps.makeModulesSeparately()"
    else
        """
        mps {
            caching {
                extraOutputs {
                    ${extraOutputsDsl.trimIndent().replace("\n", "\n            ")}
                }
            }
            makeModulesSeparately()
        }
        """
            .trimIndent()
