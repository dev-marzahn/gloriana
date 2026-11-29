package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

internal actual fun dialogProperties(scrim: Scrim, dismissible: Boolean, edgeToEdge: Boolean): DialogProperties =
  DialogProperties(
    dismissOnBackPress = dismissible,
    dismissOnClickOutside = dismissible,
    usePlatformDefaultWidth = false,
    decorFitsSystemWindows = !edgeToEdge,
  )

@Composable
internal actual fun ApplyDialogScrim(scrim: Scrim) {
  val window = (LocalView.current.parent as DialogWindowProvider).window
  SideEffect { window.setDimAmount(scrim.alpha) }
}

@Composable
internal actual fun EdgeToEdgeDialogBars() {
  val view = LocalView.current
  val window = (view.parent as DialogWindowProvider).window
  val lightBars = !GlorianaTheme.dark
  SideEffect {
    WindowCompat.getInsetsController(window, view).run {
      isAppearanceLightStatusBars = lightBars
      isAppearanceLightNavigationBars = lightBars
    }
  }
}
