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
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.testing.opensCharacterPage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_character_deleted
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.chat_settings_this_chat
import dev.marzahn.gloriana.ui.resources.close
import dev.marzahn.gloriana.ui.resources.context_logs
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
  }

  private fun ComposeUiTest.show(
    page: ChatPage,
    recorded: Recorded = Recorded(),
    regexSlot: ChatRegexPanelSlot = ChatRegexPanelSlot.None,
  ) {
    val actions = PanelActions(
      onOpen = {},
      onClose = {},
      onShow = {},
      onPick = { _, _ -> },
      onAttachLorebook = {},
      onDetachLorebook = {},
      onRename = { recorded.renames++ },
      onOpenContextLogs = { recorded.contextLogsOpened++ },
      onExport = {},
      onDelete = {},
      onOpenCharacter = { recorded.opened += it },
      onOpenSummary = {},
      onSetChatTierOverride = {},
      onSetChatScriptsAllowed = {},
    )
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Column(Modifier.size(panelWidth, 800.dp)) {
          ChatSettingsPanel(page, null, rememberChatTimes(), actions, regexSlot = regexSlot)
        }
      }
    }
  }

  private fun text(resource: StringResource) = runBlocking { getString(resource) }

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
