package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

private const val CODE_BLOCK_SCALE = 0.9f

@Composable
@ReadOnlyComposable
internal fun tagStyle(block: NativeBlock, base: TextStyle): TextStyle = when (block) {
  is NativeBlock.TextBlock -> roleStyle(block.role, base)
  is NativeBlock.Preformatted ->
    base.copy(fontFamily = GlorianaTheme.fonts.mono, fontSize = base.fontSize * CODE_BLOCK_SCALE)
  is NativeBlock.Table -> GlorianaTheme.type.material.bodyMedium
  is NativeBlock.Container, is NativeBlock.Quote, is NativeBlock.ItemList, is NativeBlock.Details,
  is NativeBlock.Rule, is NativeBlock.Image, is NativeBlock.AsWritten -> base
}

@Composable
@ReadOnlyComposable
private fun roleStyle(role: TextBlockRole, base: TextStyle): TextStyle {
  val material = GlorianaTheme.type.material
  val display = GlorianaTheme.fonts.display
  return when (role) {
    TextBlockRole.Paragraph -> base
    TextBlockRole.Heading1, TextBlockRole.Heading2, TextBlockRole.Heading3 -> material.titleLarge
    TextBlockRole.Heading4, TextBlockRole.Heading5, TextBlockRole.Heading6 ->
      material.titleMedium.copy(fontFamily = display)
  }
}
