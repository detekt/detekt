package dev.detekt.rulehelpers

import org.jetbrains.kotlin.analysis.api.expressions.expressionType
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds
import org.jetbrains.kotlin.analysis.api.types.classId
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.KtValueArgument

fun KtValueArgument.isString(): Boolean {
    val argumentExpression = getArgumentExpression() ?: return false

    analyze(argumentExpression) {
        val type = argumentExpression.expressionType
        return argumentExpression is KtStringTemplateExpression ||
            (type != null && type.classId == KaStandardTypeClassIds.STRING)
    }
}

fun List<KtValueArgument>.isEmptyOrSingleStringArgument(): Boolean = isEmpty() || singleOrNull()?.isString() == true
