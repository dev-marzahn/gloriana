package dev.marzahn.gloriana.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.settings.StartTab
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.load_images_row
import dev.marzahn.gloriana.ui.resources.model_settings_row
import dev.marzahn.gloriana.ui.resources.passphrase_row
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.NoKeychain
import dev.marzahn.gloriana.ui.testing.awaitText
import dev.marzahn.gloriana.ui.testing.tapDestination
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val Phone = 360.dp
private val Tall = 2000.dp
private val WideEnoughForOneLine = 2400.dp
private const val LARGEST_FONT_SCALE = 2f
private const val WAIT_MILLIS = 10_000L
private const val ON_A_PHONE = "phone"
private const val ON_ONE_LINE = "one line"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SettingsSubtitlesTest {
  private val subtitles = listOf(
    Res.string.model_settings_row,
    Res.string.passphrase_row,
    Res.string.load_images_row,
  ).map { text(it) }

  @Test
  fun everySubtitleShowsInFullOnAPhone() = subtitlesShowInFull(fontScale = 1f)

  @Test
  fun everySubtitleShowsInFullOnAPhoneAtTheLargestFontScale() = subtitlesShowInFull(LARGEST_FONT_SCALE)

  @Test
  fun theStartTabRowOnAPhoneIsTallerThanOnOneLineAtTheLargestFontScale() =
    runSkikoComposeUiTest(Size(WideEnoughForOneLine.value, Tall.value), Density(1f, LARGEST_FONT_SCALE)) {
      setContent {
        GlorianaTheme(WidthClass.of(Phone)) {
          Column {
            StartTabRowAt(Phone, ON_A_PHONE)
            StartTabRowAt(WideEnoughForOneLine, ON_ONE_LINE)
          }
        }
      }

      assertTrue(heightOf(ON_A_PHONE) > heightOf(ON_ONE_LINE), "the phone's Start tab row grows past one line")
    }

  @Composable
  private fun StartTabRowAt(width: Dp, tag: String) {
    StartTabRow(StartTab.LastTabUsed, ListDensity.Screen, onOpen = {}, Modifier.requiredWidth(width).testTag(tag))
  }

  private fun ComposeUiTest.heightOf(tag: String): Dp =
    onNodeWithTag(tag).getUnclippedBoundsInRoot().let { it.bottom - it.top }

  private fun subtitlesShowInFull(fontScale: Float) = LiveLibrary.use(NoKeychain) { library ->
    library.protectWithPassphrase("correct horse")
    runSkikoComposeUiTest(Size(Phone.value, Tall.value), Density(1f, fontScale)) {
      setContent { library.Show { App() } }
      openSettings()
      subtitles.forEach { subtitle ->
        onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(subtitle))
        awaitText(subtitle)
        assertFalse(layoutOf(subtitle).hasVisualOverflow, "\"$subtitle\" is cut off at font scale $fontScale")
      }
    }
  }

  private fun ComposeUiTest.openSettings() {
    tapDestination(Res.string.destination_settings)
    waitUntil(timeoutMillis = WAIT_MILLIS) {
      onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun ComposeUiTest.layoutOf(shown: String): TextLayoutResult {
    val layouts = mutableListOf<TextLayoutResult>()
    val node = onAllNodes(hasText(shown), useUnmergedTree = true).onFirst().fetchSemanticsNode()
    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
    return layouts.single()
  }
}
