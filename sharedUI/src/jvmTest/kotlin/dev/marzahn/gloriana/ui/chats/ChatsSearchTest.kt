package dev.marzahn.gloriana.ui.chats

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.room.execSQL
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterSaves
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatTitle
import dev.marzahn.gloriana.logic.chat.ChatTitleCheck
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chats_filter_any_character
import dev.marzahn.gloriana.ui.resources.chats_filter_clear_character
import dev.marzahn.gloriana.ui.resources.chats_search_placeholder
import dev.marzahn.gloriana.ui.resources.destination_chats
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.tapDestination
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ChatsSearchTest {
  private fun Uuid.hexLiteral(): String =
    "X'" + toByteArray().joinToString("") { byte ->
      val value = byte.toInt() and 0xFF
      value.toString(16).padStart(2, '0')
    } + "'"

  private suspend fun seedChats(library: LiveLibrary): SeededChats {
    val characters = library.koin.get<CharacterSaves>()
    val chats = library.koin.get<ChatRepository>()
    val ids = library.koin.get<IdFactory>()
    val database = library.koin.get<GlorianaDatabase>()
    val defaults = chats.newChatDefaults()
    val personaId = checkNotNull(defaults.personaId)
    val presetId = checkNotNull(defaults.presetId)

    val maraId = ids.newId()
    characters.create(maraId, CharacterDraft(fields = CharacterFields(name = "Mara Solberg")))
    val wrenId = ids.newId()
    characters.create(wrenId, CharacterDraft(fields = CharacterFields(name = "Wren Halvorsen")))

    val harbourChat = (chats.start(
      NewChat(
        characterId = maraId,
        personaId = personaId,
        presetId = presetId,
        connectionId = null,
      ),
    ) as StartChatResult.Started).chatId
    chats.rename(harbourChat, (ChatTitle.check("Harbour Watch") as ChatTitleCheck.Valid).title)

    val citadelChat = (chats.start(
      NewChat(
        characterId = wrenId,
        personaId = personaId,
        presetId = presetId,
        connectionId = null,
      ),
    ) as StartChatResult.Started).chatId
    chats.rename(citadelChat, (ChatTitle.check("Citadel Dusk") as ChatTitleCheck.Valid).title)

    val snippetId = ids.newId()
    database.useWriterConnection { conn ->
      conn.execSQL(
        "INSERT INTO snippets (id, chatId, layer, position, text, edited, firstPosition, lastPosition, " +
          "coveredBy, updatedAt) " +
          "VALUES (${snippetId.hexLiteral()}, ${harbourChat.hexLiteral()}, 0, 0, " +
          "'They crossed the fogbound zephyrbridge before sunrise.', 0, 0, 0, NULL, 1000)",
      )
    }
    return SeededChats(harbourChat, citadelChat)
  }

  private suspend fun ComposeUiTest.openChats(library: LiveLibrary) {
    setContent { library.Show { App() } }
    tap(hasContentDescription(getString(Res.string.destination_chats)) and hasClickAction())
    waitFor(hasText("Harbour Watch"))
    waitForIdle()
  }

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitUntilGone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  @Test
  fun searchFindsByTitleCharacterNameAndSummaryTextAndFiltersByCharacter() = runComposeUiTest {
    LiveLibrary.use { library ->
      runBlocking { seedChats(library) }
      openChats(library)

      val searchField = hasSetTextAction() and hasText(getPluralString(Res.plurals.chats_search_placeholder, 2, 2))
      waitFor(searchField)

      onAllNodes(searchField).onFirst().performTextReplacement("Citadel")
      waitUntilGone(hasText("Harbour Watch"))
      onNodeWithText("Citadel Dusk").assertIsDisplayed()
      onNodeWithText("1 of 2 chats").assertIsDisplayed()

      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Solberg")
      waitFor(hasText("Harbour Watch"))
      waitUntilGone(hasText("Citadel Dusk"))
      onNodeWithText("With Mara Solberg").assertIsDisplayed()

      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("zephyrbridge")
      waitFor(hasText("Harbour Watch"))
      waitUntilGone(hasText("Citadel Dusk"))
      waitFor(hasText("Summary:", substring = true))

      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("")
      waitFor(hasText("Citadel Dusk"))

      tap(hasText(getString(Res.string.chats_filter_any_character)) and hasClickAction())
      tap(hasText("Wren Halvorsen") and hasClickAction() and hasAnyAncestor(isDialog()))
      waitUntilGone(hasText("Harbour Watch"))
      onNodeWithText("Citadel Dusk").assertIsDisplayed()
      onNodeWithText("1 of 2 chats with Wren Halvorsen").assertIsDisplayed()

      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("zephyrbridge")
      waitFor(hasText("No chats with Wren Halvorsen match \"zephyrbridge\"."))
      tap(hasText(getString(Res.string.chats_filter_any_character)) and hasClickAction())
      waitFor(hasText("Harbour Watch"))

      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("")
      waitFor(hasText("Citadel Dusk"))

      tap(hasText(getString(Res.string.chats_filter_any_character)) and hasClickAction())
      tap(hasText("Mara Solberg") and hasClickAction() and hasAnyAncestor(isDialog()))
      waitUntilGone(hasText("Citadel Dusk"))
      onNodeWithContentDescription(getString(Res.string.chats_filter_clear_character)).performClick()
      waitFor(hasText("Citadel Dusk"))
    }
  }

  @Test
  fun vanishedFilterCharacterDoesNotBlockSearchingOtherChats() = runComposeUiTest {
    LiveLibrary.use { library ->
      val seeded = runBlocking { seedChats(library) }
      openChats(library)

      tap(hasText(getString(Res.string.chats_filter_any_character)) and hasClickAction())
      tap(hasText("Mara Solberg") and hasClickAction() and hasAnyAncestor(isDialog()))
      waitUntilGone(hasText("Citadel Dusk"))

      runBlocking { library.koin.get<ChatRepository>().delete(seeded.harbourChat) }
      waitFor(hasText(getString(Res.string.chats_filter_any_character)))
      waitFor(hasText("Citadel Dusk"))

      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Citadel")
      waitFor(hasText("1 of 1 chats"))
      onNodeWithText("Citadel Dusk").assertIsDisplayed()
    }
  }

  @Test
  fun onceTheChatsTabWasTappedAgainASearchTypedLaterStillOutlastsAVisitElsewhere() = runComposeUiTest {
    LiveLibrary.use { library ->
      runBlocking { seedChats(library) }
      openChats(library)
      tapDestination(Res.string.destination_chats)
      waitForIdle()

      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Citadel")
      waitUntilGone(hasText("Harbour Watch"))
      tapDestination(Res.string.destination_library)
      waitUntilGone(hasText("Citadel Dusk"))
      tapDestination(Res.string.destination_chats)
      waitFor(hasText("Citadel Dusk"))
      waitForIdle()

      onNode(hasSetTextAction() and hasText("Citadel")).assertIsDisplayed()
      onNodeWithText("Harbour Watch").assertDoesNotExist()
    }
  }

  @Test
  fun theCharacterChipIsExpandedOnlyWhileItsPickerIsOpenWithOrWithoutACharacterPicked() = runComposeUiTest {
    LiveLibrary.use { library ->
      runBlocking { seedChats(library) }
      openChats(library)
      val expanded = hasStateDescription(getString(Res.string.details_expanded))
      val collapsed = hasStateDescription(getString(Res.string.details_collapsed))
      val anyCharacter = hasText(getString(Res.string.chats_filter_any_character))

      tap(anyCharacter and collapsed)
      waitFor(anyCharacter and expanded)
      tap(hasText("Mara Solberg") and hasClickAction() and hasAnyAncestor(isDialog()))

      tap(hasText("Mara Solberg") and collapsed)
      waitFor(hasText("Mara Solberg") and expanded)
      tap(hasText("Mara Solberg") and hasClickAction() and hasAnyAncestor(isDialog()))
      waitFor(hasText("Mara Solberg") and collapsed)
    }
  }

  private data class SeededChats(val harbourChat: Uuid, val citadelChat: Uuid)
}
