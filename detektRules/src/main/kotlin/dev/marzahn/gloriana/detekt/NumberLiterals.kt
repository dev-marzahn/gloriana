package dev.marzahn.gloriana.detekt

import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtConstantExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtParenthesizedExpression
import org.jetbrains.kotlin.psi.KtPrefixExpression

internal fun KtExpression?.isNumberLiteral(): Boolean = when (this) {
  is KtConstantExpression -> node.elementType in numberConstants
  is KtParenthesizedExpression -> expression.isNumberLiteral()
  is KtPrefixExpression -> operationToken in signs && baseExpression.isNumberLiteral()
  is KtBinaryExpression -> left.isNumberLiteral() && right.isNumberLiteral()
  else -> false
}

private val numberConstants = setOf(KtNodeTypes.INTEGER_CONSTANT, KtNodeTypes.FLOAT_CONSTANT)

private val signs = setOf(KtTokens.MINUS, KtTokens.PLUS)
