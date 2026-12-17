package com.specificlanguages.mps.scenario

/**
 * The XML of a build model in the default persistence, with [mpsBuildProjects] as its roots, for tests that read build
 * models. Node IDs are numbered in the order in which the nodes are written.
 */
internal fun buildModelXml(modelName: String, mpsBuildProjects: List<BuildModelXml.MpsBuildProject>): String =
    BuildModelXml().model(modelName, mpsBuildProjects)

internal class BuildModelXml {
    /**
     * An MPS build project [name] whose Ant build script is [antBuildScript], relative to [baseDirectory], which is
     * relative to the build model's directory. It lists [modules] and takes the generator threads and Java level given,
     * if any, and the module tests plugin if [moduleTestsPlugin].
     */
    class MpsBuildProject(
        val name: String,
        val baseDirectory: String,
        val antBuildScript: String,
        val modules: List<ListedModule>,
        val parallelThreads: Int? = null,
        val javaLevel: String? = null,
        val moduleTestsPlugin: Boolean = false,
    )

    /**
     * A module that an MPS build project lists, with the path of its descriptor relative to the base directory, and for
     * a language, the IDs of its [generators].
     */
    class ListedModule(
        val id: String,
        val name: String,
        val kind: Kind,
        val descriptorPath: String,
        val generators: List<String> = emptyList(),
    ) {
        enum class Kind(val concept: String) {
            SOLUTION("s"),
            LANGUAGE("l"),
            DEVKIT("dk"),
        }
    }

    private var lastId = 0

    private fun nextId() = "n${++lastId}"

    fun model(modelName: String, mpsBuildProjects: List<MpsBuildProject>): String =
        """
        |<model ref="r:00000000-0000-0000-0000-000000000001($modelName)">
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
        |        <property id="322010710375892619" name="uuid" index="id" />
        |        <child id="322010710375956261" name="path" index="ap" />
        |      </concept>
        |      <concept id="3189788309731840247" name="BuildMps_Solution" index="s" />
        |      <concept id="3189788309731840248" name="BuildMps_Language" index="l">
        |        <child id="9200313594498201639" name="generator" index="lg" />
        |      </concept>
        |      <concept id="5507251971038816436" name="BuildMps_Generator" index="ge" />
        |      <concept id="322010710375794190" name="BuildMps_DevKit" index="dk" />
        |      <concept id="4297162197620964123" name="BuildMps_GeneratorOptions" index="go">
        |        <property id="4297162197620978190" name="parallel" index="g2" />
        |        <property id="4297162197620978193" name="parallelThreads" index="g3" />
        |      </concept>
        |    </language>
        |    <language id="3600cb0a-44dd-4a5b-9968-22924406419e" name="jetbrains.mps.build.mps.tests">
        |      <concept id="4005526075820600484" name="BuildModuleTestsPlugin" index="tp" />
        |    </language>
        |  </registry>
        |${mpsBuildProjects.joinToString("\n") { mpsBuildProject(it) }}
        |</model>
        |"""
            .trimMargin()

    private fun mpsBuildProject(mpsBuildProject: MpsBuildProject): String {
        val parts = buildList {
            if (mpsBuildProject.moduleTestsPlugin) add("""<node concept="tp" id="${nextId()}" role="pl" />""")
            mpsBuildProject.parallelThreads?.let {
                add(
                    """<node concept="go" id="${nextId()}" role="pa"><property role="g2" value="true" />""" +
                        """<property role="g3" value="$it" /></node>"""
                )
            }
            mpsBuildProject.javaLevel?.let {
                add("""<node concept="jo" id="${nextId()}" role="pa"><property role="jl" value="$it" /></node>""")
            }
        }
        val modules =
            mpsBuildProject.modules.joinToString("\n") { module ->
                val path = compositePath(module.descriptorPath.split('/'), role = "e")
                """      <node concept="${module.kind.concept}" id="${nextId()}" role="gm">""" +
                    """<property role="nn" value="${module.name}" /><property role="id" value="${module.id}" />""" +
                    module.generators.joinToString("") {
                        """<node concept="ge" id="${nextId()}" role="lg"><property role="id" value="$it" /></node>"""
                    } +
                    """<node concept="b" id="${nextId()}" role="ap">$path</node></node>"""
            }
        return """
            |  <node concept="p" id="${nextId()}">
            |    <property role="nn" value="${mpsBuildProject.name}" />
            |    <property role="ib" value="${mpsBuildProject.baseDirectory}" />
            |    <property role="fn" value="${mpsBuildProject.antBuildScript}" />
            |    ${parts.joinToString("\n    ")}
            |    <node concept="gr" id="${nextId()}" role="pa">
            |      <property role="nn" value="modules" />
            |$modules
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
}
