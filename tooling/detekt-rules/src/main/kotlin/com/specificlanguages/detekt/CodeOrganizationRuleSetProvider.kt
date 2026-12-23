package com.specificlanguages.detekt

import dev.detekt.api.RuleName
import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

/** Provides custom detekt rules enforcing the repository's code-organization conventions. */
class CodeOrganizationRuleSetProvider : RuleSetProvider {
    override val ruleSetId: RuleSetId = RuleSetId("code-organization")

    override fun instance(): RuleSet =
        RuleSet(
            ruleSetId,
            mapOf(
                RuleName("InternalClassOwnFile") to ::InternalClassOwnFile,
                RuleName("UndocumentedInternalClass") to ::UndocumentedInternalClass,
            ),
        )
}
