package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.default_mark
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private const val DEFAULT_NAME = "Default"

@Composable
fun DefaultMark(show: Boolean, modifier: Modifier = Modifier, growRowHeight: Boolean = true) = FadingMark(
  stringResource(Res.string.default_mark),
  show,
  if (growRowHeight) modifier else modifier.centeredWithoutGrowingRow(),
)

@Composable
fun FadingMark(text: String, show: Boolean, modifier: Modifier = Modifier) {
  val motion = GlorianaTheme.motion
  AnimatedVisibility(
    show,
    modifier,
    enter = fadeIn(motion.fade { fast }) + expandHorizontally(motion.spatial.default.spec()),
    exit = fadeOut(motion.fade { fast }) + shrinkHorizontally(motion.spatial.default.spec()),
  ) {
    Mark(text)
  }
}

internal fun Modifier.centeredWithoutGrowingRow(): Modifier = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints)
  layout(placeable.width, 0) {
    placeable.placeRelative(0, Alignment.CenterVertically.align(placeable.height, 0))
  }
}

private fun String.isDefaultName(): Boolean = trim().equals(DEFAULT_NAME, ignoreCase = true)

fun <T> Collection<T>.markedDefaultId(defaultId: Uuid?, id: (T) -> Uuid, name: (T) -> String): Uuid? =
  defaultId?.takeIf { target ->
    firstOrNull { id(it) == target }?.let { defaultItem ->
      !name(defaultItem).isDefaultName() || count { name(it).isDefaultName() } > 1
    } == true
  }
