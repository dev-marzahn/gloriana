package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isNotFocused
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.shortcuts.ShortcutFields
import dev.marzahn.gloriana.logic.shortcuts.insertableMacros
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.macro_picker_search
import dev.marzahn.gloriana.ui.resources.shortcut_add
import dev.marzahn.gloriana.ui.resources.shortcut_insert_macro
import dev.marzahn.gloriana.ui.resources.shortcut_insert_spoken
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val Phone = 400.dp
private val Desktop = 1200.dp

@OptIn(ExperimentalTestApi::class)
class ShortcutBarTest {
  private val sceneBreak = ShortcutButton(Uuid.random(), ShortcutFields("Scene break", "\n* * *\n"))

  private class Taps {
    var addShortcuts = 0
    var sent = 0
  }

  private fun ComposeUiTest.show(
    draft: TextFieldState,
    shortcuts: List<ShortcutButton> = listOf(sceneBreak),
    width: Dp = Phone,
    taps: Taps = Taps(),
    window: Window? = null,
  ) {
    setContent {
      Box(Modifier.size(width, 800.dp)) {
        GlorianaTheme(WidthClass.of(width)) {
          WithoutSystemBars {
            CompositionLocalProvider(
              LocalWindowInfo provides (window ?: LocalWindowInfo.current),
              LocalSoftwareKeyboardController provides (window?.keyboard ?: LocalSoftwareKeyboardController.current),
            ) {
              Composer(draft, shortcuts, taps)
            }
          }
        }
      }
    }
    waitForIdle()
  }

  private class Window : WindowInfo {
    override var isWindowFocused by mutableStateOf(false)
    override val containerSize = IntSize(Desktop.value.toInt(), 800)
    val keyboard = Keyboard()
  }

  private class Keyboard : SoftwareKeyboardController {
    var shown = 0

    override fun show() {
      shown++
    }

    override fun hide() = Unit
  }

  @Composable
  private fun Composer(draft: TextFieldState, shortcuts: List<ShortcutButton>, taps: Taps) {
    ChatComposer(
      ComposerInput(draft, shortcuts, emptyFlow()),
      ComposerButton.Send,
      Impersonate("Ash", ImpersonateState.Ready),
      ComposerActions(
        onSend = { taps.sent++ },
        onStop = {},
        onAddShortcuts = { taps.addShortcuts++ },
        onImpersonate = {},
        beforeInsert = { it() },
      ),
    )
  }

  @Test
  fun aTapWhileTheWindowIsAwayFocusesTheFieldAndShowsTheKeyboardOnceTheWindowIsBack() = runComposeUiTest {
    val draft = TextFieldState("")
    val window = Window()
    show(draft, window = window)

    onNode(spoken(sceneBreak)).performClick()
    onNode(spoken(sceneBreak)).performClick()
    waitForIdle()

    onNode(hasSetTextAction()).assert(isNotFocused())
    assertEquals(0, window.keyboard.shown)

    window.isWindowFocused = true
    waitForIdle()

    onNode(hasSetTextAction()).assert(isFocused())
    assertEquals(1, window.keyboard.shown)
  }

  private fun spoken(button: ShortcutButton): SemanticsMatcher =
    hasContentDescription(runBlocking { getString(Res.string.shortcut_insert_spoken, button.fields.label) })

  private fun ComposeUiTest.focusField() {
    onNode(hasSetTextAction()).performClick()
    waitForIdle()
  }

  private fun TextFieldState.select(range: TextRange) = edit { selection = range }

  @Test
  fun aTapPutsTheTextAtTheCaretAndTheCaretAfterIt() = runComposeUiTest {
    val draft = TextFieldState("Before after")
    show(draft)
    focusField()
    draft.select(TextRange(6))

    onNode(spoken(sceneBreak)).performClick()
    waitForIdle()

    assertEquals("Before\n* * *\n after", draft.text.toString())
    assertEquals(TextRange(6 + sceneBreak.fields.text.length), draft.selection)
    onNode(hasSetTextAction()).assert(isFocused())
  }

  @Test
  fun aTapReplacesTheSelection() = runComposeUiTest {
    val draft = TextFieldState("Keep drop keep")
    show(draft)
    focusField()
    draft.select(TextRange(5, 9))

    onNode(spoken(sceneBreak)).performClick()
    waitForIdle()

    assertEquals("Keep \n* * *\n keep", draft.text.toString())
  }

  @Test
  fun aFieldNeverFocusedTakesTheTextAtItsEnd() = runComposeUiTest {
    val draft = TextFieldState("Kept draft", initialSelection = TextRange(0))
    show(draft)

    onNode(spoken(sceneBreak)).performClick()
    waitForIdle()

    assertEquals("Kept draft\n* * *\n", draft.text.toString())
    assertEquals(TextRange(draft.text.length), draft.selection)
  }

  @Test
  fun aTapNeverSends() = runComposeUiTest {
    val taps = Taps()
    show(TextFieldState(), taps = taps)

    onNode(spoken(sceneBreak)).performClick()
    waitForIdle()

    assertEquals(0, taps.sent)
  }

  @Test
  fun withNoButtonsTheBarOffersToAddShortcuts() = runComposeUiTest {
    val taps = Taps()
    show(TextFieldState(), shortcuts = emptyList(), taps = taps)

    onNode(hasText(getString(Res.string.shortcut_add)) and hasClickAction()).performClick()

    assertEquals(1, taps.addShortcuts)
  }

  @Test
  fun theHelperListsEveryMacro() = runComposeUiTest {
    show(TextFieldState())
    openMacros()

    val count = insertableMacros.size
    onNode(hasText(getPluralString(Res.plurals.macro_picker_search, count, count))).assertExists()
    val list = onAllNodes(hasScrollToNodeAction()).onFirst()
    insertableMacros.forEach { macro ->
      list.performScrollToNode(hasText(macro.written))
      onNode(hasText(macro.written)).assertExists()
    }
  }

  @Test
  fun theHelperInsertsThePickedMacroAndCloses() = runComposeUiTest {
    val draft = TextFieldState("Hi ")
    show(draft)
    focusField()
    draft.select(TextRange(3))
    openMacros()

    onNode(hasText("{{char}}") and hasClickAction()).performClick()
    waitForIdle()

    assertEquals("Hi {{char}}", draft.text.toString())
    onNode(hasText("{{char}}")).assertDoesNotExist()
  }

  @Test
  fun anArgumentMacroIsInsertedInItsExampleForm() = runComposeUiTest {
    val draft = TextFieldState()
    show(draft)
    openMacros()

    onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("{{roll:1d6}}"))
    onNode(hasText("{{roll:1d6}}") and hasClickAction()).performClick()
    waitForIdle()

    assertEquals("{{roll:1d6}}", draft.text.toString())
  }

  @Test
  fun theMouseWheelScrollsTheBarSideways() = runComposeUiTest {
    val many = List(30) { ShortcutButton(Uuid.random(), ShortcutFields("Button $it", "Text $it")) }
    show(TextFieldState(), shortcuts = many, width = Desktop)
    val before = onNode(spoken(many.first())).getBoundsInRoot().left

    onNode(spoken(many.first())).performMouseInput { scroll(3f) }
    waitForIdle()

    assertTrue(onNode(spoken(many.first())).getBoundsInRoot().left < before)
  }

  private fun ComposeUiTest.openMacros() {
    onNode(hasContentDescription(runBlocking { getString(Res.string.shortcut_insert_macro) })).performClick()
    waitForIdle()
  }
}
