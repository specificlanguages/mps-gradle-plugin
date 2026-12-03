package com.specificlanguages.mps.internal.modulemake

import java.io.File

private const val LANG_BUILD = "798100da-4f0a-421a-b991-71f8c50ce5d2"
private const val LANG_BUILD_MPS = "0cf935df-4699-4e9c-a132-fa109541cba3"
private const val LANG_BUILD_MPS_TESTS = "3600cb0a-44dd-4a5b-9968-22924406419e"
/** `name` of `jetbrains.mps.lang.core.structure.INamedConcept`. */
private const val INAMED_NAME = 1169194664001L

private val BUILD_PROJECT = MetaId(LANG_BUILD, 5617550519002745363L)
private const val BUILD_PROJECT_INTERNAL_BASE_DIRECTORY = 5204048710541015587L
private const val BUILD_PROJECT_FILE_NAME = 4915877860348071612L
private const val BUILD_PROJECT_PLUGINS = 6647099934206700656L
private const val BUILD_PROJECT_PARTS = 7389400916848080626L
private const val BUILD_PROJECT_MACROS = 5617550519002745378L

private val BUILD_FOLDER_MACRO = MetaId(LANG_BUILD, 7389400916848136194L)
private const val BUILD_FOLDER_MACRO_DEFAULT_PATH = 7389400916848144618L

private val BUILD_SOURCE_PROJECT_RELATIVE_PATH = MetaId(LANG_BUILD, 5481553824944787378L)
private val BUILD_SOURCE_MACRO_RELATIVE_PATH = MetaId(LANG_BUILD, 7389400916848153117L)
private const val BUILD_SOURCE_MACRO_RELATIVE_PATH_MACRO = 7389400916848153130L
private const val BUILD_RELATIVE_PATH_COMPOSITE_PART = 7321017245477039051L
private const val BUILD_COMPOSITE_PATH_HEAD = 8618885170173601779L
private const val BUILD_COMPOSITE_PATH_TAIL = 8618885170173601778L

private val BUILD_SOURCE_JAVA_OPTIONS = MetaId(LANG_BUILD, 927724900262033858L)
private const val BUILD_SOURCE_JAVA_OPTIONS_JAVA_LEVEL = 6998860900671147996L

private val BUILD_MPS_GROUP = MetaId(LANG_BUILD_MPS, 1500819558095907805L)
private const val BUILD_MPS_GROUP_MODULES = 1500819558095907806L
private const val BUILD_MPS_ABSTRACT_MODULE_PATH = 322010710375956261L
private val BUILD_MPS_SOLUTION = MetaId(LANG_BUILD_MPS, 3189788309731840247L)
private val BUILD_MPS_LANGUAGE = MetaId(LANG_BUILD_MPS, 3189788309731840248L)
private val BUILD_MPS_DEVKIT = MetaId(LANG_BUILD_MPS, 322010710375794190L)

private val BUILD_MPS_MODULE_RESOURCES = MetaId(LANG_BUILD_MPS, 763829979718664966L)
private const val BUILD_MPS_MODULE_RESOURCES_FILES = 763829979718664967L
private val BUILD_INPUT_FILES = MetaId(LANG_BUILD, 5248329904287794596L)
private const val BUILD_INPUT_FILES_DIR = 5248329904287794598L
private const val BUILD_INPUT_FILES_SELECTORS = 5248329904287794679L
private val BUILD_FILE_INCLUDE_SELECTOR = MetaId(LANG_BUILD, 5248329904288051100L)
private const val BUILD_FILE_INCLUDE_SELECTOR_PATTERN = 5248329904288051101L
private val BUILD_FILE_INCLUDES_SELECTOR = MetaId(LANG_BUILD, 8654221991637384182L)
private const val BUILD_FILE_INCLUDES_SELECTOR_PATTERN = 8654221991637384184L
private val BUILD_FILE_EXCLUDE_SELECTOR = MetaId(LANG_BUILD, 5248329904288051111L)
private const val BUILD_FILE_EXCLUDE_SELECTOR_PATTERN = 5248329904288051112L

private val BUILD_MPS_GENERATOR_OPTIONS = MetaId(LANG_BUILD_MPS, 4297162197620964123L)
private const val GENERATOR_OPTIONS_STRICT = 4297162197620978188L
private const val GENERATOR_OPTIONS_PARALLEL = 4297162197620978190L
private const val GENERATOR_OPTIONS_PARALLEL_THREADS = 4297162197620978193L
private const val GENERATOR_OPTIONS_INPLACE = 4297162197621031140L
private const val GENERATOR_OPTIONS_HIDE_WARNINGS = 3938719774425307123L
private const val GENERATOR_OPTIONS_CREATE_STATIC_REFS = 6535001758416941941L

private val BUILD_MODULE_TESTS_PLUGIN = MetaId(LANG_BUILD_MPS_TESTS, 4005526075820600484L)

/**
 * Generator options of a build project, as the Ant `generate` task of MPS-generated build scripts receives them.
 * Parallel generation is on when [parallelThreads] is above 1.
 *
 * The defaults are those that MPS's build language writes into build scripts of build projects without
 * `BuildMps_GeneratorOptions`.
 */
internal data class GeneratorOptions(
    val strict: Boolean = true,
    val parallelThreads: Int = 8,
    val inplace: Boolean = false,
    val hideWarnings: Boolean = false,
    val createStaticRefs: Boolean = true,
) : java.io.Serializable

internal enum class BuildModuleKind { LANGUAGE, SOLUTION, DEVKIT }

/**
 * Files selected from [directory] by Ant-style patterns, like an Ant `<fileset>`. No includes select every file.
 */
internal data class BuildFileSet(val directory: File, val includes: List<String>, val excludes: List<String>)

internal data class BuildModuleEntry(
    val name: String,
    val kind: BuildModuleKind,
    val descriptor: File,
    /**
     * Resources of the module and its generators (`BuildMps_ModuleResources`): files such as icons that the build
     * packages with the module and that models may refer to.
     */
    val resources: List<BuildFileSet> = emptyList(),
)

/** A `BuildProject` root of a build model, with the parts the plugin needs. */
internal data class BuildProjectInfo(
    val name: String,
    /** The generated build script: `internalBaseDirectory` / `fileName`. */
    val buildFile: File,
    val modules: List<BuildModuleEntry>,
    val generatorOptions: GeneratorOptions,
    /** `javaLevel` of the build project's Java options, if set. */
    val javaLevel: String?,
    val appliesModuleTestsPlugin: Boolean,
    /** The folder macros that module paths use, resolved to files. */
    val folderMacros: Map<String, File>,
)

/**
 * Reads the build projects of a parsed build model.
 *
 * @param buildSolutionDirectory the directory of the build solution that owns the model; `internalBaseDirectory` is
 *   relative to it.
 * @param macroOverrides values that take precedence over the default paths of folder macros, like the properties the
 *   plugin passes to the generated Ant scripts.
 */
internal fun readBuildProjects(
    model: ParsedModel,
    modelFileName: String,
    buildSolutionDirectory: File,
    macroOverrides: Map<String, File>,
): List<BuildProjectInfo> = model.roots.filter { it.concept == BUILD_PROJECT }.map { project ->
    val name = project.property(INAMED_NAME)
        ?: throw MpsFileFormatException("$modelFileName: build project ${project.id} has no name")
    val baseDirectory = buildSolutionDirectory.resolve(project.property(BUILD_PROJECT_INTERNAL_BASE_DIRECTORY) ?: "")
        .normalize()
    val fileName = project.property(BUILD_PROJECT_FILE_NAME) ?: "build.xml"

    val macros = linkedMapOf<String, File>()
    val macroNodes = project.children(BUILD_PROJECT_MACROS).filter { it.concept == BUILD_FOLDER_MACRO }
    val macroNodesById = macroNodes.associateBy { it.id }
    val resolving = mutableSetOf<String>()

    fun pathOf(pathNode: ModelNode, context: String): File = when (pathNode.concept) {
        BUILD_SOURCE_PROJECT_RELATIVE_PATH -> baseDirectory.resolve(compositePath(pathNode))
        BUILD_SOURCE_MACRO_RELATIVE_PATH -> {
            val macroId = pathNode.localReferences[BUILD_SOURCE_MACRO_RELATIVE_PATH_MACRO]
            val macroNode = macroId?.let(macroNodesById::get) ?: throw MpsFileFormatException(
                "$modelFileName: $context refers to a macro that is not a folder macro of build project $name"
            )
            resolveMacro(macroNode, macros, macroOverrides, resolving, modelFileName, name) { node, ctx -> pathOf(node, ctx) }
                .resolve(compositePath(pathNode))
        }
        else -> throw MpsFileFormatException(
            "$modelFileName: $context has an unsupported path (concept ${pathNode.concept.concept} of language " +
                    "${pathNode.concept.language})"
        )
    }.normalize()

    val parts = project.children(BUILD_PROJECT_PARTS)
    val moduleNodes = parts.flatMap { part ->
        if (part.concept == BUILD_MPS_GROUP) part.children(BUILD_MPS_GROUP_MODULES) else listOf(part)
    }
    val modules = moduleNodes.mapNotNull { node ->
        val kind = when (node.concept) {
            BUILD_MPS_LANGUAGE -> BuildModuleKind.LANGUAGE
            BUILD_MPS_SOLUTION -> BuildModuleKind.SOLUTION
            BUILD_MPS_DEVKIT -> BuildModuleKind.DEVKIT
            else -> return@mapNotNull null
        }
        val moduleName = node.property(INAMED_NAME) ?: node.id
        val pathNode = node.child(BUILD_MPS_ABSTRACT_MODULE_PATH)
            ?: throw MpsFileFormatException("$modelFileName: module $moduleName of build project $name has no path")
        val resources = node.descendants().filter { it.concept == BUILD_MPS_MODULE_RESOURCES }.mapNotNull { resource ->
            resource.child(BUILD_MPS_MODULE_RESOURCES_FILES)?.let { files ->
                fileSet(files, "resources of module $moduleName", modelFileName) { path, context -> pathOf(path, context) }
            }
        }.toList()
        BuildModuleEntry(moduleName, kind, pathOf(pathNode, "module $moduleName"), resources)
    }

    val generatorOptions = parts.firstOrNull { it.concept == BUILD_MPS_GENERATOR_OPTIONS }?.let { options ->
        fun flag(id: Long) = options.property(id)?.toBoolean() ?: false
        val threads = options.property(GENERATOR_OPTIONS_PARALLEL_THREADS)?.toIntOrNull() ?: 0
        GeneratorOptions(
            strict = flag(GENERATOR_OPTIONS_STRICT),
            parallelThreads = if (flag(GENERATOR_OPTIONS_PARALLEL)) maxOf(threads, 1) else 1,
            inplace = flag(GENERATOR_OPTIONS_INPLACE),
            hideWarnings = flag(GENERATOR_OPTIONS_HIDE_WARNINGS),
            createStaticRefs = flag(GENERATOR_OPTIONS_CREATE_STATIC_REFS),
        )
    } ?: GeneratorOptions()

    val javaLevel = parts.firstOrNull { it.concept == BUILD_SOURCE_JAVA_OPTIONS }
        ?.property(BUILD_SOURCE_JAVA_OPTIONS_JAVA_LEVEL)

    BuildProjectInfo(
        name = name,
        buildFile = baseDirectory.resolve(fileName).normalize(),
        modules = modules,
        generatorOptions = generatorOptions,
        javaLevel = javaLevel,
        appliesModuleTestsPlugin = project.children(BUILD_PROJECT_PLUGINS).any { it.concept == BUILD_MODULE_TESTS_PLUGIN },
        folderMacros = macros,
    )
}

private fun resolveMacro(
    macroNode: ModelNode,
    resolved: MutableMap<String, File>,
    overrides: Map<String, File>,
    resolving: MutableSet<String>,
    modelFileName: String,
    projectName: String,
    pathOf: (ModelNode, String) -> File,
): File {
    val macroName = macroNode.property(INAMED_NAME) ?: macroNode.id
    resolved[macroName]?.let { return it }
    overrides[macroName]?.let { resolved[macroName] = it; return it }
    if (!resolving.add(macroName)) {
        throw MpsFileFormatException("$modelFileName: folder macro $macroName of build project $projectName refers to itself")
    }
    val defaultPath = macroNode.child(BUILD_FOLDER_MACRO_DEFAULT_PATH) ?: throw MpsFileFormatException(
        "$modelFileName: folder macro $macroName of build project $projectName has no default path and no value " +
                "was given for it (set it in mpsDefaults.pathVariables)"
    )
    val value = pathOf(defaultPath, "folder macro $macroName")
    resolving.remove(macroName)
    resolved[macroName] = value
    return value
}

/**
 * Reads a `BuildInputFiles` node. Selectors other than include and exclude patterns are ignored, which can only select
 * more files.
 */
private fun fileSet(
    files: ModelNode,
    context: String,
    modelFileName: String,
    pathOf: (ModelNode, String) -> File,
): BuildFileSet {
    if (files.concept != BUILD_INPUT_FILES) {
        throw MpsFileFormatException(
            "$modelFileName: $context use an unsupported file set (concept ${files.concept.concept} of language " +
                    "${files.concept.language})"
        )
    }
    val directory = files.child(BUILD_INPUT_FILES_DIR)
        ?: throw MpsFileFormatException("$modelFileName: $context have no directory")
    val includes = mutableListOf<String>()
    val excludes = mutableListOf<String>()
    for (selector in files.children(BUILD_INPUT_FILES_SELECTORS)) {
        when (selector.concept) {
            BUILD_FILE_INCLUDE_SELECTOR -> includes += antPatterns(selector.property(BUILD_FILE_INCLUDE_SELECTOR_PATTERN))
            BUILD_FILE_INCLUDES_SELECTOR -> includes += antPatterns(selector.property(BUILD_FILE_INCLUDES_SELECTOR_PATTERN))
            BUILD_FILE_EXCLUDE_SELECTOR -> excludes += antPatterns(selector.property(BUILD_FILE_EXCLUDE_SELECTOR_PATTERN))
        }
    }
    return BuildFileSet(pathOf(directory, context), includes, excludes)
}

/**
 * Splits an Ant pattern list (separated by commas or spaces). A pattern ending in `/` matches everything below, as in
 * Ant.
 */
private fun antPatterns(patterns: String?): List<String> =
    patterns.orEmpty().split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
        .map { if (it.endsWith("/") || it.endsWith("\\")) "$it**" else it }

private fun compositePath(pathNode: ModelNode): String {
    val segments = mutableListOf<String>()
    var part = pathNode.child(BUILD_RELATIVE_PATH_COMPOSITE_PART)
    while (part != null) {
        part.property(BUILD_COMPOSITE_PATH_HEAD)?.let(segments::add)
        part = part.child(BUILD_COMPOSITE_PATH_TAIL)
    }
    return segments.joinToString("/")
}
