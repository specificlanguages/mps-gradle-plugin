package com.specificlanguages.mps.scenario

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
    ) {
        enum class Kind(val directory: String, val extension: String) {
            SOLUTION("solutions", "msd"),
            LANGUAGE("languages", "mpl"),
        }

        val uuid: UUID = UUID.nameUUIDFromBytes(name.toByteArray())
        val directory
            get() = "${kind.directory}/$name"

        val descriptor
            get() = "$directory/$name.${kind.extension}"
    }

    private val modules = mutableListOf<Module>()

    fun solution(name: String, dependsOn: List<String> = emptyList()) =
        add(Module(name, Module.Kind.SOLUTION, dependsOn))

    fun solution(name: String, dependsOn: String) = solution(name, listOf(dependsOn))

    fun testSolution(name: String, dependsOn: List<String> = emptyList()) =
        add(Module(name, Module.Kind.SOLUTION, dependsOn, MpsBuildProject.TESTS))

    fun testSolution(name: String, dependsOn: String) = testSolution(name, listOf(dependsOn))

    fun language(name: String, dependsOn: List<String> = emptyList()) =
        add(Module(name, Module.Kind.LANGUAGE, dependsOn))

    fun language(name: String, dependsOn: String) = language(name, listOf(dependsOn))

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
            projectDir.resolve(module.descriptor).write(descriptor(module))
            projectDir.resolve("${module.directory}/models/${module.name}.m1.mps").write(modelXml("${module.name}.m1"))
        }
        val buildSolution = Module(BUILD_SOLUTION, Module.Kind.SOLUTION, emptyList())
        check(buildSolution.descriptor == BUILD_SOLUTION_DESCRIPTOR)
        projectDir.resolve(buildSolution.descriptor).write(descriptor(buildSolution))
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

            mpsDefaults {
                mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                javaLauncher = javaToolchains.launcherFor { }
            }

            mpsBuilds {
                val main = create<MainBuild>("${MpsBuildProject.MAIN.buildName}") {
                    buildSolutionDescriptor = file("$BUILD_SOLUTION_DESCRIPTOR")
                    buildFile = layout.projectDirectory.file("${MpsBuildProject.MAIN.buildFile}")
                    buildArtifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                }
                create<TestBuild>("${MpsBuildProject.TESTS.buildName}") {
                    dependsOn(main)
                    buildSolutionDescriptor = file("$BUILD_SOLUTION_DESCRIPTOR")
                    buildFile = layout.projectDirectory.file("${MpsBuildProject.TESTS.buildFile}")
                    buildArtifactsDirectory = layout.buildDirectory.dir("artifacts/tests")
                }
            }

            mpsDefaults { makeModulesSeparately() }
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

    private fun modelXml(name: String): String =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <model ref="r:${UUID.nameUUIDFromBytes(name.toByteArray())}($name)">
          <persistence version="9" />
          <languages />
          <imports />
          <registry />
        </model>
        """
            .trimIndent() + "\n"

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

    /** The build model with the MPS build projects of [MpsBuildProject], which list the modules that belong to them. */
    private fun buildModel(): String {
        lastId = 0
        return """
            |<?xml version="1.0" encoding="UTF-8"?>
            |<model ref="r:00000000-0000-0000-0000-000000000001($BUILD_SOLUTION)">
            |  <persistence version="9" />
            |  <registry>
            |    <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
            |      <concept id="5617550519002745363" name="BuildProject" index="p">
            |        <property id="5204048710541015587" name="internalBaseDirectory" index="ib" />
            |        <property id="4915877860348071612" name="fileName" index="fn" />
            |        <child id="6647099934206700656" name="plugins" index="pl" />
            |        <child id="7389400916848080626" name="parts" index="pa" />
            |      </concept>
            |      <concept id="5481553824944787378" name="BuildSourceProjectRelativePath" index="b" />
            |      <concept id="7321017245476976379" name="BuildRelativePath" index="rp">
            |        <child id="7321017245477039051" name="compositePart" index="e" />
            |      </concept>
            |      <concept id="8618885170173601777" name="BuildCompositePath" index="c">
            |        <property id="8618885170173601779" name="head" index="f" />
            |        <child id="8618885170173601778" name="tail" index="g" />
            |      </concept>
            |      <concept id="927724900262033858" name="BuildSource_JavaOptions" index="jo">
            |        <property id="6998860900671147996" name="javaLevel" index="jl" />
            |      </concept>
            |    </language>
            |    <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
            |      <concept id="1169194658468" name="INamedConcept" index="n">
            |        <property id="1169194664001" name="name" index="nn" />
            |      </concept>
            |    </language>
            |    <language id="0cf935df-4699-4e9c-a132-fa109541cba3" name="jetbrains.mps.build.mps">
            |      <concept id="1500819558095907805" name="BuildMps_Group" index="gr">
            |        <child id="1500819558095907806" name="modules" index="gm" />
            |      </concept>
            |      <concept id="322010710375871467" name="BuildMps_AbstractModule" index="am">
            |        <child id="322010710375956261" name="path" index="ap" />
            |      </concept>
            |      <concept id="3189788309731840247" name="BuildMps_Solution" index="s" />
            |      <concept id="3189788309731840248" name="BuildMps_Language" index="l" />
            |      <concept id="4297162197620964123" name="BuildMps_GeneratorOptions" index="go">
            |        <property id="4297162197620978190" name="parallel" index="g2" />
            |        <property id="4297162197620978193" name="parallelThreads" index="g3" />
            |      </concept>
            |    </language>
            |    <language id="3600cb0a-44dd-4a5b-9968-22924406419e" name="jetbrains.mps.build.mps.tests">
            |      <concept id="4005526075820600484" name="BuildModuleTestsPlugin" index="tp" />
            |    </language>
            |  </registry>
            |${MpsBuildProject.entries.joinToString("\n") { mpsBuildProject(it) }}
            |</model>
            |"""
            .trimMargin()
    }

    /**
     * The MPS build project [project], which lists the modules that belong to it. [MpsBuildProject.TESTS] also applies
     * the module tests plugin and has generator and Java options.
     */
    private fun mpsBuildProject(project: MpsBuildProject): String {
        val settings =
            if (project != MpsBuildProject.TESTS) ""
            else
                """
            |
            |    <node concept="tp" id="${nextId()}" role="pl" />
            |    <node concept="go" id="${nextId()}" role="pa">
            |      <property role="g2" value="true" />
            |      <property role="g3" value="$TESTS_PARALLEL_THREADS" />
            |    </node>
            |    <node concept="jo" id="${nextId()}" role="pa">
            |      <property role="jl" value="$TESTS_JAVA_LEVEL" />
            |    </node>"""
                    .trimMargin()
        val buildModules =
            modules
                .filter { it.mpsBuildProject == project }
                .joinToString("\n") { module ->
                    val concept = if (module.kind == Module.Kind.LANGUAGE) "l" else "s"
                    val path = compositePath(module.descriptor.split('/'), role = "e")
                    """
            |      <node concept="$concept" id="${nextId()}" role="gm">
            |        <property role="nn" value="${module.name}" />
            |        <node concept="b" id="${nextId()}" role="ap">$path</node>
            |      </node>"""
                        .trimMargin()
                }
        return """
            |  <node concept="p" id="${nextId()}">
            |    <property role="nn" value="${project.buildName}" />
            |    <property role="ib" value="../.." />
            |    <property role="fn" value="${project.buildFile}" />$settings
            |    <node concept="gr" id="${nextId()}" role="pa">
            |      <property role="nn" value="modules" />
            |$buildModules
            |    </node>
            |  </node>"""
            .trimMargin()
    }

    /** A `BuildCompositePath` with [segments] in role [role], each further segment the tail of the one before. */
    private fun compositePath(segments: List<String>, role: String): String {
        val tail = if (segments.size > 1) compositePath(segments.drop(1), role = "g") else ""
        val head = """<property role="f" value="${segments[0]}" />"""
        return """<node concept="c" id="${nextId()}" role="$role">$head$tail</node>"""
    }

    private var lastId = 0

    private fun nextId() = "n${++lastId}"

    /**
     * An MPS build project in the build model, which generates [buildFile] in the project directory, and the MPS build
     * named [buildName] that the Gradle build declares for it.
     */
    enum class MpsBuildProject(val buildName: String, val buildFile: String) {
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
