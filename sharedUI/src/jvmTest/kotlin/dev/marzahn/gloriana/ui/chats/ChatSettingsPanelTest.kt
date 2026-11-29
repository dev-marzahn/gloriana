package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.inkOf
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.character_page
import dev.marzahn.gloriana.ui.resources.chat_character_deleted
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.chat_settings_close
import dev.marzahn.gloriana.ui.resources.chat_settings_this_chat
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class ChatSettingsPanelTest {
  private val characterId = Uuid.random()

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
    val opened = mutableListOf<Uuid>()
  }

  private fun ComposeUiTest.show(page: ChatPage, recorded: Recorded = Recorded()) {
    val actions = PanelActions(
      onClose = { recorded.closed++ },
      onOpenPicker = {},
      onPick = { _, _ -> },
      onExport = {},
      onDelete = {},
      onOpenCharacter = { recorded.opened += it },
    )
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Column(Modifier.size(360.dp, 800.dp)) { ChatSettingsPanel(page, null, rememberChatTimes(), actions) }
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
    assertOn(360.dp - 16.dp, inkOf(text(Res.string.chat_settings_close)).end, "close icon")
  }

  @Test
  fun `Character page opens the chat's Character`() = runComposeUiTest {
    val recorded = Recorded()
    show(page(ChatSpeaker.Of(characterId, "Ada", null)), recorded)
    onNodeWithText("Ada").assertExists()
    onNodeWithText(text(Res.string.character_page)).performClick()
    assertEquals(listOf(characterId), recorded.opened)
  }

  @Test
  fun `a deleted Character shows the chat's title and no Character page or This chat group`() = runComposeUiTest {
    show(page(ChatSpeaker.Deleted))
    onNodeWithText("Tea with Ada").assertExists()
    onNodeWithText(text(Res.string.chat_character_deleted)).assertExists()
    onNodeWithText(text(Res.string.character_page)).assertDoesNotExist()
    onNodeWithText(text(Res.string.chat_settings_this_chat)).assertDoesNotExist()
  }
}
