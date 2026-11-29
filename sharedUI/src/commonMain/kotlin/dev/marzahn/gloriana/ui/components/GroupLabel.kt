package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

@Composable
fun GroupLabel(text: String, inset: Dp, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  Text(
    text,
    modifier.padding(start = inset, top = spacing.s14, bottom = spacing.s6),
    style = GlorianaTheme.type.material.labelLarge,
    color = GlorianaTheme.colors.textSubtle,
  )
}
