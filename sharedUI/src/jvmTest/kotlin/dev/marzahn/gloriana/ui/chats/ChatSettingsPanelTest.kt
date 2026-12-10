package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.ui.lorebooks.attach.CharacterLorebookGroup
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.testing.opensCharacterPage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_character_deleted
import dev.marzahn.gloriana.ui.resources.chat_lorebooks
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.chat_settings_not_set
import dev.marzahn.gloriana.ui.resources.chat_settings_this_chat
import dev.marzahn.gloriana.ui.resources.close
import dev.marzahn.gloriana.ui.resources.context_logs
import dev.marzahn.gloriana.ui.resources.edit_item
import dev.marzahn.gloriana.ui.resources.export_chat
import dev.marzahn.gloriana.ui.resources.rename_chat
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class ChatSettingsPanelTest {
  private val characterId = Uuid.random()
  private val panelWidth = 360.dp

  private fun page(speaker: ChatSpeaker) = ChatPage(
    chat = Chat(Uuid.random(), "Tea with Ada", listOf(characterId), Uuid.random(), Uuid.random(), null),
    speaker = speaker,
    connection = null,
    messages = emptyList(),
    choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
    writing = false,
    backgroundRefused = false,
    logs = KeptLogs.Known(emptySet()),
    impersonation = null,
    lorebooks = ChatLorebooks.None,
    summary = ChatSummaryUi.Empty,
  )

  private class Recorded {
    var renames = 0
    var contextLogsOpened = 0
    val opened = mutableListOf<Uuid>()
    val shown = mutableListOf<PanelSubpage?>()
    val openedItems = mutableListOf<Pair<PickerKind, Uuid>>()
    val openedLorebooks = mutableListOf<Uuid>()
    val detachedLorebooks = mutableListOf<Uuid>()
  }

  private fun ComposeUiTest.show(
    page: ChatPage,
    recorded: Recorded = Recorded(),
    subpage: PanelSubpage? = null,
    regexSlot: ChatRegexPanelSlot = ChatRegexPanelSlot.None,
  ) {
    val actions = testPanelActions(
      onShow = { recorded.shown += it },
      onDetachLorebook = { recorded.detachedLorebooks += it },
      onRename = { recorded.renames++ },
      onOpenContextLogs = { recorded.contextLogsOpened++ },
      onOpenCharacter = { recorded.opened += it },
      onOpenItem = { kind, id -> recorded.openedItems += kind to id },
      onOpenLorebook = { recorded.openedLorebooks += it },
    )
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Column(Modifier.size(panelWidth, 800.dp)) {
          ChatSettingsPanel(page, subpage, rememberChatTimes(), actions, regexSlot = regexSlot)
        }
      }
    }
  }

  private fun text(resource: StringResource, vararg args: Any) = runBlocking { getString(resource, *args) }

  private fun ComposeUiTest.assertNoTitleAndNoClose() {
    onNodeWithText(text(Res.string.chat_settings)).assertDoesNotExist()
    onAllNodes(hasContentDescription(text(Res.string.close), substring = true, ignoreCase = true)).assertCountEquals(0)
  }

  @Test
  fun `the panel of a living chat has no title and no close button`() = runComposeUiTest {
    show(page(ChatSpeaker.Of(characterId, "Ada", null)))
    assertNoTitleAndNoClose()
  }

  @Test
  fun `the panel of a kept chat has no title and no close button`() = runComposeUiTest {
    show(page(ChatSpeaker.Deleted))
    assertNoTitleAndNoClose()
  }

  private fun openCharacter() = opensCharacterPage("Ada")

  private fun ComposeUiTest.assertHeadingOverTheTopGap() {
    val heading = onNode(isHeading() and hasContentDescription(text(Res.string.chat_settings)))
      .getUnclippedBoundsInRoot()
    assertEquals(0.dp, heading.top, "the heading's top")
    assertEquals(16.dp, heading.bottom, "the heading's bottom")
    assertEquals(16.dp, heading.left, "the heading's start")
  }

  @Test
  fun `a living chat's panel starts with a screen-reader heading over the 16 dp above the first block`() =
    runComposeUiTest {
      show(page(ChatSpeaker.Of(characterId, "Ada", null)))
      assertHeadingOverTheTopGap()
    }

  @Test
  fun `the panel of a kept chat starts with the same screen-reader heading`() = runComposeUiTest {
    show(page(ChatSpeaker.Deleted))
    assertHeadingOverTheTopGap()
  }

  @Test
  fun `the Character block starts 16 dp below the top, on the panel's 16 dp gutters`() = runComposeUiTest {
    show(page(ChatSpeaker.Of(characterId, "Ada", null)))
    val block = onNode(openCharacter()).getUnclippedBoundsInRoot()
    assertEquals(16.dp, block.top, "the block's top")
    assertEquals(16.dp, block.left, "the block's start")
    assertEquals(panelWidth - 16.dp, block.right, "the block's end")
  }

  @Test
  fun `the rows below the Character block keep the panel's 16 dp gutters`() = runComposeUiTest {
    show(page(ChatSpeaker.Of(characterId, "Ada", null)))
    val export = onNode(hasText(text(Res.string.export_chat)) and hasClickAction()).getUnclippedBoundsInRoot()
    assertEquals(16.dp, export.left, "the group's start")
    assertEquals(panelWidth - 16.dp, export.right, "the group's end")
  }

  @Test
  fun `the avatar and name are one button, read with the Started line, that opens the chat's Character`() =
    runComposeUiTest {
      val recorded = Recorded()
      show(page(ChatSpeaker.Of(characterId, "Ada", null)), recorded)
      onNode(openCharacter() and hasContentDescription("0 messages", substring = true)).performClick()
      assertEquals(listOf(characterId), recorded.opened)
      onNodeWithText("Character page").assertDoesNotExist()
    }

  @Test
  fun `a deleted Character shows the chat's title, opens nothing and has no This chat group`() = runComposeUiTest {
    show(page(ChatSpeaker.Deleted))
    onNode(hasText("Tea with Ada") and !hasText(text(Res.string.rename_chat))).assertHasNoClickAction()
    onNodeWithText(text(Res.string.chat_character_deleted)).assertExists()
    onAllNodes(openCharacter()).assertCountEquals(0)
    onNodeWithText(text(Res.string.chat_settings_this_chat)).assertDoesNotExist()
    onNode(hasText(text(Res.string.rename_chat)) and hasClickAction()).assertExists()
  }

  @Test
  fun `Rename chat leads the Chat group with the title as its value and opens its prompt while a reply runs`() =
    runComposeUiTest {
      val recorded = Recorded()
      show(page(ChatSpeaker.Of(characterId, "Ada", null)).copy(writing = true), recorded)
      val rename = onNode(hasText(text(Res.string.rename_chat)) and hasText("Tea with Ada") and hasClickAction())
      val export = onNode(hasText(text(Res.string.export_chat)) and hasClickAction())
      val above = rename.getUnclippedBoundsInRoot().bottom <= export.getUnclippedBoundsInRoot().top
      assertTrue(above, "Rename sits above Export")
      rename.assertIsEnabled().performClick()
      export.assertIsNotEnabled()
      assertEquals(1, recorded.renames)
    }

  @Test
  fun `Context logs sits between Rename and Export, shows how many are kept and opens them while a reply runs`() =
    runComposeUiTest {
      val recorded = Recorded()
      val threeLogs = KeptLogs.Known(List(3) { Uuid.random() }.toSet())
      show(page(ChatSpeaker.Of(characterId, "Ada", null)).copy(writing = true, logs = threeLogs), recorded)
      val rename = onNode(hasText(text(Res.string.rename_chat)) and hasClickAction())
      val logs = onNode(hasText(text(Res.string.context_logs)) and hasText("3 logs") and hasClickAction())
      val export = onNode(hasText(text(Res.string.export_chat)) and hasClickAction())
      assertTrue(rename.getUnclippedBoundsInRoot().bottom <= logs.getUnclippedBoundsInRoot().top, "below Rename")
      assertTrue(logs.getUnclippedBoundsInRoot().bottom <= export.getUnclippedBoundsInRoot().top, "above Export")
      logs.assertIsEnabled().performClick()
      assertEquals(1, recorded.contextLogsOpened)
    }

  @Test
  fun `a pencil shows on picked persona, preset and connection rows and opens the item without opening the picker`() =
    runComposeUiTest {
      val personaId = Uuid.random()
      val presetId = Uuid.random()
      val connectionId = Uuid.random()
      val choices = ChoiceLists(
        personas = listOf(PickerItem(personaId, "Wren", line = null, isDefault = true)),
        presets = listOf(PickerItem(presetId, "Storyteller", line = null, isDefault = true)),
        connections = listOf(PickerItem(connectionId, "Home box", line = null, isDefault = true)),
      )
      val base = page(ChatSpeaker.Of(characterId, "Ada", null))
      val chat = base.chat.copy(personaId = personaId, presetId = presetId, connectionId = connectionId)
      val recorded = Recorded()
      show(base.copy(chat = chat, choices = choices, writing = true), recorded)

      val expected = listOf(
        Triple(PickerKind.Persona, personaId, "Wren"),
        Triple(PickerKind.Connection, connectionId, "Home box"),
        Triple(PickerKind.Preset, presetId, "Storyteller"),
      )
      expected.forEach { (kind, id, name) ->
        onNode(hasContentDescription(text(Res.string.edit_item, name)) and hasClickAction())
          .assertIsEnabled()
          .performClick()
        assertEquals(listOf(kind to id), recorded.openedItems.takeLast(1))
      }
      assertTrue(recorded.shown.isEmpty(), "clicking a pencil does not open a picker")

      onNode(hasText(text(PickerKind.Persona.title)) and hasClickAction()).performClick()
      assertEquals(listOf<PanelSubpage?>(PanelSubpage.Picking(PickerKind.Persona)), recorded.shown)
      assertEquals(expected.size, recorded.openedItems.size)
      onAllNodes(hasContentDescription(text(Res.string.edit_item, text(Res.string.chat_lorebooks))))
        .assertCountEquals(0)
    }

  @Test
  fun `unset persona, preset or connection rows show no pencil`() = runComposeUiTest {
    val personaId = Uuid.random()
    val choices = ChoiceLists(
      personas = listOf(PickerItem(personaId, "Wren", line = null, isDefault = true)),
      presets = emptyList(),
      connections = emptyList(),
    )
    val base = page(ChatSpeaker.Of(characterId, "Ada", null))
    val chat = base.chat.copy(personaId = personaId, connectionId = null)
    show(base.copy(chat = chat, choices = choices))

    onNode(hasContentDescription(text(Res.string.edit_item, "Wren")) and hasClickAction()).assertExists()
    onAllNodes(hasContentDescription(text(Res.string.edit_item, text(Res.string.chat_settings_not_set))))
      .assertCountEquals(0)
    onAllNodes(hasContentDescription("Edit ", substring = true) and hasClickAction()).assertCountEquals(1)
  }

  @Test
  fun `every attached lorebook row in every group has a pencil that opens that lorebook`() = runComposeUiTest {
    val chatBook = LorebookItem(Uuid.random(), "Tavern", global = false, entryCount = 2)
    val charBook = LorebookItem(Uuid.random(), "Ada's Past", global = false, entryCount = 3)
    val personaBook = LorebookItem(Uuid.random(), "Wren's Gear", global = false, entryCount = 1)
    val globalBook = LorebookItem(Uuid.random(), "World Rules", global = true, entryCount = 5)
    val lorebooks = ChatLorebooks(
      thisChat = listOf(chatBook),
      fromCharacters = listOf(CharacterLorebookGroup("Ada", listOf(charBook))),
      fromPersona = listOf(personaBook),
      everywhere = listOf(globalBook),
      all = listOf(chatBook, charBook, personaBook, globalBook),
      failure = null,
    )
    val recorded = Recorded()
    show(
      page(ChatSpeaker.Of(characterId, "Ada", null)).copy(lorebooks = lorebooks),
      recorded,
      subpage = PanelSubpage.Lorebooks,
    )

    listOf(chatBook, charBook, personaBook, globalBook).forEach { book ->
      onNode(hasContentDescription(text(Res.string.edit_item, book.name)) and hasClickAction())
        .assertIsEnabled()
        .performClick()
    }
    assertEquals(listOf(chatBook.id, charBook.id, personaBook.id, globalBook.id), recorded.openedLorebooks)
    assertTrue(recorded.detachedLorebooks.isEmpty(), "clicking a pencil does not detach")
  }

  @Test
  fun `This chat's change line says Regex sets redraw what you see at once`() = runComposeUiTest {
    val regexSlot = object : ChatRegexPanelSlot.Attached {
      @Composable
      override fun Row(page: ChatPage, onOpen: () -> Unit) {
        Text("Regex sets")
      }

      @Composable
      override fun ColumnScope.ListPage(page: ChatPage, onBack: () -> Unit, onAttach: () -> Unit) = Unit

      @Composable
      override fun ColumnScope.AttachPage(page: ChatPage, onBack: () -> Unit) = Unit
    }
    show(page(ChatSpeaker.Of(characterId, "Ada", null)), regexSlot = regexSlot)
    val regexRow = onNodeWithText("Regex sets")
    val changeLine = onNodeWithText("A change applies from the next reply. Regex sets redraw what you see at once.")
    assertTrue(
      regexRow.getUnclippedBoundsInRoot().bottom <= changeLine.getUnclippedBoundsInRoot().top,
      "the change line sits below the Regex sets row",
    )
    onNodeWithText("Messages already written", substring = true).assertDoesNotExist()
  }
}
