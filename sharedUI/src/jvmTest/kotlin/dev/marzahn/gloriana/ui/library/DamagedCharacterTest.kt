package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.room.execSQL
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.chats.startedChat
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val PAGE_ERROR = "This Character couldn't be loaded."
private const val TAGS_UNREADABLE = "The tags couldn't be read, so this Character can't be saved yet."
private const val UNREADABLE_AVATAR = "avatarHash = 'not a hash'"
private const val UNREADABLE_KEPT_FIELDS = "keptFields = '{\"tags\": 5}'"
private const val DELETE_THIS_CHARACTER = "Delete this Character"
private const val ADA_NOT_DELETED = "Ada wasn't deleted."

private enum class Opening { Tap, FromPreview }

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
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

  private fun LiveLibrary.damagedCharacter(name: String, damage: String): Uuid =
    runBlocking { importedCharacter(name) }.also { damage(it, damage) }

  private fun LiveLibrary.damage(id: Uuid, damage: String) = runBlocking {
    koin.get<GlorianaDatabase>().useWriterConnection {
      it.execSQL("UPDATE characters SET $damage WHERE id = X'${id.toHexString()}'")
    }
  }

  private fun LiveLibrary.damagedCharacterWithAChat(): Pair<Uuid, Uuid> {
    val chats = koin.get<ChatRepository>()
    val chatId = runBlocking { startedChat() }
    val characterId = runBlocking { checkNotNull(chats.chat(chatId).first()).characterIds.single() }
    damage(characterId, UNREADABLE_AVATAR)
    return characterId to chatId
  }

  private fun ComposeUiTest.openTheDamagedPageConfirmation(library: LiveLibrary) {
    showApp(library, 400.dp)
    waitUntilAtLeastOneExists(hasText("Ada"), WAIT_MILLIS)
    onNodeWithText("Ada").performClick()
    waitUntilAtLeastOneExists(hasContentDescription(DELETE_THIS_CHARACTER), WAIT_MILLIS)
    onNodeWithContentDescription(DELETE_THIS_CHARACTER).performClick()
    waitUntilAtLeastOneExists(hasText("Delete this Character?"), WAIT_MILLIS)
  }

  private fun LiveLibrary.chatCharacters(chatId: Uuid): List<Uuid> =
    runBlocking { checkNotNull(koin.get<ChatRepository>().chat(chatId).first()).characterIds }

  private fun LiveLibrary.isDeleted(characterId: Uuid): Boolean =
    runBlocking { koin.get<CharacterRepository>().storedCharacter(characterId).first() == null }

  @Test
  fun aCharacterThatCantBeReadIsDeletedFromItsPageWithItsChat() = runComposeUiTest {
    LiveLibrary.use { library ->
      val (characterId, chatId) = library.damagedCharacterWithAChat()

      openTheDamagedPageConfirmation(library)
      onNodeWithText("It has 1 chat").assertExists()
      onNodeWithText("Delete the chat too").performClick()
      onNodeWithText("Delete").performClick()
      waitUntilAtLeastOneExists(hasText("The Character was deleted."), WAIT_MILLIS)

      assertTrue(library.isDeleted(characterId))
      assertNull(runBlocking { library.koin.get<ChatRepository>().chat(chatId).first() })
    }
  }

  @Test
  fun aCharacterThatCantBeReadIsDeletedFromItsPageKeepingItsChatByDefault() = runComposeUiTest {
    LiveLibrary.use { library ->
      val (characterId, chatId) = library.damagedCharacterWithAChat()

      openTheDamagedPageConfirmation(library)
      onNodeWithText("Delete").performClick()
      waitUntilAtLeastOneExists(hasText("The Character was deleted."), WAIT_MILLIS)

      assertTrue(library.isDeleted(characterId))
      assertEquals(emptyList(), library.chatCharacters(chatId))
    }
  }

  @Test
  fun chatsThatCantBeCountedAreKeptWhenDeletingFromTheErrorPage() = runComposeUiTest {
    LiveLibrary.use { library ->
      val (characterId, chatId) = library.damagedCharacterWithAChat()
      library.makeUnreadable("chat_characters")

      openTheDamagedPageConfirmation(library)
      library.makeReadableAgain("chat_characters")
      onNodeWithText("Delete the chat too").assertDoesNotExist()
      onNodeWithText("Delete").performClick()
      waitUntilAtLeastOneExists(hasText("The Character was deleted."), WAIT_MILLIS)

      assertTrue(library.isDeleted(characterId))
      assertEquals(emptyList(), library.chatCharacters(chatId))
    }
  }

  @Test
  fun aFailedDeleteFromTheErrorPageSaysSoAndRetryReloadsThePage() = runComposeUiTest {
    LiveLibrary.use { library ->
      val (characterId) = library.damagedCharacterWithAChat()
      library.makeUnreadable("chat_characters")

      openTheDamagedPageConfirmation(library)
      onNodeWithText("Delete").performClick()
      waitUntilAtLeastOneExists(hasText("This Character wasn't deleted.", substring = true), WAIT_MILLIS)
      library.makeReadableAgain("chat_characters")
      onNodeWithText("Retry loading it, or delete it again.", substring = true).assertExists()
      assertFalse(library.isDeleted(characterId))

      onNodeWithText("Retry").performClick()
      waitUntilAtLeastOneExists(hasText(PAGE_ERROR, substring = true), WAIT_MILLIS)
      onNodeWithText("This Character wasn't deleted.", substring = true).assertDoesNotExist()
    }
  }

  @Test
  fun aPanelRetryOnAShownPageKeepsItsFailedDeleteNote() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.damagedCharacter("Ada", UNREADABLE_KEPT_FIELDS)
      library.makeUnreadable("chat_characters")
      showApp(library, 1400.dp)
      waitUntilAtLeastOneExists(hasText("Ada"), WAIT_MILLIS)
      onNodeWithText("Ada").performClick()
      waitUntilAtLeastOneExists(hasText(TAGS_UNREADABLE, substring = true), WAIT_MILLIS)

      onNodeWithContentDescription("More").performClick()
      onNodeWithText("Delete").performClick()
      waitUntilAtLeastOneExists(hasText("Delete Ada?"), WAIT_MILLIS)
      onNodeWithText("Delete").performClick()
      waitUntilAtLeastOneExists(hasText(ADA_NOT_DELETED, substring = true), WAIT_MILLIS)
      library.makeReadableAgain("chat_characters")

      val noteAboveThePanelsThenTagsNote = onAllNodes(hasText("Retry"))
      noteAboveThePanelsThenTagsNote.assertCountEquals(2)
      noteAboveThePanelsThenTagsNote.onLast()
        .performScrollTo()
        .performClick()
      waitForIdle()
      waitUntilAtLeastOneExists(hasText(TAGS_UNREADABLE, substring = true), WAIT_MILLIS)
      onNodeWithText(ADA_NOT_DELETED, substring = true).assertExists()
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
      waitUntilAtLeastOneExists(hasText(TAGS_UNREADABLE, substring = true), WAIT_MILLIS)
      onNodeWithText("Retry").performClick()

      waitUntilAtLeastOneExists(hasText(TAGS_UNREADABLE, substring = true), WAIT_MILLIS)
      onNodeWithContentDescription("Identity, sent to the model").assertExists()
      onNodeWithContentDescription("Card details, only you see this").assertExists()
    }
  }
}
