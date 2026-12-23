package dev.marzahn.gloriana.ui.itempages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.personas.PersonaPageActions
import dev.marzahn.gloriana.ui.personas.PersonaPageContent
import dev.marzahn.gloriana.ui.personas.PersonaPageState
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.personas.PersonaSession
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class FocusOnceWhenNewTest {
  @Test
  fun focusesOnceWhenNewAndSkipsReturnAndSaved() = runComposeUiTest {
    var onPage by mutableStateOf(true)
    var isNew by mutableStateOf(true)
    setContent {
      val holder = rememberSaveableStateHolder()
      if (onPage) {
        holder.SaveableStateProvider("item") {
          val focus = remember { FocusRequester() }
          FocusOnceWhenNew(isNew, focus)
          BasicTextField(rememberTextFieldState(), Modifier.focusRequester(focus))
        }
      }
    }

    waitForIdle()
    assertTrue(onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty())

    onPage = false
    waitForIdle()

    onPage = true
    waitForIdle()
    assertTrue(onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isEmpty())

    isNew = false
    waitForIdle()
    assertTrue(onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun doesNotFocusWhenSaved() = runComposeUiTest {
    setContent {
      val focus = remember { FocusRequester() }
      FocusOnceWhenNew(isNew = false, focus = focus)
      BasicTextField(rememberTextFieldState(), Modifier.focusRequester(focus))
    }

    waitForIdle()
    assertTrue(onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun returningToANewPersonaPageDoesNotRefocusName() = runComposeUiTest {
    var onPage by mutableStateOf(true)
    val state = PersonaPageState.Shown(
      route = PersonaRoute.New(Opening(Uuid.random())),
      stored = null,
      session = PersonaSession(),
      isDefault = false,
      showDefaultMark = false,
      lorebooks = emptyList(),
      avatarPath = null,
    )
    setContent {
      val holder = rememberSaveableStateHolder()
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(400.dp, 760.dp)) {
          if (onPage) {
            holder.SaveableStateProvider("persona") {
              PersonaPageContent(
                state = state,
                actions = PersonaPageActions(onBack = {}, onIntent = {}, onAvatar = {}, onChooseAvatar = {}),
                nameFocus = remember { FocusRequester() },
              )
            }
          }
        }
      }
    }

    waitForIdle()
    assertTrue(onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty())

    onPage = false
    waitForIdle()

    onPage = true
    waitForIdle()
    assertTrue(onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isEmpty())
  }
}
