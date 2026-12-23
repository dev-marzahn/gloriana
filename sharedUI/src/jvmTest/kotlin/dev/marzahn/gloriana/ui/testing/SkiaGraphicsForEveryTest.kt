package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import org.junit.platform.launcher.LauncherSession
import org.junit.platform.launcher.LauncherSessionListener

class SkiaGraphicsForEveryTest : LauncherSessionListener {
  @OptIn(InternalComposeUiApi::class)
  override fun launcherSessionOpened(session: LauncherSession) = registerSkikoComposeImplementation()
}
