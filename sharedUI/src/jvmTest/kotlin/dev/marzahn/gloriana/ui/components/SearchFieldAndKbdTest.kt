package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SearchFieldAndKbdTest {
  @Test
  fun searchFieldShowsClearOnlyWhenNonEmptyAndEscapeClearsThenBlurs() = runComposeUiTest {
    var query by mutableStateOf("")
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        SearchField(query = query, onQueryChange = { query = it }, placeholder = "Search 3 Characters")
      }
    }
    val field = onNodeWithTag(SEARCH_FIELD_TEST_TAG)
    field.assertHeightIsEqualTo(ElizabethTokens.targetTouch)
    onNodeWithContentDescription("Clear search").assertDoesNotExist()

    query = "lyra"
    waitForIdle()
    onNodeWithContentDescription("Clear search").assertExists()

    field.requestFocus()
    waitForIdle()
    field.assertIsFocused()
    field.performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    assertEquals("", query)
    field.assertIsFocused()

    field.performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    field.assertIsNotFocused()
  }

  @Test
  fun typingAndClearingMoveNothingOnCompact() = assertTypingAndClearingMoveNothing(WidthClass.Compact)

  @Test
  fun typingAndClearingMoveNothingInAListPane() = assertTypingAndClearingMoveNothing(WidthClass.Expanded)

  private fun assertTypingAndClearingMoveNothing(widthClass: WidthClass) = runComposeUiTest {
    var query by mutableStateOf("")
    setContent {
      GlorianaTheme(widthClass) {
        Column {
          SearchField(
            query = query,
            onQueryChange = { query = it },
            placeholder = "Search 3 Characters",
            shortcutHint = searchShortcutHint(),
          )
          Box(Modifier.testTag("below").size(ElizabethTokens.targetTouch))
        }
      }
    }
    val field = onNodeWithTag(SEARCH_FIELD_TEST_TAG)
    val below = onNodeWithTag("below")
    val emptyFieldBounds = field.getBoundsInRoot()
    val belowEmptyFieldBounds = below.getBoundsInRoot()

    field.performTextInput("lyra")
    waitForIdle()
    val clear = onNodeWithContentDescription("Clear search").assertExists()
    assertEquals(emptyFieldBounds, field.getBoundsInRoot())
    assertEquals(belowEmptyFieldBounds, below.getBoundsInRoot())

    clear.performClick()
    waitForIdle()
    clear.assertDoesNotExist()
    assertEquals(emptyFieldBounds, field.getBoundsInRoot())
    assertEquals(belowEmptyFieldBounds, below.getBoundsInRoot())
  }

  @Test
  fun searchFieldOmitsShortcutHintByDefaultOnExpanded() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        SearchField(query = "", onQueryChange = {}, placeholder = "Search 3 Characters")
      }
    }
    onNodeWithText("/").assertDoesNotExist()
    onNode(SemanticsMatcher.keyIsDefined(KeyShortcuts)).assertDoesNotExist()
  }

  @Test
  fun expandedSearchFieldExposesSlashShortcutAndFadesHintOnFocus() = runComposeUiTest {
    var query by mutableStateOf("")
    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        SearchField(
          query = query,
          onQueryChange = { query = it },
          placeholder = "Search 3 Characters",
          shortcutHint = searchShortcutHint(),
        )
      }
    }
    val field = onNodeWithTag(SEARCH_FIELD_TEST_TAG)
    onNode(SemanticsMatcher.expectValue(KeyShortcuts, "/")).assertExists()
    onNodeWithText("/").assertExists()

    field.requestFocus()
    waitForIdle()
    onNodeWithText("/").assertDoesNotExist()

    query = "abc"
    waitForIdle()
    onNodeWithContentDescription("Clear search").performClick()
    waitForIdle()
    assertEquals("", query)
  }

  @Test
  fun kbdIsAtLeastAsWideAsTallAndSpeaksModifierNames() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        Kbd(Kbd.Modifier("⌘", spokenName = "Command"), Modifier.testTag("cmd"))
      }
    }
    val bounds = onNodeWithTag("cmd").getBoundsInRoot()
    val width = bounds.right - bounds.left
    val height = bounds.bottom - bounds.top
    assertTrue(width >= height, "Kbd width $width should be >= height $height")
    onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Command"))).assertExists()
  }
}
