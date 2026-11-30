package dev.marzahn.gloriana.android

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.setup_welcome_title
import org.jetbrains.compose.resources.getString
import org.junit.Test

private const val OPENING_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
class AppLaunchTest {
  @Test
  fun withNoChatAndTheSetupNeverEndedItOpensToTheSetupWelcome() = runAndroidComposeUiTest<MainActivity> {
    waitUntilExactlyOneExists(hasText(getString(Res.string.setup_welcome_title)), OPENING_MILLIS)
  }
}
