package com.specificlanguages.mps.internal

import org.gradle.api.attributes.Attribute

/**
 * Tells the MPS variants of `apiElements` apart by what they contain: packaged modules or the sources of build
 * solutions. Variants with the same contents, such as the zip and the artifacts directories, differ in their artifact
 * type.
 */
internal val MPS_CONTENTS_ATTRIBUTE: Attribute<String> =
    Attribute.of("com.specificlanguages.mps.contents", String::class.java)

/** The packaged modules of the published main builds: the zip, or their artifacts directories. */
internal const val MPS_CONTENTS_ARTIFACTS = "artifacts"

/** The sources of the build solutions of the published main builds and of the modules that they depend on. */
internal const val MPS_CONTENTS_BUILD_SOLUTIONS = "build-solutions"
