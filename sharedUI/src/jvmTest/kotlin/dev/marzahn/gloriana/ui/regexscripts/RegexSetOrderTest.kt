package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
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
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.reorder_move_row
import dev.marzahn.gloriana.ui.testing.strikeWithinTheFrame
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.testing.withManualClock
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

private const val WATCHED_FRAMES = 30

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class RegexSetOrderTest {
  private class Row(val name: String) {
    val id: Uuid = UuidV7IdFactory.newId()
    val handle = text(Res.string.reorder_move_row, name)
  }

  private val alpha = Row("Alpha")
  private val beta = Row("Beta")
  private val setId = UuidV7IdFactory.newId()

  private fun nameOf(id: Uuid) = listOf(alpha, beta).single { it.id == id }.name

  private fun ComposeUiTest.handleOf(row: Row) = onNodeWithContentDescription(row.handle)

  private fun ComposeUiTest.shownOrder(): List<String> =
    listOf(alpha, beta).sortedBy { handleOf(it).fetchSemanticsNode().positionInRoot.y }.map { it.name }

  private fun ComposeUiTest.assertEveryFrameShows(order: List<String>) = repeat(WATCHED_FRAMES) {
    mainClock.advanceTimeByFrame()
    assertEquals(order, shownOrder())
  }

  private fun assertAMoveHoldsUntilTheNextStoredOrder(
    list: @Composable (order: List<Uuid>, onReorder: (List<Uuid>) -> Unit) -> Unit,
  ) = runComposeUiTest {
    val before = listOf(alpha.id, beta.id)
    var stored by mutableStateOf(before)
    var asked = before
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        CompositionLocalProvider(LocalShellNavigator provides rememberShellNavigator(Destination.Library)) {
          Box(Modifier.size(400.dp, 840.dp)) { list(stored) { asked = it } }
        }
      }
    }
    handleOf(alpha).performScrollTo().requestFocus().performKeyInput {
      pressKey(Key.Spacebar)
      pressKey(Key.DirectionDown)
    }

    withManualClock {
      handleOf(alpha).performKeyInput { strikeWithinTheFrame(Key.Spacebar) }
      assertEveryFrameShows(listOf("Beta", "Alpha"))
      assertEquals(listOf(beta.id, alpha.id), asked)
      stored = asked
      assertEveryFrameShows(listOf("Beta", "Alpha"))
    }

    stored = before
    waitForIdle()
    assertEquals(listOf("Alpha", "Beta"), shownOrder())
  }

  @Test
  fun `a moved replacement stays in its new place while the set takes the new order`() =
    assertAMoveHoldsUntilTheNextStoredOrder { order, onReorder ->
      val scripts = order.map { blankRegexScript(it).copy(scriptName = nameOf(it), findRegex = "/a/g") }
      val set = RegexSet(setId, "Formatting", scripts)
      RegexSetPageContent(
        state = RegexSetPageState.Shown(RegexSetRoute(setId), set, chatCount = 0, RegexSetSession()),
        actions = RegexSetPageActions(
          onIntent = { intent ->
            val edit = (intent as? RegexSetIntent.Edit)?.edit
            if (edit is RegexSetEdit.ReorderScripts) onReorder(edit.orderedIds)
          },
        ),
      )
    }

  @Test
  fun `a moved Regex set stays in its new place while the chat takes the new order`() =
    assertAMoveHoldsUntilTheNextStoredOrder { order, onReorder ->
      Column {
        ChatRegexSetsListContent(
          attached = order.map { RegexSet(it, nameOf(it)) },
          failure = null,
          onBack = {},
          onAttach = {},
          onEdit = {},
          onDetach = {},
          onReorder = onReorder,
        )
      }
    }
}
