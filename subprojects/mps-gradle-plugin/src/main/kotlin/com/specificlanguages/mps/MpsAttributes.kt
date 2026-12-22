package com.specificlanguages.mps

import org.gradle.api.attributes.Attribute

/** Gradle dependency resolution attributes used by variants of `com.specificlanguages.mps`. */
object MpsAttributes {
    /**
     * Tells the MPS variants of `apiElements` apart by what they contain: packaged modules or the sources of build
     * solutions. Variants with the same contents, such as the zip and the artifacts directories, differ in their
     * artifact type.
     */
    @JvmField val CONTENTS: Attribute<String> = Attribute.of("com.specificlanguages.mps.contents", String::class.java)

    /** The packaged modules of the published main builds: the zip, or their artifacts directories. */
    const val CONTENTS_ARTIFACTS: String = "artifacts"

    /** The sources of the build solutions of the published main builds and of the modules that they depend on. */
    const val CONTENTS_BUILD_SOLUTIONS: String = "build-solutions"
}
