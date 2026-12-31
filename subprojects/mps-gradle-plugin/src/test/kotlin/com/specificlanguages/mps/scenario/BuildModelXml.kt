package com.specificlanguages.mps.scenario

/**
 * The XML of a build model in the default persistence, with [mpsBuildProjects] as its roots, for tests that read build
 * models. Node IDs are numbered in the order in which the nodes are written.
 */
internal fun buildModelXml(
    modelName: String,
    mpsBuildProjects: List<BuildModelXml.MpsBuildProject>,
    modelId: String = "r:00000000-0000-0000-0000-000000000001",
    imports: Map<String, String> = emptyMap(),
): String = BuildModelXml().model(modelName, mpsBuildProjects, modelId, imports)

/**
 * The XML files of a file-per-root build model (`.model` header plus one `<name>.mpsr` file per entry in
 * [mpsBuildProjects]), keyed by filename.
 */
internal fun filePerRootBuildModelXml(
    modelName: String,
    mpsBuildProjects: List<BuildModelXml.MpsBuildProject>,
    modelId: String = "r:00000000-0000-0000-0000-000000000001",
    imports: Map<String, String> = emptyMap(),
): Map<String, String> = BuildModelXml().filePerRootModel(modelName, mpsBuildProjects, modelId, imports)

/** Builds MPS XML for synthetic build models used in tests. */
internal class BuildModelXml {
    /** A dependency declared by an [MpsBuildProject] in its `dependencies` role. */
    sealed interface Dependency {
        /** Reference to another `BuildProject` node in the same model. */
        class SameModel(val nodeId: String) : Dependency

        /**
         * Cross-model reference to an external `BuildProject` node (`<modelRef>/<nodeId>` or `<importIdx>:<nodeId>`).
         */
        class ExternalBuildProject(val ref: String) : Dependency

        /** Cross-model reference to a `BuildExternalLayout` node. */
        class ExternalLayout(val ref: String) : Dependency
    }

    /**
     * An MPS build project [name] whose Ant build script is [antBuildScript] (defaulting to `build.xml` if null),
     * inside [scriptsDir] if set or [baseDirectory] otherwise (relative to the build model's directory). It lists
     * [modules] and takes the generator threads, Java level, module tests plugin, [id], [dependencies], and
     * [folderMacros] given.
     */
    data class MpsBuildProject(
        val name: String,
        val baseDirectory: String = "../..",
        val antBuildScript: String? = null,
        val modules: List<ListedModule> = emptyList(),
        val parallelThreads: Int? = null,
        val javaLevel: String? = null,
        val moduleTestsPlugin: Boolean = false,
        val id: String? = null,
        val scriptsDir: String? = null,
        val dependencies: List<Dependency> = emptyList(),
        val folderMacros: List<String> = emptyList(),
    )

    /**
     * A module that an MPS build project lists, with the path of its descriptor relative to the base directory (or
     * [folderMacro] if set), and for a language, the IDs of its [generators].
     */
    data class ListedModule(
        val id: String,
        val name: String,
        val kind: Kind,
        val descriptorPath: String,
        val generators: List<String> = emptyList(),
        val folderMacro: String? = null,
    ) {
        enum class Kind(val concept: String) {
            SOLUTION("s"),
            LANGUAGE("l"),
            DEVKIT("dk"),
        }
    }

    private var lastId = 0

    private fun nextId() = "n${++lastId}"

    fun model(
        modelName: String,
        mpsBuildProjects: List<MpsBuildProject>,
        modelId: String = "r:00000000-0000-0000-0000-000000000001",
        imports: Map<String, String> = emptyMap(),
    ): String = modelDocument(modelName, modelId, content = null, imports, mpsBuildProjects)

    fun filePerRootModel(
        modelName: String,
        mpsBuildProjects: List<MpsBuildProject>,
        modelId: String = "r:00000000-0000-0000-0000-000000000001",
        imports: Map<String, String> = emptyMap(),
    ): Map<String, String> = buildMap {
        put(
            ".model",
            """
            |<model ref="$modelId($modelName)" content="header">
            |  <persistence version="9" />
            |  <languages />
            |  <imports />
            |  <registry />
            |</model>
            |"""
                .trimMargin(),
        )
        for (mpsBuildProject in mpsBuildProjects) {
            put(
                "${mpsBuildProject.name}.mpsr",
                modelDocument(modelName, modelId, content = "root", imports, listOf(mpsBuildProject)),
            )
        }
    }

    private fun modelDocument(
        modelName: String,
        modelId: String,
        content: String?,
        imports: Map<String, String>,
        mpsBuildProjects: List<MpsBuildProject>,
    ): String {
        val contentAttr = if (content == null) "" else """ content="$content""""
        val importsTag =
            if (imports.isEmpty()) ""
            else
                "\n  <imports>" +
                    imports.entries.joinToString("") { (i, r) -> """<import index="$i" ref="$r" />""" } +
                    "</imports>"
        return """
        |<model ref="$modelId($modelName)"$contentAttr>
        |  <persistence version="9" />$importsTag
        |  <registry>
        |    <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
        |      <concept id="5617550519002745363" name="BuildProject" index="p">
        |        <property id="5204048710541015587" name="internalBaseDirectory" index="ib" />
        |        <property id="4915877860348071612" name="fileName" index="fn" />
        |        <child id="4796668409958418110" name="scriptsDir" index="sd" />
        |        <child id="6647099934206700656" name="plugins" index="pl" />
        |        <child id="7389400916848080626" name="parts" index="pa" />
        |        <child id="5617550519002745378" name="macros" index="m" />
        |        <child id="5617550519002745381" name="dependencies" index="dp" />
        |      </concept>
        |      <concept id="4993211115183325728" name="BuildProjectDependency" index="pd">
        |        <reference id="5617550519002745380" name="script" index="ds" />
        |      </concept>
        |      <concept id="7181125477683417252" name="BuildExternalLayoutDependency" index="ed">
        |        <reference id="7181125477683417255" name="layout" index="el" />
        |      </concept>
        |      <concept id="7389400916848136194" name="BuildFolderMacro" index="fm" />
        |      <concept id="5481553824944787378" name="BuildSourceProjectRelativePath" index="b" />
        |      <concept id="7389400916848153117" name="BuildSourceMacroRelativePath" index="mr">
        |        <reference id="7389400916848153130" name="macro" index="mm" />
        |      </concept>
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
    }

    private fun mpsBuildProject(mpsBuildProject: MpsBuildProject): String {
        val macroNodeIds = mpsBuildProject.folderMacros.associateWith { nextId() }
        val elements = buildProjectElements(mpsBuildProject, macroNodeIds)
        val modules =
            mpsBuildProject.modules.joinToString("\n") { module ->
                val path = compositePath(module.descriptorPath.split('/'), role = "e")
                val pathNode =
                    if (module.folderMacro == null) {
                        """<node concept="b" id="${nextId()}" role="ap">$path</node>"""
                    } else {
                        val macroId = macroNodeIds.getValue(module.folderMacro)
                        """<node concept="mr" id="${nextId()}" role="ap"><ref role="mm" node="$macroId" />$path</node>"""
                    }
                """      <node concept="${module.kind.concept}" id="${nextId()}" role="gm">""" +
                    """<property role="nn" value="${module.name}" /><property role="id" value="${module.id}" />""" +
                    module.generators.joinToString("") {
                        """<node concept="ge" id="${nextId()}" role="lg"><property role="id" value="$it" /></node>"""
                    } +
                    """$pathNode</node>"""
            }
        return """
            |  <node concept="p" id="${mpsBuildProject.id ?: nextId()}">
            |    ${elements.joinToString("\n    ")}
            |    <node concept="gr" id="${nextId()}" role="pa">
            |      <property role="nn" value="modules" />
            |$modules
            |    </node>
            |  </node>"""
            .trimMargin()
    }

    private fun buildProjectElements(
        mpsBuildProject: MpsBuildProject,
        macroNodeIds: Map<String, String>,
    ): List<String> = buildList {
        add("""<property role="nn" value="${mpsBuildProject.name}" />""")
        add("""<property role="ib" value="${mpsBuildProject.baseDirectory}" />""")
        mpsBuildProject.antBuildScript?.let { add("""<property role="fn" value="$it" />""") }
        mpsBuildProject.scriptsDir?.let {
            add("""<node concept="b" id="${nextId()}" role="sd">${compositePath(it.split('/'), role = "e")}</node>""")
        }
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
        macroNodeIds.forEach { (macroName, macroId) ->
            add("""<node concept="fm" id="$macroId" role="m"><property role="nn" value="$macroName" /></node>""")
        }
        mpsBuildProject.dependencies.forEach { dep -> add(dependencyNode(dep)) }
    }

    private fun dependencyNode(dependency: Dependency): String =
        when (dependency) {
            is Dependency.SameModel ->
                """<node concept="pd" id="${nextId()}" role="dp"><ref role="ds" node="${dependency.nodeId}" /></node>"""
            is Dependency.ExternalBuildProject ->
                """<node concept="pd" id="${nextId()}" role="dp"><ref role="ds" to="${dependency.ref}" /></node>"""
            is Dependency.ExternalLayout ->
                """<node concept="ed" id="${nextId()}" role="dp"><ref role="el" to="${dependency.ref}" /></node>"""
        }

    /** A `BuildCompositePath` with [segments] in role [role], each further segment the tail of the one before. */
    private fun compositePath(segments: List<String>, role: String): String {
        val tail = if (segments.size > 1) compositePath(segments.drop(1), role = "g") else ""
        val head = """<property role="f" value="${segments[0]}" />"""
        return """<node concept="c" id="${nextId()}" role="$role">$head$tail</node>"""
    }
}
