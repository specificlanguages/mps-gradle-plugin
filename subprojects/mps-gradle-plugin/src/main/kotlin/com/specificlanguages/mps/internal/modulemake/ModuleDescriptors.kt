package com.specificlanguages.mps.internal.modulemake

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import java.io.File

internal enum class ModuleKind { LANGUAGE, SOLUTION, DEVKIT, GENERATOR }

/** How MPS compiles a module, from the `compile` attribute of its Java facet. */
internal enum class JavaCompile {
    /** MPS compiles the generated sources into `classes_gen`. */
    MPS,

    /** Classes come from elsewhere (typically `lib/` jars); MPS doesn't compile the module. */
    EXT,

    /** The module is generated but not compiled. */
    OFF,

    /** The module has no Java facet. */
    NONE,
}

/**
 * The parts of a module descriptor (`.mpl`, `.msd`, `.devkit`, or a generator nested in an `.mpl`) that decide which
 * modules a module make needs and where it writes.
 *
 * Module references are kept as module UUIDs.
 */
internal data class ModuleDescriptor(
    val kind: ModuleKind,
    val name: String,
    val uuid: String,
    /** The descriptor file; for a generator, the descriptor of its language. */
    val file: File,
    val dependencies: List<String>,
    /** Languages from `languageVersions`. */
    val usedLanguages: List<String>,
    val extendedLanguages: List<String> = emptyList(),
    val runtimes: List<String> = emptyList(),
    val generators: List<ModuleDescriptor> = emptyList(),
    /** For generators: generators whose templates this generator uses (`external-templates`). */
    val externalTemplateGenerators: List<String> = emptyList(),
    val javaCompile: JavaCompile = JavaCompile.NONE,
    /** The `classes` path of the Java facet with `${module}` expanded. */
    val classesDirectory: File? = null,
    val hasTestsFacet: Boolean = false,
    /**
     * Directories (or jars) that model roots of the module point to. Paths that start with a path macro other than
     * `${module}` are left out.
     */
    val modelRootDirectories: List<File> = emptyList(),
    /**
     * Jars and folders of the Java facet's `<library>` entries. Paths that start with a path macro other than
     * `${module}` are left out.
     */
    val libraries: List<File> = emptyList(),
    val exportedLanguages: List<String> = emptyList(),
    val exportedSolutions: List<String> = emptyList(),
    val extendedDevKits: List<String> = emptyList(),
) {
    /** The directory `${module}` expands to. */
    val moduleDirectory: File get() = file.parentFile

    /** All modules defined by this descriptor: the module itself and its generators. */
    val allModules: List<ModuleDescriptor> get() = listOf(this) + generators

    /**
     * The folders a make of this module writes, following MPS defaults: `source_gen` and `source_gen.caches` next to
     * the classes folder (for a language or solution, in the module folder), the classes folder itself, and
     * `test_gen` / `test_gen.caches` for modules with the tests facet.
     */
    fun outputDirectories(): List<File> = namedOutputDirectories().values.toList()

    /**
     * [outputDirectories] by name: the module name, a slash and the folder's path relative to [moduleDirectory] (for a
     * generator, the folder of its language).
     */
    fun namedOutputDirectories(): Map<String, File> = computeOutputDirectories()
        .associateBy { "$name/${it.relativeTo(moduleDirectory).invariantSeparatorsPath}" }

    private fun computeOutputDirectories(): List<File> {
        val outputParent = when (kind) {
            ModuleKind.GENERATOR -> classesDirectory?.parentFile ?: moduleDirectory.resolve("generator")
            else -> moduleDirectory
        }
        return buildList {
            add(outputParent.resolve("source_gen"))
            add(outputParent.resolve("source_gen.caches"))
            if (javaCompile == JavaCompile.MPS && classesDirectory != null) add(classesDirectory)
            if (hasTestsFacet) {
                add(outputParent.resolve("test_gen"))
                add(outputParent.resolve("test_gen.caches"))
            }
        }
    }
}

/** Parses the module descriptor [content] of [file]. */
internal fun parseModuleDescriptor(file: File, content: ByteArray): ModuleDescriptor {
    val root = newDocumentBuilder()
        .parse(InputSource(ByteArrayInputStream(content)).apply { systemId = file.path })
        .documentElement
    return when (root.tagName) {
        "language" -> readModule(root, file, ModuleKind.LANGUAGE, root.getAttribute("namespace"))
        "solution" -> readModule(root, file, ModuleKind.SOLUTION, root.getAttribute("name"))
        "dev-kit" -> ModuleDescriptor(
            kind = ModuleKind.DEVKIT,
            name = root.getAttribute("name"),
            uuid = root.getAttribute("uuid"),
            file = file,
            dependencies = emptyList(),
            usedLanguages = emptyList(),
            exportedLanguages = root.childElements("exported-language").map { moduleId(it.getAttribute("name")) },
            exportedSolutions = root.childElements("exported-solutions").flatMap { it.childElements("exported-solution") }
                .map { moduleId(it.textContent) },
            extendedDevKits = root.childElements("extendedDevKits").flatMap { it.childElements("extendedDevKit") }
                .map { moduleId(it.textContent) },
        )
        else -> throw MpsFileFormatException("${file.path} is not an MPS module descriptor (root element <${root.tagName}>)")
    }
}

private fun readModule(element: Element, file: File, kind: ModuleKind, name: String): ModuleDescriptor {
    val moduleDirectory = file.parentFile
    fun expand(path: String) = File(path.replace("\${module}", moduleDirectory.path)).normalize()
    fun expandModuleRelative(path: String) = path.takeUnless { it.replace("\${module}", "").contains("\${") }?.let(::expand)

    val javaFacet = element.childElements("facets").flatMap { it.childElements("facet") }
        .firstOrNull { it.getAttribute("type") == "java" }
    val javaCompile = when (javaFacet?.getAttribute("compile")) {
        null -> JavaCompile.NONE
        "ext" -> JavaCompile.EXT
        "off" -> JavaCompile.OFF
        else -> JavaCompile.MPS
    }
    val classesDirectory = javaFacet?.childElements("classes")?.firstOrNull()?.getAttribute("path")
        ?.takeIf { it.isNotEmpty() }?.let(::expand)
        ?: if (kind == ModuleKind.GENERATOR) moduleDirectory.resolve("generator/classes_gen") else moduleDirectory.resolve("classes_gen")

    val modelRootDirectories = element.childElements("models").flatMap { it.childElements("modelRoot") }.flatMap { root ->
        val contentPath = expandModuleRelative(root.getAttribute("contentPath")) ?: return@flatMap emptyList()
        val sourceRoots = root.childElements("sourceRoot").mapNotNull { sourceRoot ->
            val location = sourceRoot.getAttribute("location")
            if (location.isNotEmpty()) contentPath.resolve(location).normalize()
            else expandModuleRelative(sourceRoot.getAttribute("path"))
        }
        sourceRoots.ifEmpty { listOf(contentPath) }
    }
    val libraries = javaFacet?.childElements("library").orEmpty().mapNotNull { expandModuleRelative(it.getAttribute("location")) }

    return ModuleDescriptor(
        kind = kind,
        name = name,
        uuid = element.getAttribute("uuid"),
        file = file,
        dependencies = element.childElements("dependencies").flatMap { it.childElements("dependency") }
            .map { moduleId(it.textContent) },
        usedLanguages = element.childElements("languageVersions").flatMap { it.childElements("language") }
            .mapNotNull { languageId(it.getAttribute("slang")) },
        extendedLanguages = element.childElements("extendedLanguages").flatMap { it.childElements("extendedLanguage") }
            .map { moduleId(it.textContent) },
        runtimes = element.childElements("runtime").flatMap { it.childElements("dependency") }.map { moduleId(it.textContent) },
        generators = element.childElements("generators").flatMap { it.childElements("generator") }.map { generator ->
            readModule(generator, file, ModuleKind.GENERATOR, generator.getAttribute("namespace").ifEmpty { generator.getAttribute("name") })
        },
        externalTemplateGenerators = element.childElements("external-templates").flatMap { it.childElements("generator") }
            .map { moduleId(it.getAttribute("generatorUID")) },
        javaCompile = javaCompile,
        classesDirectory = classesDirectory,
        hasTestsFacet = element.childElements("facets").flatMap { it.childElements("facet") }.any { it.getAttribute("type") == "tests" },
        modelRootDirectories = modelRootDirectories,
        libraries = libraries,
    )
}

/** The UUID of a module reference written as `uuid(name)`. */
private fun moduleId(reference: String): String = reference.trim().substringBefore('(')

/** The UUID of a language reference written as `l:uuid:name`. */
private fun languageId(slang: String): String? =
    slang.split(':').takeIf { it.size >= 3 && it[0] == "l" }?.get(1)
