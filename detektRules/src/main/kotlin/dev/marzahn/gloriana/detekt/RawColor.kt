package dev.marzahn.gloriana.detekt

import dev.detekt.api.Config
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtExpression

class RawColor(config: Config) : Rule(
  config,
  "Colours come from the theme, so every screen follows the shared design system in light and dark.",
) {
  override fun visitCallExpression(expression: KtCallExpression) {
    super.visitCallExpression(expression)
    val colour = when (expression.calleeName()) {
      "Color" -> expression.takeIf { it.isTopLevelCall() }
      in factories -> expression.parent.takeIf { expression.receiver()?.namesTopLevel("Color") == true }
      else -> null
    }
    if (colour is KtElement && expression.isBuiltFromLiterals()) report(colour, MESSAGE)
  }

  override fun visitDotQualifiedExpression(expression: KtDotQualifiedExpression) {
    super.visitDotQualifiedExpression(expression)
    if (expression.memberNameOf("Color") in hues) report(expression, MESSAGE)
  }

  private fun KtCallExpression.isBuiltFromLiterals(): Boolean {
    val arguments = valueArguments.map { it.getArgumentExpression() }
    return arguments.isNotEmpty() && arguments.all { it.isNumberLiteral() || it.isColourSpace() }
  }

  private fun KtExpression?.isColourSpace(): Boolean = memberNameOf("ColorSpaces") != null

  companion object {
    const val NAME = "RawColor"
    private const val MESSAGE = "A colour literal: take the colour from GlorianaTheme.colors instead."
    private val hues = setOf("Red", "Green", "Blue", "Yellow", "Cyan", "Magenta", "Gray", "LightGray", "DarkGray")
    private val factories = setOf("hsv", "hsl", "rgb", "argb")
  }
}
