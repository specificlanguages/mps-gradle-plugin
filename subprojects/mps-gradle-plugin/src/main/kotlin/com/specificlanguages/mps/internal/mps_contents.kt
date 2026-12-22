package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MakeModulesSeparatelyOptIn
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.artifacts.ConsumableConfiguration
import org.gradle.api.attributes.Attribute

/** The descriptors, sources and make outputs of one published module and its export closure. */
internal const val MPS_CONTENTS_MODULE_OUTPUTS = "module-outputs"

/** Identifies the module of a `module-outputs` secondary variant of `apiElements` by its MPS module ID. */
internal val MPS_MODULE_ATTRIBUTE: Attribute<String> =
    Attribute.of("com.specificlanguages.mps.module", String::class.java)

/**
 * Whether the Gradle project makes its modules separately (`"true"` or `"false"`), on the `artifactDirectories` and
 * `buildSolutions` secondary variants of `apiElements` so make tasks distinguish Gradle projects that opt in from those
 * that don't.
 */
internal val MPS_MAKES_MODULES_SEPARATELY_ATTRIBUTE: Attribute<String> =
    Attribute.of("com.specificlanguages.mps.makes-modules-separately", String::class.java)

internal const val MPS_MAKES_MODULES_SEPARATELY_TRUE = "true"
internal const val MPS_MAKES_MODULES_SEPARATELY_FALSE = "false"

/** Marks the secondary variant [variantName] of [apiElements] with [MPS_MAKES_MODULES_SEPARATELY_ATTRIBUTE]. */
internal fun markVariantMakesModulesSeparately(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    variantName: String,
    optIn: MakeModulesSeparatelyOptIn,
) {
    apiElements.configure {
        outgoing.variants.named(variantName) {
            attributes.attribute(MPS_MAKES_MODULES_SEPARATELY_ATTRIBUTE, MPS_MAKES_MODULES_SEPARATELY_FALSE)
        }
    }
    optIn.whenRequested {
        apiElements.configure {
            outgoing.variants.named(variantName) {
                attributes.attribute(MPS_MAKES_MODULES_SEPARATELY_ATTRIBUTE, MPS_MAKES_MODULES_SEPARATELY_TRUE)
            }
        }
    }
}
