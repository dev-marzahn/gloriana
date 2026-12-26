package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.rename
import dev.marzahn.gloriana.ui.resources.rename_chat_empty
import dev.marzahn.gloriana.ui.resources.rename_chat_field
import dev.marzahn.gloriana.ui.resources.rename_chat_line
import dev.marzahn.gloriana.ui.resources.rename_chat_line_kept
import dev.marzahn.gloriana.ui.resources.rename_chat_storage_full
import dev.marzahn.gloriana.ui.resources.rename_chat_too_long
import dev.marzahn.gloriana.ui.resources.renaming
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class RenameChatPromptTest {
  private val phone = 400.dp
  private val living = testChatPage(chat = testChat(connectionId = null))

  private class Shown(page: ChatPage, prompt: ChatAsk.Rename) {
    var page by mutableStateOf(page)
    var prompt by mutableStateOf(prompt)
    val renamed = mutableListOf<String>()
    var dismissed = 0
  }

  private fun ComposeUiTest.show(page: ChatPage = living, prompt: ChatAsk.Rename = ChatAsk.Rename()): Shown {
    val shown = Shown(page, prompt)
    setContent {
      Box(Modifier.size(phone, 800.dp)) {
        GlorianaTheme(WidthClass.of(phone)) {
          RenameChatPrompt(shown.prompt, shown.page, { shown.renamed += it }, { shown.dismissed++ })
        }
      }
    }
    return shown
  }

  private fun text(resource: StringResource, vararg args: Any) = runBlocking { getString(resource, *args) }

  private fun ComposeUiTest.field() = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))

  private fun ComposeUiTest.renameButton() = onNode(hasText(text(Res.string.rename)) and hasClickAction())

  @Test
  fun `the field holds the title, focused with all of it selected`() = runComposeUiTest {
    show()
    waitForIdle()
    field().assertTextEquals(text(Res.string.rename_chat_field), "Ada").assertIsFocused()
    assertEquals(TextRange(0, 3), field().fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    onNodeWithText(text(Res.string.rename_chat_line, "Ada")).assertExists()
    onNodeWithText("3 of 100").assertExists()
  }

  @Test
  fun `Rename and Enter both send what was typed`() = runComposeUiTest {
    val shown = show()
    field().performTextReplacement("A walk with Ada")
    renameButton().performClick()
    field().performImeAction()
    assertEquals(listOf("A walk with Ada", "A walk with Ada"), shown.renamed)
  }

  @Test
  fun `a pasted line break becomes a space and leaves the caret at the end`() = runComposeUiTest {
    val shown = show()
    field().performTextReplacement("Our\nstory")
    field().assertTextEquals(text(Res.string.rename_chat_field), "Our story")
    assertEquals(TextRange(9), field().fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    renameButton().performClick()
    assertEquals(listOf("Our story"), shown.renamed)
  }

  @Test
  fun `pressing Escape in the focused field dismisses the prompt`() = runComposeUiTest {
    val shown = show()
    waitForIdle()
    field().assertIsFocused()
    field().performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    assertEquals(1, shown.dismissed)
  }

  @Test
  fun `an empty title is refused until the text is fixed`() = runComposeUiTest {
    val shown = show()
    field().performTextReplacement("   ")
    renameButton().performClick()
    onNodeWithText(text(Res.string.rename_chat_empty)).assertExists()
    onNodeWithText("0 of 100").assertDoesNotExist()
    assertEquals(emptyList(), shown.renamed)

    field().performTextReplacement("A")
    onNodeWithText(text(Res.string.rename_chat_empty)).assertDoesNotExist()
    onNodeWithText("1 of 100").assertExists()
  }

  @Test
  fun `the hint counts code points after trimming and over 100 Rename refuses`() = runComposeUiTest {
    val shown = show()
    field().performTextReplacement(" " + "👑".repeat(100) + " ")
    onNodeWithText("100 of 100").assertExists()

    field().performTextReplacement("a".repeat(101))
    onNodeWithText("101 of 100").assertExists()
    renameButton().performClick()
    onNodeWithText(text(Res.string.rename_chat_too_long, 100)).assertExists()
    assertEquals(emptyList(), shown.renamed)
  }

  @Test
  fun `while it saves, Rename reads Renaming and nothing can be changed`() = runComposeUiTest {
    show(prompt = ChatAsk.Rename(saving = true))
    onNode(hasText(text(Res.string.renaming)) and hasClickAction()).assertIsNotEnabled()
    field().assertIsNotEnabled()
  }

  @Test
  fun `the count fades while the title saves`() = runComposeUiTest {
    val shown = show()
    fun countColor(): Color {
      waitForIdle()
      return textLayoutOf("3 of 100").layoutInput.style.color
    }
    val atRest = countColor()
    shown.prompt = ChatAsk.Rename(saving = true)
    assertTrue(countColor().alpha < atRest.alpha, "the count should fade with its field")
  }

  @Test
  fun `a failed rename keeps the typed text under its note`() = runComposeUiTest {
    val shown = show()
    field().performTextReplacement("A walk with Ada")
    shown.prompt = ChatAsk.Rename(saving = true)
    waitForIdle()
    shown.prompt = ChatAsk.Rename(failure = RenameFailure.StorageFull)
    onNodeWithText(text(Res.string.rename_chat_storage_full), substring = true).assertExists()
    field().assertTextEquals(text(Res.string.rename_chat_field), "A walk with Ada")
  }

  @Test
  fun `the Character deleted while the prompt is open turns its line to the kept chat's`() = runComposeUiTest {
    val shown = show()
    shown.page = testChatPage(chat = living.chat.copy(characterIds = emptyList()))
    onNodeWithText(text(Res.string.rename_chat_line_kept)).assertExists()
    field().performTextReplacement("Ada's last walk")
    renameButton().performClick()
    assertEquals(listOf("Ada's last walk"), shown.renamed)
  }
}
