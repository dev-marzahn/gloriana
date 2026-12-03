package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.library_kind_characters
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import org.jetbrains.compose.resources.getString
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals

private val PhoneWidth = 411.dp
private val PhoneHeight = 800.dp
private const val WAIT_MILLIS = 10_000L
private const val PHONE = "phone"

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
class LibraryKindPickerTest {
  @Test
  fun theKindPickerEndsOnThePhoneGutterAsItStartsOnIt() = runComposeUiTest {
    LiveLibrary.use { library ->
      setContent {
        library.Show {
          Box(Modifier.size(PhoneWidth, PhoneHeight).testTag(PHONE)) {
            GlorianaApp(
              koinEntryProvider(),
              escapeKey = EscapeKey(),
              navigator = rememberShellNavigator(Destination.Library),
            )
          }
        }
      }
      val characters = getString(Res.string.library_kind_characters)
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasText(characters)).fetchSemanticsNodes().isNotEmpty() }

      val kindPicker = SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and
        hasAnyDescendant(hasText(characters))
      val track = onNode(kindPicker).getBoundsInRoot()
      val screen = onNodeWithTag(PHONE).getBoundsInRoot()
      assertEquals(track.left - screen.left, screen.right - track.right)
    }
  }
}
