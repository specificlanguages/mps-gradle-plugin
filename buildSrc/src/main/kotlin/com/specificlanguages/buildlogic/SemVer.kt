package com.specificlanguages.buildlogic

import org.gradle.api.GradleException

/** A semantic-version change level, ordered from smallest to largest. */
enum class ChangeLevel {
    NONE,
    PATCH,
    MINOR,
    MAJOR,
}

internal data class Version(val major: Int, val minor: Int, val patch: Int)

private val RELEASE_VERSION = Regex("""\d+\.\d+\.\d+""")

/**
 * SemVer 2.0.0 §9 prerelease identifier: numeric without leading zeros, or alphanumeric with at least one
 * letter/hyphen. Keep in sync with the tag-parsing regex in `.github/workflows/publish.yml`.
 */
private const val PRERELEASE_IDENTIFIER_PATTERN = """(?:0|[1-9]\d*|[0-9A-Za-z-]*[A-Za-z-][0-9A-Za-z-]*)"""
private val PRERELEASE_SUFFIX = Regex("""$PRERELEASE_IDENTIFIER_PATTERN(?:\.$PRERELEASE_IDENTIFIER_PATTERN)*""")

private const val SNAPSHOT_SUFFIX = "-SNAPSHOT"

/** Returns the `major.minor.patch` core of [version], stripping any prerelease (`-...`) or build (`+...`) suffix. */
fun coreVersion(version: String): String = version.substringBefore('-').substringBefore('+')

/** Whether [version] ends with `-SNAPSHOT` (case-insensitively). */
fun isSnapshotVersion(version: String): Boolean = version.endsWith(SNAPSHOT_SUFFIX, ignoreCase = true)

/** Removes a trailing `-SNAPSHOT` suffix (case-insensitively) if present, otherwise returns [version] unchanged. */
fun stripSnapshotSuffix(version: String): String =
    if (isSnapshotVersion(version)) version.dropLast(SNAPSHOT_SUFFIX.length) else version

/** Whether [version] is a plain stable release (`major.minor.patch` with no prerelease or build suffix). */
fun isStableReleaseVersion(version: String): Boolean = RELEASE_VERSION.matches(version)

/**
 * Whether [identifier] is a valid SemVer 2.0.0 prerelease identifier (excluding any identifier ending in `SNAPSHOT`,
 * case-insensitively, which Maven and Gradle treat as snapshots).
 */
fun isValidPrereleaseIdentifier(identifier: String): Boolean =
    PRERELEASE_SUFFIX.matches(identifier) && !identifier.endsWith("SNAPSHOT", ignoreCase = true)

/** Whether [version] is a publishable SemVer prerelease (`<major>.<minor>.<patch>-<prerelease>`, not a snapshot). */
fun isPrereleaseVersion(version: String): Boolean {
    val dash = version.indexOf('-')
    if (dash < 0) return false
    val core = version.substring(0, dash)
    val suffix = version.substring(dash + 1)
    return isStableReleaseVersion(core) && isValidPrereleaseIdentifier(suffix)
}

/** Whether [version] is publishable: either a stable release or a prerelease (never a snapshot). */
fun isPublishableVersion(version: String): Boolean = isStableReleaseVersion(version) || isPrereleaseVersion(version)

/** Throws [GradleException] if [version] is a snapshot or not a valid publishable version. */
internal fun requirePublishableVersion(version: String, snapshotMessage: String, invalidPrefix: String) {
    if (isSnapshotVersion(version)) {
        throw GradleException(snapshotMessage)
    }
    if (!isPublishableVersion(version)) {
        throw GradleException(
            "$invalidPrefix '$version'; " +
                "expected '<major>.<minor>.<patch>' or '<major>.<minor>.<patch>-<prerelease>'."
        )
    }
}

/**
 * Throws [GradleException] if [version] is a prerelease whose `major.minor.patch` core is not strictly greater than
 * [lastStableRelease].
 */
internal fun requirePrereleaseAboveStable(version: String, lastStableRelease: String?, action: String) {
    if (!isPrereleaseVersion(version) || lastStableRelease == null) return
    if (bumpLevel(lastStableRelease, version) == ChangeLevel.NONE) {
        throw GradleException(
            "Cannot $action prerelease '$version': core version ${coreVersion(version)} must be greater than " +
                "the latest stable release $lastStableRelease; bump gradle.properties first."
        )
    }
}

/**
 * Parses the numeric `major.minor.patch` core of a version, ignoring any prerelease or build suffix (everything from
 * the first `-` or `+`) and any components beyond the third.
 */
internal fun parseVersion(version: String): Version {
    val parts = coreVersion(version).split('.')
    fun part(index: Int) = parts.getOrNull(index)?.toIntOrNull() ?: 0
    return Version(part(0), part(1), part(2))
}

private val VERSION_ORDER =
    Comparator<String> { a, b ->
        compareValuesBy(parseVersion(a), parseVersion(b), { it.major }, { it.minor }, { it.patch })
    }

/**
 * The change level represented by moving from [baseline] to [target]. A target that is equal to or lower than the
 * baseline yields [ChangeLevel.NONE].
 */
fun bumpLevel(baseline: String, target: String): ChangeLevel {
    val from = parseVersion(baseline)
    val to = parseVersion(target)
    return when {
        to.major > from.major -> ChangeLevel.MAJOR
        to.major < from.major -> ChangeLevel.NONE
        to.minor > from.minor -> ChangeLevel.MINOR
        to.minor < from.minor -> ChangeLevel.NONE
        to.patch > from.patch -> ChangeLevel.PATCH
        else -> ChangeLevel.NONE
    }
}

/**
 * The highest stable release version (`major.minor.patch` with no prerelease suffix) among [versions], or `null` if
 * there is none.
 */
fun selectLatestRelease(versions: List<String>): String? =
    versions.filter(::isStableReleaseVersion).maxWithOrNull(VERSION_ORDER)
