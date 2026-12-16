package dev.detekt.rulehelpers

import org.jetbrains.kotlin.psi.KtCallElement
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtOperationExpression
import org.jetbrains.kotlin.psi.KtPsiUtil
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtSimpleNameExpression

fun KtElement.getCalleeExpressionIfAny(): KtExpression? =
    when (val element = if (this is KtExpression) KtPsiUtil.deparenthesize(this) else this) {
        is KtSimpleNameExpression -> element
        is KtCallElement -> element.calleeExpression
        is KtQualifiedExpression -> element.selectorExpression?.getCalleeExpressionIfAny()
        is KtOperationExpression -> element.operationReference
        else -> null
    }
