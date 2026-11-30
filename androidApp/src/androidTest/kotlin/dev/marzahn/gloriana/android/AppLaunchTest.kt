package dev.marzahn.gloriana.android

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.setup_welcome_title
import org.jetbrains.compose.resources.getString
import org.junit.Test

private const val OPENING_MILLIS = 20_000L

@OptIn(ExperimentalTestApi::class)
class AppLaunchTest {
  @Test
  fun aFreshInstallOpensToTheFirstSetupWelcome() = runAndroidComposeUiTest<MainActivity> {
    val welcome = getString(Res.string.setup_welcome_title)
    waitUntil(timeoutMillis = OPENING_MILLIS) {
      onAllNodesWithText(welcome, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
  }
}
