package com.specificlanguages.mps.internal

/** Names of configurations defined by the plugin. */
internal object ConfigurationNames {
    /**
     * External libraries and Gradle project dependencies that are transitively visible to the consumers of this Gradle
     * project (dependency scope).
     *
     * MPS does not distinguish between generation-only, runtime-only and API dependencies, but making this distinction
     * at least in this plugin could prove useful for third-party tooling.
     */
    const val API = "api"

    /**
     * External libraries and Gradle project dependencies that are only used for testing (dependency scope). Invisible
     * to the consumers of this Gradle project.
     */
    const val TEST_IMPLEMENTATION = "testImplementation"

    /**
     * External libraries and Gradle project dependencies whose packaged modules are included in the published zip of
     * this Gradle project (dependency scope). They are used to build this Gradle project like [API] dependencies but
     * are not visible to the consumers of this Gradle project and are not published as its dependencies. Their own
     * dependencies are not published either.
     */
    const val EMBEDDED = "embedded"

    /**
     * All external libraries and Gradle project dependencies needed to build this Gradle project and run its tests
     * (resolvable).
     */
    const val MPS_LIBRARIES = "mpsLibraries"

    /**
     * Non-test external libraries and Gradle project dependencies exposed or embedded by this Gradle project, forwarded
     * across `apiElements` (resolvable).
     */
    const val EXPORTED_MPS_LIBRARIES = "exportedMpsLibraries"

    /**
     * The packaged modules of this Gradle project along with all its non-test dependencies (consumable).
     *
     * Gradle Java plugins distinguish between 'API elements' (required to compile and run consumer Gradle projects) and
     * 'runtime elements' (only necessary to compile consumer Gradle projects). As noted in [API], MPS does not make
     * this distinction so we only have 'API elements' for now, but we may eventually introduce 'runtime elements' for
     * tooling.
     */
    const val API_ELEMENTS = "apiElements"

    /** The generic MPS distribution in a zip (resolvable, dependency scope). */
    const val MPS = "mps"

    /**
     * project-loader from mps-build-backends, which the make worker uses (resolvable, dependency scope). It has a
     * default dependency that can be overridden if the Gradle project needs a different version.
     */
    const val MPS_MAKE_WORKER = "mpsMakeWorker"

    /**
     * execute-generators from mps-build-backends, used to make build solutions in Gradle projects that do not opt into
     * `makeModulesSeparately()`.
     */
    const val EXECUTE_GENERATORS = "executeGenerators"
}
