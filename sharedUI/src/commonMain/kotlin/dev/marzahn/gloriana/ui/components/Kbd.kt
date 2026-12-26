package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

sealed interface Kbd {
  val symbol: String

  data class Literal(override val symbol: String) : Kbd

  data class Modifier(override val symbol: String, val spokenName: String) : Kbd
}

@Composable
fun Kbd(key: String, modifier: Modifier = Modifier) = Kbd(Kbd.Literal(key), modifier)

@Composable
fun Kbd(key: Kbd, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val fonts = GlorianaTheme.fonts
  val style = GlorianaTheme.type.material.labelMedium.copy(
    fontFamily = when (key) {
      is Kbd.Modifier -> fonts.ui
      is Kbd.Literal -> fonts.mono
    },
  )
  val minSide = with(LocalDensity.current) { style.lineHeight.toDp() } + ElizabethTokens.space2 * 2
  val spoken = (key as? Kbd.Modifier)?.spokenName
  Box(
    modifier
      .defaultMinSize(minWidth = minSide, minHeight = minSide)
      .background(colors.rail, GlorianaTheme.shapes.tag)
      .padding(horizontal = ElizabethTokens.space4, vertical = ElizabethTokens.space2)
      .then(if (spoken != null) Modifier.semantics { contentDescription = spoken } else Modifier),
    contentAlignment = Alignment.Center,
  ) {
    Text(key.symbol, style = style, color = colors.textMuted, maxLines = 1)
  }
}
