package com.specificlanguages.mps.internal

import com.specificlanguages.mps.CachingOptions
import com.specificlanguages.mps.ExtraOutputDirectories
import com.specificlanguages.mps.ExtraOutputRules
import com.specificlanguages.mps.ExtraOutputs
import com.specificlanguages.mps.deps.ModuleId
import java.util.Locale
import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.GradleException

/**
 * Mutable implementation of `mps.caching` and its [ExtraOutputs] block, accumulating rules before
 * `mps.makeModulesSeparately()` and freezing them into a [Snapshot].
 */
internal abstract class DefaultCachingOptions @Inject constructor() : CachingOptions, ExtraOutputs {
    /** Immutable snapshot of `mps.caching` rules captured when `mps.makeModulesSeparately()` is called. */
    class Snapshot(val extraOutputRules: ExtraOutputRules, val ignoredBuildConcepts: Set<String>)

    private val byLanguage: MutableMap<ModuleId, MutableSet<String>> = linkedMapOf()
    private val byDevKit: MutableMap<ModuleId, MutableSet<String>> = linkedMapOf()
    private val byModule: MutableMap<ModuleId, MutableSet<String>> = linkedMapOf()
    private val ignoredConcepts: MutableSet<String> = linkedSetOf()
    private var frozen = false

    override fun extraOutputs(configure: Action<in ExtraOutputs>) {
        checkExtraOutputsMutable()
        configure.execute(this)
    }

    override fun ignoreBuildConcepts(vararg concepts: String) {
        if (frozen) {
            throw GradleException(
                "Ignored build concepts cannot be configured after mps.makeModulesSeparately() was called."
            )
        }
        for (concept in concepts) {
            val trimmed = concept.trim()
            if (trimmed.isEmpty()) {
                throw GradleException("Ignored build concept name must not be blank.")
            }
            ignoredConcepts.add(trimmed)
        }
    }

    override fun language(moduleReference: String, configure: Action<in ExtraOutputDirectories>) {
        configure.execute(directoriesFor(byLanguage, moduleReference))
    }

    override fun devkit(moduleReference: String, configure: Action<in ExtraOutputDirectories>) {
        configure.execute(directoriesFor(byDevKit, moduleReference))
    }

    override fun module(moduleReference: String, configure: Action<in ExtraOutputDirectories>) {
        configure.execute(directoriesFor(byModule, moduleReference))
    }

    fun snapshot(): Snapshot {
        frozen = true
        return Snapshot(
            ExtraOutputRules(
                byLanguage = byLanguage.mapValues { (_, directories) -> directories.sorted() },
                byDevKit = byDevKit.mapValues { (_, directories) -> directories.sorted() },
                byModule = byModule.mapValues { (_, directories) -> directories.sorted() },
            ),
            ignoredConcepts.toSet(),
        )
    }

    private fun checkExtraOutputsMutable() {
        if (frozen) {
            throw GradleException("Extra outputs cannot be configured after mps.makeModulesSeparately() was called.")
        }
    }

    private fun directoriesFor(
        targets: MutableMap<ModuleId, MutableSet<String>>,
        moduleReference: String,
    ): ExtraOutputDirectories {
        checkExtraOutputsMutable()
        val id = parseModuleReference(moduleReference)
        val directories = targets.getOrPut(id) { linkedSetOf() }
        return object : ExtraOutputDirectories {
            override fun directory(path: String) {
                checkExtraOutputsMutable()
                directories.add(normalizeExtraOutputPath(path))
            }
        }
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
