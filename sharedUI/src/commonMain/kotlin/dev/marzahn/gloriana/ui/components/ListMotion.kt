package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

@Composable
fun Modifier.listMotion(scope: LazyItemScope): Modifier {
  val motion = GlorianaTheme.motion
  return with(scope) {
    animateItem(
      fadeInSpec = motion.fade { default },
      placementSpec = motion.spatial.default.spec(),
      fadeOutSpec = motion.fade { default },
    )
  }
}

@Composable
fun Modifier.gridMotion(scope: LazyGridItemScope, fadesOut: Boolean = true): Modifier {
  val motion = GlorianaTheme.motion
  return with(scope) {
    animateItem(
      fadeInSpec = motion.fade { default },
      placementSpec = motion.spatial.default.spec(),
      fadeOutSpec = if (fadesOut) motion.fade { default } else null,
    )
  }
}
