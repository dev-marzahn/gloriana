package dev.marzahn.gloriana.android

import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain

private const val SHEET_FIELD = "sheet-field"

class SheetBackWithKeyboardTest {
  private var open by mutableStateOf(false)
  private var imeVisible by mutableStateOf(false)
  private val host = ReplaceAppContent { SheetWithFieldContent() }
  private val compose = createAndroidComposeRule<MainActivity>()

  @get:Rule
  val rules: RuleChain = RuleChain.outerRule(ShowSoftKeyboard()).around(host).around(compose)

  @Test
  fun firstBackClosesOnlyTheKeyboardAndSecondBackClosesTheSheet() {
    compose.waitUntil(TIMEOUT_MILLIS) { compose.activity.hasWindowFocus() }
    compose.runOnIdle { open = true }
    compose.waitUntil(TIMEOUT_MILLIS) { imeVisible }
    compose.onNodeWithTag(SHEET_FIELD).assertIsDisplayed().assertIsFocused()

    pressBack()
    compose.waitUntil(TIMEOUT_MILLIS) { !imeVisible || !open }
    compose.waitForIdle()

    assertTrue("First Back with keyboard up must keep the sheet open", open)
    compose.onNodeWithTag(SHEET_FIELD).assertIsDisplayed().assertIsNotFocused()

    pressBack()
    compose.waitUntil(TIMEOUT_MILLIS) { !open }
    compose.waitForIdle()

    assertFalse("Second Back with keyboard closed must close the sheet", open)
    compose.onNodeWithTag(SHEET_FIELD).assertDoesNotExist()
  }

  @OptIn(ExperimentalLayoutApi::class)
  @Composable
  private fun SheetWithFieldContent() {
    GlorianaTheme(WidthClass.of(400.dp)) {
      if (open) {
        var text by remember { mutableStateOf("") }
        val focusRequester = remember { FocusRequester() }
        GlorianaSheet(onDismiss = { open = false }) {
          val sheetImeVisible = WindowInsets.isImeVisible
          val keyboard = LocalSoftwareKeyboardController.current
          SideEffect { imeVisible = sheetImeVisible }
          LaunchedEffect(Unit) {
            focusRequester.requestFocus()
            keyboard?.show()
          }
          GlorianaTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).testTag(SHEET_FIELD),
          )
        }
      }
    }
  }

  private fun pressBack() = InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
}

private class ShowSoftKeyboard : ExternalResource() {
  private var previous: String? = null

  override fun before() {
    InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    previous = runShell("settings get secure show_ime_with_hard_keyboard").trim()
    runShell("settings put secure show_ime_with_hard_keyboard 1")
  }

  override fun after() {
    val prior = previous
    if (prior.isNullOrEmpty() || prior == "null") {
      runShell("settings delete secure show_ime_with_hard_keyboard")
    } else {
      runShell("settings put secure show_ime_with_hard_keyboard $prior")
    }
  }

  private fun runShell(command: String): String {
    val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
    return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
  }
}
