package com.specificlanguages.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtFile

/** Reports top-level `internal` types that do not reside alone in a file named `<ClassName>.kt`. */
class InternalClassOwnFile(config: Config) :
    Rule(config, "Each top-level internal type must live in its own file named after the type.") {

    override fun visitKtFile(file: KtFile) {
        if (file.isScript()) return
        val nonPrivateTypes =
            file.declarations.filterIsInstance<KtClassOrObject>().filterNot {
                it.hasModifier(KtTokens.PRIVATE_KEYWORD)
            }
        val actualFileName = file.name.substringAfterLast('/').substringAfterLast('\\')

        for (declaration in nonPrivateTypes) {
            if (!declaration.hasModifier(KtTokens.INTERNAL_KEYWORD)) continue
            val name = declaration.name ?: continue
            val expectedFileName = "$name.kt"
            val message =
                when {
                    actualFileName != expectedFileName ->
                        "Internal type '$name' must be in its own file named '$expectedFileName' " +
                            "(found in '$actualFileName')."
                    nonPrivateTypes.size > 1 ->
                        "Internal type '$name' must be the only non-private top-level type in '$actualFileName'."
                    else -> continue
                }
            report(Finding(Entity.atName(declaration), message))
        }
    }
}
