package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.room.execSQL
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.runBlocking
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val PAGE_ERROR = "This Character couldn't be loaded."
private const val TAGS_UNREADABLE = "The tags couldn't be read."
private const val UNREADABLE_AVATAR = "avatarHash = 'not a hash'"
private const val UNREADABLE_KEPT_FIELDS = "keptFields = '{\"tags\": 5}'"

private enum class Opening { Tap, FromPreview }

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
class DamagedCharacterTest {
  private fun ComposeUiTest.showApp(library: LiveLibrary, width: Dp): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        Box(Modifier.size(width, 800.dp)) {
          GlorianaApp(koinEntryProvider(), escapeKey = EscapeKey(), navigator = navigator, messages = koinInject())
        }
      }
    }
    waitForIdle()
    return navigator
  }

  private fun LiveLibrary.damagedCharacter(name: String, damage: String): Uuid = runBlocking {
    importedCharacter(name).also { id ->
      koin.get<GlorianaDatabase>().useWriterConnection {
        it.execSQL("UPDATE characters SET $damage WHERE id = X'${id.toHexString()}'")
      }
    }
  }

  private fun ComposeUiTest.aDamagedCharacterOpensFromTheListAndShows(
    width: Dp,
    damage: String,
    shown: String,
    opening: Opening = Opening.Tap,
  ) = LiveLibrary.use { library ->
    val id = library.damagedCharacter("Ada", damage)
    val navigator = showApp(library, width)

    waitUntilAtLeastOneExists(hasText("Ada"), WAIT_MILLIS)
    onNodeWithText("Ada").performClick()
    if (opening == Opening.FromPreview) {
      waitUntilAtLeastOneExists(hasText("Open"), WAIT_MILLIS)
      onNodeWithText("Open").performClick()
    }
    waitUntilAtLeastOneExists(hasText(shown, substring = true), WAIT_MILLIS)

    assertEquals(CharacterRoute(id), navigator.stack(Destination.Library).last())
  }

  @Test
  fun aCharacterThatCantBeReadOpensFromThePhoneListAndSaysItCouldntLoad() = runComposeUiTest {
    aDamagedCharacterOpensFromTheListAndShows(400.dp, UNREADABLE_AVATAR, PAGE_ERROR)
  }

  @Test
  fun aCharacterThatCantBeReadOpensInTheWorkbenchAndSaysItCouldntLoad() = runComposeUiTest {
    aDamagedCharacterOpensFromTheListAndShows(1400.dp, UNREADABLE_AVATAR, PAGE_ERROR)
  }

  @Test
  fun damagedCardFieldsShowThePreviewOnThePhoneThenThePageWithTheTagsNote() = runComposeUiTest {
    aDamagedCharacterOpensFromTheListAndShows(400.dp, UNREADABLE_KEPT_FIELDS, TAGS_UNREADABLE, Opening.FromPreview)
  }

  @Test
  fun damagedCardFieldsShowTheRestOfThePageInTheWorkbenchWithTheTagsNote() = runComposeUiTest {
    aDamagedCharacterOpensFromTheListAndShows(1400.dp, UNREADABLE_KEPT_FIELDS, TAGS_UNREADABLE)
  }

  @Test
  fun damagedCardFieldsRetryAndStillShowTheRestOfThePage() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.damagedCharacter("Ada", UNREADABLE_KEPT_FIELDS)
      showApp(library, 1400.dp)

      waitUntilAtLeastOneExists(hasText("Ada"), WAIT_MILLIS)
      onNodeWithText("Ada").performClick()
      waitUntilAtLeastOneExists(hasText(TAGS_UNREADABLE), WAIT_MILLIS)
      onNodeWithText("Retry").performClick()

      waitUntilAtLeastOneExists(hasText(TAGS_UNREADABLE), WAIT_MILLIS)
      onNodeWithText("Sent to the model").assertExists()
    }
  }
}
