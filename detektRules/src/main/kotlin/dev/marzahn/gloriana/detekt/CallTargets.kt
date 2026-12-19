package dev.marzahn.gloriana.detekt

import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtQualifiedExpression

internal fun KtCallExpression.calleeName(): String? = calleeExpression?.text

internal fun KtCallExpression.receiver(): KtExpression? =
  (parent as? KtQualifiedExpression)?.takeIf { it.selectorExpression == this }?.receiverExpression

internal fun KtCallExpression.isTopLevelCall(): Boolean = receiver().let { it == null || it.isPackagePath() }

internal fun KtCallExpression.argument(name: String, position: Int): KtExpression? {
  val named = valueArguments.firstOrNull { it.getArgumentName()?.asName?.asString() == name }
  val positional = valueArguments.getOrNull(position)?.takeIf { it.getArgumentName() == null }
  return (named ?: positional)?.getArgumentExpression()
}

internal fun KtExpression.namesTopLevel(name: String): Boolean = when (this) {
  is KtNameReferenceExpression -> getReferencedName() == name
  is KtDotQualifiedExpression -> receiverExpression.isPackagePath() && selectorExpression?.namesTopLevel(name) == true
  else -> false
}

internal fun KtExpression?.memberNameOf(owner: String): String? {
  if (this !is KtDotQualifiedExpression || !receiverExpression.namesTopLevel(owner)) return null
  return (selectorExpression as? KtNameReferenceExpression)?.getReferencedName()
}

private fun KtExpression.isPackagePath(): Boolean = this is KtDotQualifiedExpression && isLowercaseNameChain()

private fun KtExpression.isLowercaseNameChain(): Boolean = when (this) {
  is KtNameReferenceExpression -> getReferencedName().first().isLowerCase()
  is KtDotQualifiedExpression ->
    receiverExpression.isLowercaseNameChain() && selectorExpression?.isLowercaseNameChain() == true
  else -> false
}
