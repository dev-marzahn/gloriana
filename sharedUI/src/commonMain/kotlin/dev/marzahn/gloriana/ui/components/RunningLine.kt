package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.resizeUnclipped
import dev.marzahn.gloriana.ui.theme.withFullLineHeight

@Composable
fun RunningLine(text: String, modifier: Modifier = Modifier) =
  RunningWords(text, GlorianaTheme.type.material.bodySmall.withFullLineHeight(), modifier)

@Composable
internal fun RunningWords(
  text: String,
  style: TextStyle,
  modifier: Modifier = Modifier,
  maxLines: Int = Int.MAX_VALUE,
) {
  Row(
    modifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
  ) {
    RunningDot()
    Text(
      text,
      style = style,
      color = GlorianaTheme.colors.accentText,
      maxLines = maxLines,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
internal fun <S> FadingRunningLine(
  state: S,
  isRunning: (S) -> Boolean,
  content: @Composable (S) -> Unit,
) {
  val motion = GlorianaTheme.motion
  AnimatedContent(
    state,
    transitionSpec = {
      val startsOrStops = isRunning(initialState) != isRunning(targetState)
      ContentTransform(
        fadeIn(motion.fade { fast }),
        fadeOut(motion.fade { fast }),
        sizeTransform = motion.resizeUnclipped().takeIf { startsOrStops },
      )
    },
    label = "running line",
    contentKey = isRunning,
  ) { shown -> content(shown) }
}
