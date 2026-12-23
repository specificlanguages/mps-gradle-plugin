package com.specificlanguages.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtFile

/** Reports top-level `internal` types that lack a non-blank KDoc comment explaining their responsibility. */
class UndocumentedInternalClass(config: Config) :
    Rule(config, "Every top-level internal type must have a KDoc comment explaining its responsibility.") {

    override fun visitKtFile(file: KtFile) {
        if (file.isScript()) return
        for (declaration in file.declarations.filterIsInstance<KtClassOrObject>()) {
            if (!declaration.hasModifier(KtTokens.INTERNAL_KEYWORD)) continue
            val kdoc = declaration.docComment
            val hasContent =
                kdoc != null &&
                    kdoc.text.removePrefix("/**").removeSuffix("*/").lines().any {
                        it.trim().trim('*').isNotBlank()
                    }
            if (!hasContent) {
                val name = declaration.name ?: continue
                report(
                    Finding(
                        Entity.atName(declaration),
                        "Internal type '$name' must have a KDoc comment explaining its responsibility.",
                    )
                )
            }
        }
    }
}
