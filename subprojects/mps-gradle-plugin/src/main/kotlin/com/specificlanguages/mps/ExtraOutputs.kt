package com.specificlanguages.mps

import com.specificlanguages.mps.deps.ModuleId
import java.util.Locale
import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Incubating

/**
 * Configures extra output directories written by MPS make facets or generators that are not declared in module
 * descriptors, such as `doc_gen` written by mbeddr's documentation languages.
 *
 * Configured inside [CachingOptions.extraOutputs]. This type is experimental, like
 * [MpsExtension.makeModulesSeparately]: its methods may change in minor releases.
 */
@Incubating
interface ExtraOutputs {
    /**
     * Adds extra output directories for every own module whose models use or engage the language identified by
     * [moduleReference] (a module reference such as `2374bc90-7e37-41f1-a9c4-c2e35194c36a(com.mbeddr.doc)` or a bare
     * module ID).
     *
     * Models match when they import the language directly, import an own devkit that exports it (directly or through
     * extended own devkits), or engage it on generation. External devkits are not expanded at configuration time; use
     * [devkit] to match modules that import an external devkit. Unmatched rules are ignored.
     */
    fun language(moduleReference: String, configure: Action<in ExtraOutputDirectories>)

    /**
     * Adds extra output directories for every own module whose models import the devkit identified by [moduleReference]
     * (a module reference such as `a2eb3a43-fcc2-4200-80dc-c60110c4862d(jetbrains.mps.devkit.templates)` or a bare
     * module ID).
     *
     * Models match when they import the devkit directly or import an own devkit that extends it (directly or through
     * extended own devkits). External devkits are not expanded at configuration time. Unmatched rules are ignored.
     */
    fun devkit(moduleReference: String, configure: Action<in ExtraOutputDirectories>)

    /**
     * Adds extra output directories for the own module identified by [moduleReference] (a module reference or a bare
     * module ID). Unmatched rules are ignored.
     */
    fun module(moduleReference: String, configure: Action<in ExtraOutputDirectories>)
}

/**
 * Lists extra output directories relative to the parent of a module's output root (by default the module directory for
 * languages and solutions, and `<module>/generator` for nested generators).
 *
 * This type is experimental, like [MpsExtension.makeModulesSeparately]: its methods may change in minor releases.
 */
@Incubating
interface ExtraOutputDirectories {
    /**
     * Declares a directory at [path] relative to the parent of the module's output root as an output directory of
     * matching make tasks. Must be a non-empty relative path without `${...}` path variables that stays inside the base
     * directory (not `.` and not escaping via `..`).
     */
    fun directory(path: String)
}

internal abstract class DefaultExtraOutputs @Inject constructor(private val rules: MutableExtraOutputRules) :
    ExtraOutputs {
    override fun language(moduleReference: String, configure: Action<in ExtraOutputDirectories>) {
        configure.execute(rules.languageDirectories(moduleReference))
    }

    override fun devkit(moduleReference: String, configure: Action<in ExtraOutputDirectories>) {
        configure.execute(rules.devKitDirectories(moduleReference))
    }

    override fun module(moduleReference: String, configure: Action<in ExtraOutputDirectories>) {
        configure.execute(rules.moduleDirectories(moduleReference))
    }
}

internal class MutableExtraOutputRules {
    private val byLanguage: MutableMap<ModuleId, MutableSet<String>> = linkedMapOf()
    private val byDevKit: MutableMap<ModuleId, MutableSet<String>> = linkedMapOf()
    private val byModule: MutableMap<ModuleId, MutableSet<String>> = linkedMapOf()
    private var frozen = false

    fun languageDirectories(moduleReference: String): ExtraOutputDirectories =
        directoriesFor(byLanguage, moduleReference)

    fun devKitDirectories(moduleReference: String): ExtraOutputDirectories = directoriesFor(byDevKit, moduleReference)

    fun moduleDirectories(moduleReference: String): ExtraOutputDirectories = directoriesFor(byModule, moduleReference)

    fun checkMutable() {
        if (frozen) {
            throw GradleException("Extra outputs cannot be configured after mps.makeModulesSeparately() was called.")
        }
    }

    fun snapshot(): ExtraOutputRules {
        frozen = true
        return ExtraOutputRules(
            byLanguage = byLanguage.mapValues { (_, directories) -> directories.sorted() },
            byDevKit = byDevKit.mapValues { (_, directories) -> directories.sorted() },
            byModule = byModule.mapValues { (_, directories) -> directories.sorted() },
        )
    }

    private fun directoriesFor(
        targets: MutableMap<ModuleId, MutableSet<String>>,
        moduleReference: String,
    ): ExtraOutputDirectories {
        checkMutable()
        val id = parseModuleReference(moduleReference)
        val directories = targets.getOrPut(id) { linkedSetOf() }
        return object : ExtraOutputDirectories {
            override fun directory(path: String) {
                checkMutable()
                directories.add(normalizeExtraOutputPath(path))
            }
        }
    }
}

/** Extra output directory rules by language ID, devkit ID, and module ID, snapshotted when planning make tasks. */
internal class ExtraOutputRules(
    val byLanguage: Map<ModuleId, List<String>> = emptyMap(),
    val byDevKit: Map<ModuleId, List<String>> = emptyMap(),
    val byModule: Map<ModuleId, List<String>> = emptyMap(),
) {
    /**
     * Distinct sorted relative output paths declared for [moduleId] with [usedAndEngagedLanguages] and [usedDevKits].
     */
    fun directoriesFor(
        moduleId: ModuleId,
        usedAndEngagedLanguages: Collection<ModuleId>,
        usedDevKits: Collection<ModuleId>,
    ): List<String> = buildSet {
        byModule[moduleId]?.let(::addAll)
        for (language in usedAndEngagedLanguages) {
            byLanguage[language]?.let(::addAll)
        }
        for (devKit in usedDevKits) {
            byDevKit[devKit]?.let(::addAll)
        }
    }
        .sorted()

    companion object {
        val EMPTY = ExtraOutputRules()
    }
}

private val UUID_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

private fun parseModuleReference(reference: String): ModuleId {
    val trimmed = reference.trim()
    val parsed = ModuleId.ofReference(trimmed)
    val rawId = parsed.value()
    val suffix = trimmed.removePrefix(rawId)
    val validHint =
        suffix.isEmpty() ||
            (suffix.startsWith("(") && suffix.endsWith(")") && suffix.substring(1, suffix.length - 1).isNotBlank())
    if (validHint) {
        when {
            UUID_PATTERN.matches(rawId) -> return ModuleId(rawId.lowercase(Locale.ROOT))
            rawId.startsWith("~") && rawId.drop(1).let { it.isNotEmpty() && it == it.trim() && ')' !in it } ->
                return parsed
        }
    }
    throw GradleException(
        "Invalid MPS module reference '$reference': expected a module reference such as " +
            "'<uuid>(<name>)' or a module ID (a UUID or '~<name>')."
    )
}

private fun normalizeExtraOutputPath(path: String): String {
    val trimmed = path.trim()
    invalidRawPathReason(path, trimmed)?.let { invalidExtraOutputPath(path, it) }

    val segments = ArrayDeque<String>()
    for (segment in trimmed.replace('\\', '/').split('/')) {
        if (segment != segment.trim()) {
            invalidExtraOutputPath(path, "must not have leading or trailing whitespace in path segments.")
        }
        when (segment) {
            "",
            "." -> {}
            ".." -> {
                if (segments.isEmpty()) invalidExtraOutputPath(path, "must not escape the base directory.")
                segments.removeLast()
            }
            else -> segments.addLast(segment)
        }
    }
    if (segments.isEmpty()) {
        invalidExtraOutputPath(path, "must refer to a subdirectory, not the base directory itself.")
    }
    return segments.joinToString("/")
}

private fun invalidRawPathReason(raw: String, trimmed: String): String? =
    when {
        trimmed.isEmpty() -> "must not be blank."
        "\${" in raw -> "must be relative and not use path variables."
        trimmed.startsWith('/') || trimmed.startsWith('\\') -> "must be relative."
        trimmed.length >= 2 && trimmed[0].isLetter() && trimmed[1] == ':' -> "must be relative."
        else -> null
    }

private fun invalidExtraOutputPath(path: String, reason: String): Nothing =
    throw GradleException("Extra output directory path '$path' $reason")
