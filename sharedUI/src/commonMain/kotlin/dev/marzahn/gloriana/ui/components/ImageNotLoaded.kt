package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_image
import dev.marzahn.gloriana.ui.resources.image_not_loaded
import dev.marzahn.gloriana.ui.resources.image_not_loaded_alt
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private const val DASH_ON = 6f
private const val DASH_OFF = 4f

@Composable
fun ImageNotLoaded(alt: String, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val radius = GlorianaTheme.shapes.controlRadius
  val text = if (alt.isBlank()) {
    stringResource(Res.string.image_not_loaded)
  } else {
    stringResource(Res.string.image_not_loaded_alt, alt)
  }
  Row(
    modifier
      .fillMaxWidth()
      .drawBehind {
        drawRoundRect(
          colors.borderStrong,
          cornerRadius = CornerRadius(radius.toPx()),
          style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(DASH_ON, DASH_OFF))),
        )
      }
      .padding(GlorianaTheme.spacing.s12),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    Icon(painterResource(Res.drawable.ic_image), null, tint = colors.textSubtle)
    Text(text, style = GlorianaTheme.type.material.bodyMedium, color = colors.textSubtle)
  }
}
