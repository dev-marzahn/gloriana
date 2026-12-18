package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class RegexSetReviewBlockersTest {
  @Test
  fun r1b1_chatPencilPushesRegexSetOntoChatsDestination() = runComposeUiTest {
    val setId = UuidV7IdFactory.newId()
    val set = RegexSet(id = setId, name = "Status UI")
    lateinit var navigator: dev.marzahn.gloriana.ui.navigation.ShellNavigator
    var leftPanel = false

    setContent {
      navigator = rememberShellNavigator(Destination.Chats)
      GlorianaTheme(widthClass = WidthClass.of(400.dp)) {
        CompositionLocalProvider(LocalShellNavigator provides navigator) {
          Box(Modifier.size(400.dp, 840.dp)) {
            Column {
              ChatRegexSetsListContent(
                attached = listOf(set),
                failure = null,
                onBack = {},
                onAttach = {},
                onEdit = { id ->
                  leftPanel = true
                  navigator.openRegexSetFromChat(id)
                },
                onDetach = {},
                onReorder = {},
              )
            }
          }
        }
      }
    }

    onNodeWithContentDescription("Edit Status UI").performClick()
    assertTrue(leftPanel)
    assertTrue(
      navigator.stack(Destination.Chats).any { it == RegexSetRoute(setId, RegexSetPageFrom.Chat) },
      "Expected RegexSetRoute(Chat) on Destination.Chats, but Chats stack was ${navigator.stack(Destination.Chats)}",
    )
    assertTrue(
      navigator.stack(Destination.Library).none { it is RegexSetRoute },
      "Expected Destination.Library not to receive RegexSetRoute",
    )
  }

  @Test
  fun r1b1_chatOpenedRegexSetShowsChatBackLabel() = runComposeUiTest {
    val set = RegexSet(id = UuidV7IdFactory.newId(), name = "Status UI")
    val state = RegexSetPageState.Shown(RegexSetRoute(set.id, RegexSetPageFrom.Chat), set, 0, RegexSetSession())

    setContent {
      val navigator = rememberShellNavigator(Destination.Chats)
      GlorianaTheme(widthClass = WidthClass.of(400.dp)) {
        CompositionLocalProvider(LocalShellNavigator provides navigator) {
          Box(Modifier.size(400.dp, 840.dp)) {
            RegexSetPageContent(state = state, actions = RegexSetPageActions())
          }
        }
      }
    }

    onNodeWithText("Chat").assertExists()
  }

  @Test
  fun r1b2_twoStepReorderSavesFinalOrderEvenBeforeDbReEmits() = runComposeUiTest {
    val setA = RegexSet(id = UuidV7IdFactory.newId(), name = "Alpha")
    val setB = RegexSet(id = UuidV7IdFactory.newId(), name = "Beta")
    val setC = RegexSet(id = UuidV7IdFactory.newId(), name = "Gamma")
    val committed = mutableListOf<List<Uuid>>()

    setContent {
      val navigator = rememberShellNavigator(Destination.Chats)
      GlorianaTheme(widthClass = WidthClass.of(400.dp)) {
        CompositionLocalProvider(LocalShellNavigator provides navigator) {
          Box(Modifier.size(400.dp, 840.dp)) {
            Column {
              ChatRegexSetsListContent(
                attached = listOf(setA, setB, setC),
                failure = null,
                onBack = {},
                onAttach = {},
                onEdit = {},
                onDetach = {},
                onReorder = { committed += it },
              )
            }
          }
        }
      }
    }

    onNodeWithContentDescription("Move Alpha")
      .requestFocus()
      .performKeyInput {
        pressKey(Key.Spacebar)
        pressKey(Key.DirectionDown)
        pressKey(Key.DirectionDown)
        pressKey(Key.Spacebar)
      }
    assertEquals(listOf(listOf(setB.id, setC.id, setA.id)), committed)
  }

  @Test
  fun r2_twoQuickStepMovesSaveFinalOrderBeforeDbReEmits() = runComposeUiTest {
    val setA = RegexSet(id = UuidV7IdFactory.newId(), name = "Alpha")
    val setB = RegexSet(id = UuidV7IdFactory.newId(), name = "Beta")
    val setC = RegexSet(id = UuidV7IdFactory.newId(), name = "Gamma")
    val committed = mutableListOf<List<Uuid>>()

    setContent {
      val navigator = rememberShellNavigator(Destination.Chats)
      GlorianaTheme(widthClass = WidthClass.of(400.dp)) {
        CompositionLocalProvider(LocalShellNavigator provides navigator) {
          Box(Modifier.size(400.dp, 840.dp)) {
            Column {
              ChatRegexSetsListContent(
                attached = listOf(setA, setB, setC),
                failure = null,
                onBack = {},
                onAttach = {},
                onEdit = {},
                onDetach = {},
                onReorder = { committed += it },
              )
            }
          }
        }
      }
    }

    onNodeWithContentDescription("Move Alpha").performCustomAccessibilityActionWithLabel("Move down")
    onNodeWithContentDescription("Move Alpha").performCustomAccessibilityActionWithLabel("Move down")
    assertEquals(
      listOf(listOf(setB.id, setA.id, setC.id), listOf(setB.id, setC.id, setA.id)),
      committed,
    )
  }

  @Test
  fun r1b3_replacementDragHandleHasCanonicalRoleFocusAndKeyboardMove() = runComposeUiTest {
    val first = blankRegexScript(UuidV7IdFactory.newId()).copy(scriptName = "First", findRegex = "/a/g")
    val second = blankRegexScript(UuidV7IdFactory.newId()).copy(scriptName = "Second", findRegex = "/b/g")
    val set = RegexSet(id = UuidV7IdFactory.newId(), name = "Set", scripts = listOf(first, second))
    var reordered: RegexSetEdit.ReorderScripts? = null
    val state = RegexSetPageState.Shown(RegexSetRoute(set.id), set, 0, RegexSetSession())

    setContent {
      val navigator = rememberShellNavigator(Destination.Library)
      GlorianaTheme(widthClass = WidthClass.of(400.dp)) {
        CompositionLocalProvider(LocalShellNavigator provides navigator) {
          Box(Modifier.size(400.dp, 840.dp)) {
            RegexSetPageContent(
              state = state,
              actions = RegexSetPageActions(
                onIntent = { intent ->
                  if (intent is RegexSetIntent.Edit && intent.edit is RegexSetEdit.ReorderScripts) {
                    reordered = intent.edit
                  }
                },
              ),
            )
          }
        }
      }
    }

    onNodeWithContentDescription("Move First")
      .performScrollTo()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
      .assert(isFocusable())
      .requestFocus()
      .performKeyInput {
        pressKey(Key.Spacebar)
        pressKey(Key.DirectionDown)
        pressKey(Key.Spacebar)
      }
    assertEquals(listOf(second.id, first.id), reordered?.orderedIds)
  }
}
