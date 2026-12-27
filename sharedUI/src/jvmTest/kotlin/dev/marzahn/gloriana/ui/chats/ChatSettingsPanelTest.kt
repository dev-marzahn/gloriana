package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.lorebooks.attach.CharacterLorebookGroup
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.testing.assertEvenGutters
import dev.marzahn.gloriana.ui.testing.assertInside
import dev.marzahn.gloriana.ui.testing.assertSideBySide
import dev.marzahn.gloriana.ui.testing.assertStacked
import dev.marzahn.gloriana.ui.testing.opensCharacterPage
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.testing.touchBounds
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
import dev.marzahn.gloriana.ui.resources.summary_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ChatSettingsPanelTest {
  private val characterId = Uuid.random()
  private val panelWidth = 360.dp
  private val panelHeight = 800.dp

  private val ada = testChatPage(
    chat = testChat(title = "Tea with Ada", characterIds = listOf(characterId), connectionId = null),
    characterName = "Ada",
  )

  private val deleted = testChatPage(chat = ada.chat.copy(characterIds = emptyList()))

  private class Recorded {
    val intents = mutableListOf<ChatIntent>()
    val opened = mutableListOf<ChatTarget>()
    val shown = mutableListOf<PanelSubpage?>()
  }

  private class Widths(val window: Dp, val panel: Dp)

  private fun ComposeUiTest.show(
    page: ChatPage,
    recorded: Recorded = Recorded(),
    subpage: PanelSubpage? = null,
    regexSlot: ChatRegexPanelSlot = ChatRegexPanelSlot.None,
    widths: Widths = Widths(window = 400.dp, panel = panelWidth),
  ) {
    val actions = testPanelActions.copy(
      onShow = { recorded.shown += it },
      chat = ChatPageActions(on = recorded.intents::add, open = recorded.opened::add),
    )
    setContent {
      GlorianaTheme(WidthClass.of(widths.window)) {
        Column(Modifier.size(widths.panel, panelHeight)) {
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
    show(ada)
    assertNoTitleAndNoClose()
  }

  @Test
  fun `the panel of a kept chat has no title and no close button`() = runComposeUiTest {
    show(deleted)
    assertNoTitleAndNoClose()
  }

  private fun openCharacter() = opensCharacterPage("Ada")

  private fun ComposeUiTest.assertHeadingAbove(firstBlock: SemanticsMatcher) {
    val heading = onNode(isHeading() and hasContentDescription(text(Res.string.chat_settings)))
      .getUnclippedBoundsInRoot()
    assertTrue(heading.width > 0.dp && heading.height > 0.dp, "a screen reader skips the empty heading $heading")
    assertStacked("the heading" to heading, "the first block" to onNode(firstBlock).getUnclippedBoundsInRoot())
  }

  @Test
  fun `a living chat's panel starts with a screen-reader heading above the first block`() = runComposeUiTest {
    show(ada)
    assertHeadingAbove(openCharacter())
  }

  private fun titleAlone() = hasText("Tea with Ada") and !hasText(text(Res.string.rename_chat))

  @Test
  fun `the panel of a kept chat starts with the same screen-reader heading`() = runComposeUiTest {
    show(deleted)
    assertHeadingAbove(titleAlone())
  }

  @Test
  fun `the Character block and the rows below it share even gutters`() = runComposeUiTest {
    show(ada)
    val panel = DpRect(0.dp, 0.dp, panelWidth, panelHeight)
    val block = onNode(openCharacter()).getUnclippedBoundsInRoot()
    val export = onNode(hasText(text(Res.string.export_chat)) and hasClickAction()).getUnclippedBoundsInRoot()
    assertEvenGutters(panel, block, "the block")
    assertEquals(block.left, export.left, "the rows start where the block does")
    assertEquals(block.right, export.right, "the rows end where the block does")
  }

  @Test
  fun `the avatar and name are one button, read with the Started line, that opens the chat's Character`() =
    runComposeUiTest {
      val recorded = Recorded()
      show(ada, recorded)
      onNode(openCharacter() and hasContentDescription("0 messages", substring = true)).performClick()
      assertEquals(listOf<ChatTarget>(ChatTarget.Character(characterId)), recorded.opened)
      onNodeWithText("Character page").assertDoesNotExist()
    }

  @Test
  fun `a deleted Character shows the chat's title, opens nothing and has no This chat group`() = runComposeUiTest {
    show(deleted)
    onNode(titleAlone()).assertHasNoClickAction()
    onNodeWithText(text(Res.string.chat_character_deleted)).assertExists()
    onAllNodes(openCharacter()).assertCountEquals(0)
    onNodeWithText(text(Res.string.chat_settings_this_chat)).assertDoesNotExist()
    onNode(hasText(text(Res.string.rename_chat)) and hasClickAction()).assertExists()
  }

  @Test
  fun `Rename chat leads the Chat group with the title as its value and opens its prompt while a reply runs`() =
    runComposeUiTest {
      val recorded = Recorded()
      show(ada.copy(writing = true), recorded)
      val rename = onNode(hasText(text(Res.string.rename_chat)) and hasText("Tea with Ada") and hasClickAction())
      val export = onNode(hasText(text(Res.string.export_chat)) and hasClickAction())
      val above = rename.getUnclippedBoundsInRoot().bottom <= export.getUnclippedBoundsInRoot().top
      assertTrue(above, "Rename sits above Export")
      rename.assertIsEnabled().performClick()
      export.assertIsNotEnabled()
      assertEquals(listOf<ChatIntent>(ChatIntent.AskToRename), recorded.intents)
    }

  @Test
  fun `Context logs sits between Rename and Export, shows how many are kept and opens them while a reply runs`() =
    runComposeUiTest {
      val recorded = Recorded()
      val threeLogs = KeptLogs.Known(List(3) { Uuid.random() }.toSet())
      show(ada.copy(writing = true, logs = threeLogs), recorded)
      val rename = onNode(hasText(text(Res.string.rename_chat)) and hasClickAction())
      val logs = onNode(hasText(text(Res.string.context_logs)) and hasText("3 logs") and hasClickAction())
      val export = onNode(hasText(text(Res.string.export_chat)) and hasClickAction())
      assertTrue(rename.getUnclippedBoundsInRoot().bottom <= logs.getUnclippedBoundsInRoot().top, "below Rename")
      assertTrue(logs.getUnclippedBoundsInRoot().bottom <= export.getUnclippedBoundsInRoot().top, "above Export")
      logs.performScrollTo().assertIsEnabled().performClick()
      assertEquals(listOf<ChatTarget>(ChatTarget.Logs), recorded.opened)
    }

  @Test
  fun `This chat lists the Persona, then the Connection, then the Preset`() = runComposeUiTest {
    show(ada)
    val rows = listOf(PickerKind.Persona, PickerKind.Connection, PickerKind.Preset).map { kind ->
      kind.name to onNode(hasText(text(kind.title)) and hasClickAction()).getUnclippedBoundsInRoot()
    }
    assertStacked(*rows.toTypedArray())
  }

  @Test
  fun `a pencil shows on picked persona, preset and connection rows and opens the item without opening the picker`() =
    runComposeUiTest {
      val personaId = Uuid.random()
      val presetId = Uuid.random()
      val connectionId = Uuid.random()
      val choices = ChoiceLists(
        personas = listOf(PickerItem(personaId, "Wren", line = null, showDefaultMark = true)),
        presets = listOf(PickerItem(presetId, "Storyteller", line = null, showDefaultMark = true)),
        connections = listOf(PickerItem(connectionId, "Home box", line = null, showDefaultMark = true)),
      )
      val chat = ada.chat.copy(personaId = personaId, presetId = presetId, connectionId = connectionId)
      val recorded = Recorded()
      show(ada.copy(chat = chat, choices = choices, writing = true), recorded)

      val expected = listOf(
        Triple(PickerKind.Persona, personaId, "Wren"),
        Triple(PickerKind.Connection, connectionId, "Home box"),
        Triple(PickerKind.Preset, presetId, "Storyteller"),
      )
      expected.forEach { (kind, id, name) ->
        onNode(hasContentDescription(text(Res.string.edit_item, name)) and hasClickAction())
          .assertIsEnabled()
          .performClick()
        assertEquals(ChatTarget.Choice(kind, id), recorded.opened.last())
      }
      assertTrue(recorded.shown.isEmpty(), "clicking a pencil does not open a picker")

      onNode(hasText(text(PickerKind.Persona.title)) and hasClickAction()).performClick()
      assertEquals(listOf<PanelSubpage?>(PanelSubpage.Picking(PickerKind.Persona)), recorded.shown)
      assertEquals(expected.size, recorded.opened.size)
      onAllNodes(hasContentDescription(text(Res.string.edit_item, text(Res.string.chat_lorebooks))))
        .assertCountEquals(0)
    }

  @Test
  fun `unset persona, preset or connection rows show no pencil`() = runComposeUiTest {
    val personaId = Uuid.random()
    val choices = ChoiceLists(
      personas = listOf(PickerItem(personaId, "Wren", line = null, showDefaultMark = true)),
      presets = emptyList(),
      connections = emptyList(),
    )
    val chat = ada.chat.copy(personaId = personaId, connectionId = null)
    show(ada.copy(chat = chat, choices = choices))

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
      ada.copy(lorebooks = lorebooks),
      recorded,
      subpage = PanelSubpage.Lorebooks,
    )

    val books = listOf(chatBook, charBook, personaBook, globalBook)
    books.forEach { book ->
      onNode(hasContentDescription(text(Res.string.edit_item, book.name)) and hasClickAction())
        .assertIsEnabled()
        .performClick()
    }
    assertEquals(books.map { ChatTarget.Lorebook(it.id) }, recorded.opened.toList())
    assertTrue(recorded.intents.isEmpty(), "clicking a pencil does not detach")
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
    show(ada, regexSlot = regexSlot)
    val regexRow = onNodeWithText("Regex sets")
    val changeLine = onNodeWithText("A change applies from the next reply. Regex sets redraw what you see at once.")
    assertTrue(
      regexRow.getUnclippedBoundsInRoot().bottom <= changeLine.getUnclippedBoundsInRoot().top,
      "the change line sits below the Regex sets row",
    )
    onNodeWithText("Messages already written", substring = true).assertDoesNotExist()
  }

  @Test
  fun `the Summary row stacks its long countdown under the label so it reads whole`() = runComposeUiTest {
    val summary = ChatSummaryUi.Empty.copy(countdown = SummaryCountdownState.Counting(30, tokensUntilCut = null))
    show(ada.copy(summary = summary))

    val label = onNodeWithText(text(Res.string.summary_title), useUnmergedTree = true).getUnclippedBoundsInRoot()
    val valueText = "First Snippet in 30 messages"
    val value = onNodeWithText(valueText, useUnmergedTree = true).getUnclippedBoundsInRoot()
    val row = onNode(hasText(text(Res.string.summary_title)) and hasClickAction()).getUnclippedBoundsInRoot()
    val layout = textLayoutOf(valueText)
    assertTrue(value.top >= label.bottom, "value sits under the label")
    assertFalse(
      layout.hasVisualOverflow,
      "countdown overflowed: lines=${layout.lineCount} w=${layout.didOverflowWidth} h=${layout.didOverflowHeight}",
    )
    assertInside(row, label, "the label")
    assertInside(row, value, "the countdown")
  }

  @Test
  fun `the Summary row's countdown fits one line in the panel of a 360 dp phone`() {
    val lines = mapOf(
      SummaryCountdownState.Counting(24, tokensUntilCut = null) to "First Snippet in 24 messages",
      SummaryCountdownState.Due to "First Snippet after next message",
      SummaryCountdownState.Overdue to "First Snippet overdue",
      SummaryCountdownState.Stopped to "Summarising has stopped",
    )
    lines.forEach { (countdown, line) ->
      runComposeUiTest {
        val summary = ChatSummaryUi.Empty.copy(countdown = countdown)
        show(ada.copy(summary = summary), widths = Widths(window = 360.dp, panel = 360.dp * 0.88f))

        assertEquals(1, textLayoutOf(line).lineCount, line)
      }
    }
  }

  @Test
  fun `a two-line PanelRow value reads whole inside its row`() = runComposeUiTest {
    val personaId = Uuid.random()
    val twoLineName = "A persona name that wraps onto line two"
    val choices = ChoiceLists(
      personas = listOf(PickerItem(personaId, twoLineName, line = null, showDefaultMark = true)),
      presets = emptyList(),
      connections = emptyList(),
    )
    show(ada.copy(chat = ada.chat.copy(personaId = personaId), choices = choices))

    val row = onNode(hasText(text(PickerKind.Persona.title)) and hasClickAction()).getUnclippedBoundsInRoot()
    val layout = textLayoutOf(twoLineName)
    assertEquals(2, layout.lineCount, "expected two-line value")
    assertFalse(
      layout.hasVisualOverflow,
      "two-line overflowed: lines=${layout.lineCount} w=${layout.didOverflowWidth} h=${layout.didOverflowHeight}",
    )
    val value = onNodeWithText(twoLineName, useUnmergedTree = true).getUnclippedBoundsInRoot()
    assertInside(row, value, "the two-line value")
  }

  @Test
  fun `a finger on the pencil reaches neither the text nor past the row on compact and expanded`() {
    val personaId = Uuid.random()
    val longName = "A very long persona name that fills the column width completely"
    val choices = ChoiceLists(
      personas = listOf(PickerItem(personaId, longName, line = null, showDefaultMark = true)),
      presets = emptyList(),
      connections = emptyList(),
    )
    val page = ada.copy(chat = ada.chat.copy(personaId = personaId), choices = choices)

    listOf(400.dp, 900.dp).forEach { windowWidth ->
      runComposeUiTest {
        show(page, widths = Widths(window = windowWidth, panel = panelWidth))

        val row = onNode(hasText(text(PickerKind.Persona.title)) and hasClickAction()).getUnclippedBoundsInRoot()
        val value = onNodeWithText(longName, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val pencil = onNode(hasContentDescription(text(Res.string.edit_item, longName)) and hasClickAction())
          .touchBounds()

        assertSideBySide("the name" to value, "the pencil" to pencil)
        assertInside(row, pencil, "the pencil")
      }
    }
  }
}
