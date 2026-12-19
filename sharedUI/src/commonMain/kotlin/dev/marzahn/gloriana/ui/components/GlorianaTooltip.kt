package dev.marzahn.gloriana.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlorianaTooltip(
  text: String,
  modifier: Modifier = Modifier,
  side: TooltipSide = TooltipSide.Below,
  singleLine: Boolean = false,
  content: @Composable () -> Unit,
) {
  val anchor = when (side) {
    TooltipSide.Below -> TooltipAnchorPosition.Below
    TooltipSide.End -> TooltipAnchorPosition.End
  }
  TooltipBox(
    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(anchor),
    tooltip = {
      PlainTooltip(containerColor = GlorianaTheme.colors.inverse, contentColor = GlorianaTheme.colors.inverseFg) {
        if (singleLine) Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) else Text(text)
      }
    },
    state = rememberTooltipState(),
    modifier = modifier,
    content = content,
  )
}

enum class TooltipSide { Below, End }
