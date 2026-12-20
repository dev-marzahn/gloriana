package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.connection.ConnectionTemplate
import dev.marzahn.gloriana.logic.connection.SecretsState
import dev.marzahn.gloriana.logic.connection.SummariesOnDelete
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.CharacterContent
import dev.marzahn.gloriana.ui.characters.CharacterCopy
import dev.marzahn.gloriana.ui.characters.CharacterPageState
import dev.marzahn.gloriana.ui.characters.CharacterSession
import dev.marzahn.gloriana.ui.characters.EditedCharacter
import dev.marzahn.gloriana.ui.characters.PageActions
import dev.marzahn.gloriana.ui.connections.ConnectionForm
import dev.marzahn.gloriana.ui.connections.ConnectionPageState
import dev.marzahn.gloriana.ui.connections.ConnectionPanels
import dev.marzahn.gloriana.ui.connections.FocusRequesters
import dev.marzahn.gloriana.ui.connections.FormEditing
import dev.marzahn.gloriana.ui.connections.FormErrors
import dev.marzahn.gloriana.ui.connections.KeyEdit
import dev.marzahn.gloriana.ui.connections.NewPassphraseActions
import dev.marzahn.gloriana.ui.connections.NewPassphraseEntry
import dev.marzahn.gloriana.ui.connections.NewPassphraseFields
import dev.marzahn.gloriana.ui.connections.PageActivity
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_description
import dev.marzahn.gloriana.ui.resources.tags_field_placeholder
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.testing.pronounField
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class FormKeyboardFlowTest {
  private fun SemanticsNodeInteraction.imeAction(): ImeAction? =
    fetchSemanticsNode().config.getOrNull(SemanticsProperties.ImeAction)

  private fun ComposeUiTest.fieldByText(value: String): SemanticsNodeInteraction =
    onAllNodes(hasSetTextAction() and hasText(value)).onFirst()

  private fun sampleConnectionPage(): ConnectionPageState.Shown {
    val form = ConnectionForm.of(ConnectionTemplate.OpenRouter).copy(
      name = "Work",
      baseUrl = "https://example.test/v1",
      key = KeyEdit.Entering,
      model = "gpt-test",
      timeout = "60",
      customBody = "{\"k\":1}",
    )
    return ConnectionPageState.Shown(
      saved = null,
      isDefault = false,
      showDefaultMark = false,
      summaries = SummariesOnDelete.Unaffected,
      unsaved = UnsavedCopy.of(form) { a, b -> a == b },
      errors = FormErrors.None,
      secrets = SecretsState.Usable,
      activity = PageActivity.Idle,
      work = ItemWork(),
      test = null,
      note = null,
      modelListNote = null,
      isIdle = true,
      canEdit = true,
    )
  }

  @Test
  fun connectionPageOneLineFieldsShowNextAndMoveFocusInReadingOrder() = runComposeUiTest {
    val page = sampleConnectionPage()
    setContent {
      Box(Modifier.size(400.dp, 900.dp)) {
        GlorianaTheme(WidthClass.Compact) {
          DetailPage(PageBack("Back", onBack = {})) {
            val focus = remember { FocusRequesters() }
            ConnectionPanels(page, FormEditing(page, focus) {})
          }
        }
      }
    }
    waitForIdle()

    val name = fieldByText("Work")
    val baseUrl = fieldByText("https://example.test/v1")
    val model = fieldByText("gpt-test")
    val timeout = fieldByText("60")
    val customBody = fieldByText("{\"k\":1}")

    assertEquals(ImeAction.Next, name.imeAction())
    assertEquals(ImeAction.Next, baseUrl.imeAction())
    assertEquals(ImeAction.Next, model.imeAction())
    assertEquals(ImeAction.Next, timeout.imeAction())
    assertEquals(ImeAction.Default, customBody.imeAction())

    name.performClick()
    name.assertIsFocused()
    name.performImeAction()
    baseUrl.assertIsFocused()

    baseUrl.performImeAction()
    val apiKey = onNode(isFocused())
    assertEquals(ImeAction.Next, apiKey.imeAction())

    apiKey.performImeAction()
    model.assertIsFocused()

    model.performImeAction()
    val maxTokens = onNode(isFocused())
    assertEquals(ImeAction.Next, maxTokens.imeAction())

    maxTokens.performImeAction()
    timeout.assertIsFocused()

    timeout.performImeAction()
    customBody.assertIsFocused()
    customBody.performKeyInput { pressKey(Key.Enter) }
    customBody.assertIsFocused()
  }

  private fun sampleCharacterPage(): CharacterPageState.Shown {
    val copy = CharacterCopy.of(
      CharacterDraft.New.copy(
        fields = CharacterFields(
          name = "Ada",
          nickname = "Countess",
          description = "Pioneer",
          creator = "Byron",
          characterVersion = "1.0",
          creatorNotes = "Notes",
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

  @Test
  fun characterPageOneLineFieldsAndPronounsMoveFocusInReadingOrder() = runComposeUiTest {
    val state = sampleCharacterPage()
    setContent {
      Box(Modifier.size(400.dp, 900.dp)) {
        GlorianaTheme(WidthClass.Compact) {
          CharacterContent(state, PageActions())
        }
      }
    }
    waitForIdle()

    val name = fieldByText("Ada")
    val nickname = fieldByText("Countess")
    val pronouns = PronounForm.entries.map { onNode(pronounField(PronounOwner.Character, it)) }

    assertEquals(ImeAction.Next, name.imeAction())
    assertEquals(ImeAction.Next, nickname.imeAction())
    pronouns.forEach { assertEquals(ImeAction.Next, it.imeAction()) }

    name.performClick()
    name.assertIsFocused()
    name.performKeyInput { pressKey(Key.Enter) }
    nickname.assertIsFocused()

    nickname.performImeAction()
    pronouns[0].assertIsFocused()
    for (index in 0 until pronouns.lastIndex) {
      pronouns[index].performImeAction()
      pronouns[index + 1].assertIsFocused()
    }

    pronouns.last().performImeAction()
    waitForIdle()
    val descriptionField = onNode(hasContentDescription(getString(Res.string.field_description)))
    descriptionField.assertIsFocused()
    descriptionField.assert(hasSetTextAction() and hasText("Pioneer"))
    assertEquals(ImeAction.Default, descriptionField.imeAction())

    val creator = fieldByText("Byron")
    val version = fieldByText("1.0")
    assertEquals(ImeAction.Next, creator.imeAction())
    assertEquals(ImeAction.Next, version.imeAction())
    creator.performScrollTo()
    creator.performClick()
    creator.assertIsFocused()
    creator.performImeAction()
    version.assertIsFocused()
    version.performImeAction()
    waitForIdle()
    val creatorNotesField = onAllNodes(hasSetTextAction() and hasText("Notes")).onFirst()
    creatorNotesField.assertIsFocused()
    assertEquals(ImeAction.Default, creatorNotesField.imeAction())

    val tagsField = onAllNodes(hasSetTextAction() and hasText(getString(Res.string.tags_field_placeholder))).onFirst()
    assertEquals(ImeAction.Done, tagsField.imeAction())
    tagsField.performScrollTo()
    tagsField.performClick()
    tagsField.assertIsFocused()
    tagsField.performImeAction()
    tagsField.assertIsFocused()
  }

  @Test
  fun lastOneLineFieldShowsDoneAndClosesFocusWithoutConfirming() = runComposeUiTest {
    var submitted = false
    setContent {
      Box(Modifier.size(400.dp, 600.dp)) {
        GlorianaTheme(WidthClass.Compact) {
          WindowFocusHost { host ->
            FormScope {
              Column(Modifier.fillMaxSize().then(host)) {
                NewPassphraseFields(
                  entry = NewPassphraseEntry(),
                  label = "New passphrase",
                  actions = NewPassphraseActions({}, {}, onSubmit = { submitted = true }),
                  enterSubmits = false,
                )
              }
            }
          }
        }
      }
    }
    waitForIdle()

    val fields = onAllNodes(hasSetTextAction())
    val first = fields[0]
    val second = fields[1]

    assertEquals(ImeAction.Next, first.imeAction())
    assertEquals(ImeAction.Done, second.imeAction())

    first.performClick()
    first.assertIsFocused()
    first.performImeAction()
    second.assertIsFocused()

    second.performImeAction()
    second.assertIsNotFocused()
    assertFalse(submitted)
  }

  @Test
  fun tappingOutsideOrClosingImeOrPressingEscapeClearsFocus() = runComposeUiTest {
    var imeVisible by mutableStateOf(false)
    var buttonTapped = false
    setContent {
      Box(Modifier.size(400.dp, 600.dp)) {
        GlorianaTheme(WidthClass.Compact) {
          WindowFocusHost { host ->
            CompositionLocalProvider(LocalImeVisible provides imeVisible) {
              FormScope {
                Column(Modifier.fillMaxSize().then(host)) {
                  GlorianaTextField(
                    value = "hello",
                    onValueChange = {},
                    modifier = Modifier.testTag("first-field"),
                  )
                  GlorianaButton("Tap me", onClick = { buttonTapped = true })
                }
              }
            }
          }
        }
      }
    }
    waitForIdle()

    val field = onNodeWithTag("first-field")
    field.performClick()
    field.assertIsFocused()

    onNodeWithText("Tap me").performClick()
    assertTrue(buttonTapped)
    field.assertIsNotFocused()

    field.performClick()
    field.assertIsFocused()
    imeVisible = true
    waitForIdle()
    field.assertIsFocused()
    imeVisible = false
    waitForIdle()
    field.assertIsNotFocused()

    field.performClick()
    field.assertIsFocused()
    field.performKeyInput { pressKey(Key.Escape) }
    field.assertIsNotFocused()
  }

  @Test
  fun togglingEditableUpdatesRegistrationAndPreservesReadingOrder() = runComposeUiTest {
    var middleEnabled by mutableStateOf(true)
    var lastEnabled by mutableStateOf(true)
    setContent {
      Box(Modifier.size(400.dp, 600.dp)) {
        GlorianaTheme(WidthClass.Compact) {
          WindowFocusHost { host ->
            FormScope {
              Column(Modifier.fillMaxSize().then(host)) {
                GlorianaTextField(value = "one", onValueChange = {}, modifier = Modifier.testTag("first"))
                GlorianaTextField(
                  value = "two",
                  onValueChange = {},
                  enabled = middleEnabled,
                  modifier = Modifier.testTag("second"),
                )
                GlorianaTextField(
                  value = "three",
                  onValueChange = {},
                  enabled = lastEnabled,
                  modifier = Modifier.testTag("third"),
                )
              }
            }
          }
        }
      }
    }
    waitForIdle()

    val first = onNodeWithTag("first")
    val second = onNodeWithTag("second")
    val third = onNodeWithTag("third")

    first.performClick()
    first.assertIsFocused()
    first.performImeAction()
    second.assertIsFocused()
    second.performImeAction()
    third.assertIsFocused()

    middleEnabled = false
    waitForIdle()
    first.performClick()
    first.assertIsFocused()
    first.performImeAction()
    third.assertIsFocused()

    middleEnabled = true
    waitForIdle()
    first.performClick()
    first.assertIsFocused()
    first.performImeAction()
    second.assertIsFocused()
    second.performImeAction()
    third.assertIsFocused()

    lastEnabled = false
    waitForIdle()
    assertEquals(ImeAction.Done, second.imeAction())

    lastEnabled = true
    waitForIdle()
    assertEquals(ImeAction.Next, second.imeAction())
  }

  @Test
  fun searchFieldWithoutOnSearchClosesFocusOnSoftAndHardwareEnter() = runComposeUiTest {
    setContent {
      Box(Modifier.size(400.dp, 600.dp)) {
        GlorianaTheme(WidthClass.Compact) {
          WindowFocusHost { host ->
            FormScope {
              Column(Modifier.fillMaxSize().then(host)) {
                GlorianaTextField(
                  value = "query",
                  onValueChange = {},
                  keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                  modifier = Modifier.testTag("search"),
                )
              }
            }
          }
        }
      }
    }
    waitForIdle()

    val search = onNodeWithTag("search")
    assertEquals(ImeAction.Search, search.imeAction())

    search.performClick()
    search.assertIsFocused()
    search.performImeAction()
    search.assertIsNotFocused()

    search.performClick()
    search.assertIsFocused()
    search.performKeyInput { pressKey(Key.Enter) }
    search.assertIsNotFocused()
  }

  @Test
  fun imeClosingImmediatelyAfterFocusNextClearsFocusAfterHandoffBound() = runComposeUiTest {
    var rawImeVisible by mutableStateOf(false)
    setContent {
      Box(Modifier.size(400.dp, 600.dp)) {
        GlorianaTheme(WidthClass.Compact) {
          WindowFocusHost { host ->
            CompositionLocalProvider(LocalImeVisible provides rawImeVisible) {
              FormScope {
                Column(Modifier.fillMaxSize().then(host)) {
                  GlorianaTextField(value = "first", onValueChange = {}, modifier = Modifier.testTag("first"))
                  GlorianaTextField(value = "second", onValueChange = {}, modifier = Modifier.testTag("second"))
                }
              }
            }
          }
        }
      }
    }
    waitForIdle()

    val first = onNodeWithTag("first")
    val second = onNodeWithTag("second")

    first.performClick()
    first.assertIsFocused()
    rawImeVisible = true
    waitForIdle()

    mainClock.autoAdvance = false
    first.performImeAction()
    mainClock.advanceTimeByFrame()
    second.assertIsFocused()

    rawImeVisible = false
    mainClock.advanceTimeByFrame()
    second.assertIsFocused()

    mainClock.advanceTimeBy(300)
    mainClock.advanceTimeByFrame()
    second.assertIsNotFocused()
  }

  @Test
  fun transientImeDipDuringFocusNextKeepsFocusAndLaterCloseClearsImmediately() = runComposeUiTest {
    var rawImeVisible by mutableStateOf(false)
    setContent {
      Box(Modifier.size(400.dp, 600.dp)) {
        GlorianaTheme(WidthClass.Compact) {
          WindowFocusHost { host ->
            CompositionLocalProvider(LocalImeVisible provides rawImeVisible) {
              FormScope {
                Column(Modifier.fillMaxSize().then(host)) {
                  GlorianaTextField(value = "first", onValueChange = {}, modifier = Modifier.testTag("first"))
                  GlorianaTextField(value = "second", onValueChange = {}, modifier = Modifier.testTag("second"))
                }
              }
            }
          }
        }
      }
    }
    waitForIdle()

    val first = onNodeWithTag("first")
    val second = onNodeWithTag("second")

    first.performClick()
    first.assertIsFocused()
    rawImeVisible = true
    waitForIdle()

    mainClock.autoAdvance = false
    first.performImeAction()
    mainClock.advanceTimeByFrame()
    second.assertIsFocused()

    rawImeVisible = false
    mainClock.advanceTimeBy(20)
    second.assertIsFocused()

    rawImeVisible = true
    mainClock.advanceTimeBy(20)
    second.assertIsFocused()

    rawImeVisible = false
    mainClock.advanceTimeByFrame()
    second.assertIsNotFocused()
  }

  @Test
  fun overlappingFocusNextHandoffsKeepFocusUntilAllDipsSettle() = runComposeUiTest {
    var rawImeVisible by mutableStateOf(false)
    setContent {
      Box(Modifier.size(400.dp, 600.dp)) {
        GlorianaTheme(WidthClass.Compact) {
          WindowFocusHost { host ->
            CompositionLocalProvider(LocalImeVisible provides rawImeVisible) {
              FormScope {
                Column(Modifier.fillMaxSize().then(host)) {
                  GlorianaTextField(value = "first", onValueChange = {}, modifier = Modifier.testTag("first"))
                  GlorianaTextField(value = "second", onValueChange = {}, modifier = Modifier.testTag("second"))
                  GlorianaTextField(value = "third", onValueChange = {}, modifier = Modifier.testTag("third"))
                }
              }
            }
          }
        }
      }
    }
    waitForIdle()

    val first = onNodeWithTag("first")
    val second = onNodeWithTag("second")
    val third = onNodeWithTag("third")

    first.performClick()
    first.assertIsFocused()
    rawImeVisible = true
    waitForIdle()

    mainClock.autoAdvance = false
    first.performImeAction()
    mainClock.advanceTimeByFrame()
    second.assertIsFocused()

    rawImeVisible = false
    mainClock.advanceTimeBy(15)
    second.performImeAction()
    mainClock.advanceTimeByFrame()
    third.assertIsFocused()

    rawImeVisible = true
    mainClock.advanceTimeBy(15)
    third.assertIsFocused()

    rawImeVisible = false
    mainClock.advanceTimeBy(15)
    third.assertIsFocused()

    rawImeVisible = true
    mainClock.advanceTimeBy(15)
    third.assertIsFocused()

    rawImeVisible = false
    mainClock.advanceTimeByFrame()
    third.assertIsNotFocused()
  }
}
