package dev.marzahn.gloriana.detekt

import dev.detekt.api.Config
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression

class RawFontSize(config: Config) : Rule(
  config,
  "Text sizes come from the theme's type styles, so every screen follows the shared type scale.",
) {
  override fun visitDotQualifiedExpression(expression: KtDotQualifiedExpression) {
    super.visitDotQualifiedExpression(expression)
    val unit = (expression.selectorExpression as? KtNameReferenceExpression)?.getReferencedName()
    if (unit == "sp" && expression.receiverExpression.isNumberLiteral()) report(expression, MESSAGE)
  }

  override fun visitCallExpression(expression: KtCallExpression) {
    super.visitCallExpression(expression)
    if (expression.calleeName() != "TextUnit" || !expression.isTopLevelCall()) return
    val inSp = expression.argument("type", 1).memberNameOf("TextUnitType") == "Sp"
    if (inSp && expression.argument("value", 0).isNumberLiteral()) report(expression, MESSAGE)
  }

  companion object {
    const val NAME = "RawFontSize"
    private const val MESSAGE = "A raw sp size: take it from a GlorianaTheme.type style instead."
  }
}
