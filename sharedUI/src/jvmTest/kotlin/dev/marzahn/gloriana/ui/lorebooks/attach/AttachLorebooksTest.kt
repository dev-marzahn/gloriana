package dev.marzahn.gloriana.ui.lorebooks.attach

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.lorebook.AttachResult
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.CardPick
import dev.marzahn.gloriana.logic.lorebook.CardPickChange
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookLinks
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.characters.openCharacter
import dev.marzahn.gloriana.ui.characters.saveButton
import dev.marzahn.gloriana.ui.characters.showApp
import dev.marzahn.gloriana.ui.characters.tapOnPage
import dev.marzahn.gloriana.ui.characters.tile
import dev.marzahn.gloriana.ui.characters.waitFor
import dev.marzahn.gloriana.ui.characters.waitForNo
import dev.marzahn.gloriana.ui.chats.ChatRoute
import dev.marzahn.gloriana.ui.chats.startedChat
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.attach_a_lorebook
import dev.marzahn.gloriana.ui.resources.attach_detach
import dev.marzahn.gloriana.ui.resources.card_lorebook_none
import dev.marzahn.gloriana.ui.resources.chat_lorebook_not_attached
import dev.marzahn.gloriana.ui.resources.chat_lorebook_not_detached
import dev.marzahn.gloriana.ui.resources.chat_lorebooks
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.library_kind_personas
import dev.marzahn.gloriana.ui.resources.picker_back
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.tap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
class AttachLorebooksTest {
  private fun LiveLibrary.createdLorebook(name: String): Uuid = runBlocking {
    val id = Uuid.random()
    val created = koin.get<LorebookRepository>().create(
      Lorebook(id, name, global = false, entries = emptyList()),
      folderId = null,
    )
    assertEquals(LorebookSaveResult.Saved(id), created)
    id
  }

  private fun LiveLibrary.attached(lorebookId: Uuid, target: AttachTarget) = runBlocking {
    assertEquals(AttachResult.Attached, koin.get<LorebookRepository>().attach(lorebookId, target))
  }

  private fun LiveLibrary.attachedTo(target: AttachTarget): Set<Uuid> =
    runBlocking { koin.get<LorebookRepository>().attachedTo(target).first().mapTo(HashSet()) { it.id } }

  private fun LiveLibrary.cardPick(character: AttachTarget.Character): CardPick =
    runBlocking { koin.get<LorebookLinks>().ofCharacter(character.id).first().card.pick }

  private fun ComposeUiTest.waitForAttached(
    library: LiveLibrary,
    target: AttachTarget,
    reached: (Set<Uuid>) -> Boolean,
  ) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { reached(library.attachedTo(target)) }
  }

  private suspend fun ComposeUiTest.attachFromPicker(name: String) {
    tapOnPage(hasText(getString(Res.string.attach_a_lorebook)) and hasClickAction())
    tap(pickerRow(name))
  }

  private fun pickerRow(name: String) = hasText(name) and hasClickAction() and !isTextField()

  private fun isTextField() = SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)

  private suspend fun detachButton(name: String): SemanticsMatcher =
    hasContentDescription(getString(Res.string.attach_detach, name)) and hasClickAction()

  private suspend fun ComposeUiTest.pickForCard(shown: String, picked: String) {
    val field = hasText(shown) and isTextField() and isEnabled()
    waitFor(field)
    onNode(field).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    tap(pickerRow(picked))
  }

  private fun LiveLibrary.importedAda(): AttachTarget.Character =
    AttachTarget.Character(runBlocking { importedCharacter("Ada") })

  private suspend fun ComposeUiTest.openPersona(library: LiveLibrary, name: String) {
    showApp(library)
    tap(hasText(getString(Res.string.library_kind_personas)) and hasClickAction())
    tap(tile(name))
    waitFor(saveButton())
  }

  private suspend fun ComposeUiTest.openChatLorebooks(library: LiveLibrary, chatId: Uuid) {
    lateinit var navigator: ShellNavigator
    setContent {
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        Box(Modifier.size(1000.dp, 760.dp)) {
          GlorianaApp(koinEntryProvider(), navigator, EscapeKey(), messages = koinInject())
        }
      }
    }
    waitForIdle()
    runOnIdle {
      navigator.select(Destination.Chats)
      navigator.push(ChatRoute(chatId), Destination.Chats)
    }
    tap(hasContentDescription(getString(Res.string.chat_settings)) and hasClickAction())
    tap(hasText(getString(Res.string.chat_lorebooks)) and hasClickAction())
    waitFor(hasText(getString(Res.string.attach_a_lorebook)) and hasClickAction())
  }

  @Test
  fun aLorebookAttachedOnACharactersPageIsSavedWithIt() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedAda()
      val harbor = library.createdLorebook("Harbor town")
      openCharacter(library, "Ada")

      attachFromPicker("Harbor town")
      waitFor(detachButton("Harbor town"))
      assertEquals(emptySet(), library.attachedTo(ada))
      tapOnPage(saveButton())

      waitForAttached(library, ada) { harbor in it }
    }
  }

  @Test
  fun aLorebookDetachedOnACharactersPageIsGoneOnceSaved() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedAda()
      val harbor = library.createdLorebook("Harbor town")
      library.attached(harbor, ada)
      openCharacter(library, "Ada")

      tapOnPage(detachButton("Harbor town"))
      tapOnPage(saveButton())

      waitForAttached(library, ada) { harbor !in it }
    }
  }

  @Test
  fun theCardsLorebookPickedOnACharactersPageAndThenNoneAreEachSaved() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedAda()
      val harbor = library.createdLorebook("Harbor town")
      library.attached(harbor, ada)
      openCharacter(library, "Ada")
      val none = getString(Res.string.card_lorebook_none)

      pickForCard(shown = none, picked = "Harbor town")
      tapOnPage(saveButton())
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.cardPick(ada) == CardPickChange.Picked(harbor) }

      pickForCard(shown = "Harbor town", picked = none)
      tapOnPage(saveButton())
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.cardPick(ada) == CardPickChange.None }
      assertEquals(setOf(harbor), library.attachedTo(ada))
    }
  }

  @Test
  fun aLorebookAttachedOnAPersonasPageIsSavedWithIt() = runComposeUiTest {
    LiveLibrary.use { library ->
      val wren = AttachTarget.Persona(library.createdPersona("Wren").id)
      val harbor = library.createdLorebook("Harbor town")
      openPersona(library, "Wren")

      attachFromPicker("Harbor town")
      waitFor(detachButton("Harbor town"))
      tapOnPage(saveButton())

      waitForAttached(library, wren) { harbor in it }
    }
  }

  @Test
  fun aLorebookDetachedOnAPersonasPageIsGoneOnceSaved() = runComposeUiTest {
    LiveLibrary.use { library ->
      val wren = AttachTarget.Persona(library.createdPersona("Wren").id)
      val harbor = library.createdLorebook("Harbor town")
      library.attached(harbor, wren)
      openPersona(library, "Wren")

      tapOnPage(detachButton("Harbor town"))
      tapOnPage(saveButton())

      waitForAttached(library, wren) { harbor !in it }
    }
  }

  @Test
  fun aLorebookAttachedInAChatsPanelIsSavedAtOnce() = runComposeUiTest {
    LiveLibrary.use { library ->
      val chatId = runBlocking { library.startedChat() }
      val chat = AttachTarget.Chat(chatId)
      val harbor = library.createdLorebook("Harbor town")
      openChatLorebooks(library, chatId)

      attachFromPicker("Harbor town")

      waitForAttached(library, chat) { harbor in it }
      waitFor(detachButton("Harbor town"))
    }
  }

  @Test
  fun aLorebookDetachedInAChatsPanelIsGoneAtOnce() = runComposeUiTest {
    LiveLibrary.use { library ->
      val chatId = runBlocking { library.startedChat() }
      val chat = AttachTarget.Chat(chatId)
      val harbor = library.createdLorebook("Harbor town")
      library.attached(harbor, chat)
      openChatLorebooks(library, chatId)

      tapOnPage(detachButton("Harbor town"))

      waitForAttached(library, chat) { harbor !in it }
    }
  }

  @Test
  fun aFailedAttachInAChatsPanelSaysSoUntilThePanelLeavesItsLorebooks() = runComposeUiTest {
    LiveLibrary.use { library ->
      val chatId = runBlocking { library.startedChat() }
      library.createdLorebook("Harbor town")
      library.refuseChangesTo("lorebook_attachments")
      openChatLorebooks(library, chatId)

      attachFromPicker("Harbor town")

      val notAttached = hasText(getString(Res.string.chat_lorebook_not_attached, "Harbor town"), substring = true)
      waitFor(notAttached)
      assertEquals(emptySet(), library.attachedTo(AttachTarget.Chat(chatId)))
      leaveAndReopenLorebooks()
      waitForNo(notAttached)
    }
  }

  @Test
  fun aFailedDetachInAChatsPanelSaysSoAndKeepsTheLorebook() = runComposeUiTest {
    LiveLibrary.use { library ->
      val chatId = runBlocking { library.startedChat() }
      val chat = AttachTarget.Chat(chatId)
      val harbor = library.createdLorebook("Harbor town")
      library.attached(harbor, chat)
      library.refuseChangesTo("tombstones")
      openChatLorebooks(library, chatId)

      tapOnPage(detachButton("Harbor town"))

      waitFor(hasText(getString(Res.string.chat_lorebook_not_detached, "Harbor town"), substring = true))
      assertEquals(setOf(harbor), library.attachedTo(chat))
      waitFor(detachButton("Harbor town"))
    }
  }

  @Test
  fun eachCharactersLorebooksInAChatAreListedUnderThatCharactersName() = runBlocking {
    LiveLibrary.use { library ->
      val chat = checkNotNull(library.koin.get<ChatRepository>().chat(library.startedChat()).first())
      val ada = chat.characterIds.single()
      val cy = library.importedCharacter("Cy")
      library.attached(library.createdLorebook("Harbor town"), AttachTarget.Character(ada))
      library.attached(library.createdLorebook("Tides"), AttachTarget.Character(cy))

      val listed = library.koin.get<ChatLorebookSource>().of(chat.copy(characterIds = listOf(ada, cy))).first()

      assertEquals(
        listOf("Ada" to listOf("Harbor town"), "Cy" to listOf("Tides")),
        listed.fromCharacters.map { group -> group.characterName to group.lorebooks.map { it.name } },
      )
    }
  }

  private suspend fun ComposeUiTest.leaveAndReopenLorebooks() {
    tap(hasContentDescription(getString(Res.string.picker_back)) and hasClickAction())
    tap(hasText(getString(Res.string.chat_lorebooks)) and hasClickAction())
    waitFor(hasText(getString(Res.string.attach_a_lorebook)) and hasClickAction())
  }
}
