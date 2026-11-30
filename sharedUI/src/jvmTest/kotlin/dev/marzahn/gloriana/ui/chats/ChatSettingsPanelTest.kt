package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.inkOf
import dev.marzahn.gloriana.ui.testing.opensCharacterPage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_character_deleted
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.chat_settings_close
import dev.marzahn.gloriana.ui.resources.chat_settings_this_chat
import dev.marzahn.gloriana.ui.resources.export_chat
import dev.marzahn.gloriana.ui.resources.rename_chat
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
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
  )

  private class Recorded {
    var closed = 0
    var renames = 0
    val opened = mutableListOf<Uuid>()
  }

  private fun ComposeUiTest.show(page: ChatPage, recorded: Recorded = Recorded()) {
    val actions = PanelActions(
      onClose = { recorded.closed++ },
      onOpenPicker = {},
      onPick = { _, _ -> },
      onRename = { recorded.renames++ },
      onExport = {},
      onDelete = {},
      onOpenCharacter = { recorded.opened += it },
    )
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Column(Modifier.size(panelWidth, 800.dp)) { ChatSettingsPanel(page, null, rememberChatTimes(), actions) }
      }
    }
  }

  private fun text(resource: StringResource) = runBlocking { getString(resource) }

  @Test
  fun `the panel has no title, only a close button`() = runComposeUiTest {
    val recorded = Recorded()
    show(page(ChatSpeaker.Of(characterId, "Ada", null)), recorded)
    onNodeWithText(text(Res.string.chat_settings)).assertDoesNotExist()
    onNodeWithContentDescription(text(Res.string.chat_settings_close)).performClick()
    assertEquals(1, recorded.closed)
  }

  @Test
  fun `the close icon draws on the panel's 16 dp inset`() = runComposeUiTest {
    show(page(ChatSpeaker.Of(characterId, "Ada", null)))
    assertOn(panelWidth - 16.dp, inkOf(text(Res.string.chat_settings_close)).end, "close icon")
  }

  private fun openCharacter() = opensCharacterPage("Ada")

  @Test
  fun `the Character block starts level with close, 8 dp from the top, and never runs under it`() =
    runComposeUiTest {
      show(page(ChatSpeaker.Of(characterId, "Ada", null)))
      val block = onNode(openCharacter()).getUnclippedBoundsInRoot()
      val close = onNodeWithContentDescription(text(Res.string.chat_settings_close)).getUnclippedBoundsInRoot()
      assertEquals(8.dp, block.top, "the block's top")
      assertEquals(8.dp, close.top, "close's top")
      assertEquals(56.dp, block.left, "the block's start inset")
      assertEquals(panelWidth - 56.dp, block.right, "the block's end inset")
      assertTrue(block.right <= close.left, "the block $block ends before close $close")
    }

  @Test
  fun `a screen reader reaches close before the Character block`() = runComposeUiTest {
    show(page(ChatSpeaker.Of(characterId, "Ada", null)))
    val closing = hasAnyDescendant(hasContentDescription(text(Res.string.chat_settings_close)))
    val close = onNode(closing and SemanticsMatcher.keyIsDefined(SemanticsProperties.TraversalIndex))
      .fetchSemanticsNode()
    val block = onNode(openCharacter()).fetchSemanticsNode()
    val group = assertNotNull(close.parent)
    assertTrue(group.config.getOrElse(SemanticsProperties.IsTraversalGroup) { false }, "close and block in one group")
    assertTrue(generateSequence(block) { it.parent }.any { it.id == group.id }, "the block sits in close's group")
    val blockIndex = block.config.getOrElse(SemanticsProperties.TraversalIndex) { 0f }
    assertTrue(close.config[SemanticsProperties.TraversalIndex] < blockIndex, "close is read first")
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
}
