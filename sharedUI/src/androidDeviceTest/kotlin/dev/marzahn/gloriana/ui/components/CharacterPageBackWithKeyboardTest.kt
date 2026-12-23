package dev.marzahn.gloriana.ui.components

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasImeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.ui.characters.CharacterCopy
import dev.marzahn.gloriana.ui.characters.CharacterFieldEditing
import dev.marzahn.gloriana.ui.characters.CharacterPageState
import dev.marzahn.gloriana.ui.characters.CharacterPanels
import dev.marzahn.gloriana.ui.characters.CharacterSession
import dev.marzahn.gloriana.ui.characters.EditedCharacter
import dev.marzahn.gloriana.ui.lists.rememberScrollViewport
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import kotlin.uuid.Uuid

private const val NAME_TEXT = "Ada"
private const val NICKNAME_TEXT = "Countess"
private const val DESCRIPTION_TEXT = "Pioneer"
private val STEPS_TO_DESCRIPTION = 2 + PronounForm.entries.size

class CharacterPageBackWithKeyboardTest {
  private var imeVisible by mutableStateOf(false)
  private val compose = createAndroidComposeRule<ComponentActivity>()

  @get:Rule
  val rules: RuleChain = edgeToEdgeKeyboardRules(compose)

  @Test
  fun backAfterWalkingToDescriptionWithEnterClosesKeyboardAndLeavesNoFieldFocused() {
    compose.setContent { CharacterFormContent() }
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { compose.activity.hasWindowFocus() }
    compose.enterNonTouchMode()
    focusNameAndOpenKeyboard()
    repeat(STEPS_TO_DESCRIPTION) {
      compose.onNode(isFocused()).performKeyInput { pressKey(Key.Enter) }
    }
    assertDescriptionFocusedThenBackClearsKeyboardAndFocus()
  }

  @Test
  fun backAfterWalkingToDescriptionWithSoftNextClosesKeyboardAndLeavesNoFieldFocused() {
    compose.setContent { CharacterFormContent() }
    focusNameAndOpenKeyboard()
    repeat(STEPS_TO_DESCRIPTION) { pressSoftNextAndStartNextFieldsInput() }
    assertDescriptionFocusedThenBackClearsKeyboardAndFocus()
  }

  private fun pressSoftNextAndStartNextFieldsInput() {
    compose.onNode(isFocused() and hasImeAction(ImeAction.Next))
      .performSemanticsAction(SemanticsActions.OnImeAction) { pressNext ->
        assertTrue("The focused field must take the keyboard's Next", pressNext())
        compose.mainClock.scheduler.runCurrent()
      }
  }

  private fun focusNameAndOpenKeyboard() {
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { compose.activity.hasWindowFocus() }
    val name = compose.onAllNodes(hasSetTextAction() and hasText(NAME_TEXT)).onFirst()
    name.performClick()
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { imeVisible }
    name.assertIsFocused()
  }

  private fun assertDescriptionFocusedThenBackClearsKeyboardAndFocus() {
    val description = compose.onAllNodes(hasSetTextAction() and hasText(DESCRIPTION_TEXT)).onFirst()
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) {
      compose.onAllNodes(hasSetTextAction() and hasText(DESCRIPTION_TEXT) and isFocused())
        .fetchSemanticsNodes().isNotEmpty()
    }
    description.assertIsFocused()
    assertTrue("Keyboard must stay open on Description before Back", imeVisible)

    pressBackThroughKeyboard()
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { !imeVisible }
    compose.waitForIdle()

    assertFalse("One Back must close the keyboard", imeVisible)
    assertTrue(
      "One Back must leave no field focused",
      compose.onAllNodes(isFocused()).fetchSemanticsNodes().isEmpty(),
    )
  }

  @Composable
  private fun CharacterFormContent() {
    val page = remember { sampleCharacterPage() }
    val viewport = rememberScrollViewport()
    val editing = remember {
      CharacterFieldEditing(
        name = FieldInView(),
        depth = FieldInView(),
        onEdit = {},
        onChangeTags = {},
        onAddGreeting = { null },
        onAvatar = {},
        onRetry = {},
      )
    }
    GlorianaTheme(WidthClass.of(400.dp)) {
      WindowFocusHost(onImeVisibleChange = { imeVisible = it }) { hostModifier ->
        DetailPage(PageBack("Back", onBack = {}), hostModifier.fillMaxSize(), viewport) {
          CharacterPanels(page, editing)
        }
      }
    }
  }

  private fun sampleCharacterPage(): CharacterPageState.Shown {
    val copy = CharacterCopy.of(
      CharacterDraft.New.copy(
        fields = CharacterFields(
          name = NAME_TEXT,
          nickname = NICKNAME_TEXT,
          description = DESCRIPTION_TEXT,
        ),
      ),
    )
    return CharacterPageState.Shown(
      edited = EditedCharacter.New(Opening(Uuid.random())),
      stored = null,
      session = CharacterSession(),
      copy = copy,
      avatarPath = null,
      lorebooks = emptyList(),
    )
  }

  private fun pressBackThroughKeyboard() =
    InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
}
