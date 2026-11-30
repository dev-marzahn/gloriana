package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.storage.MoveResult
import dev.marzahn.gloriana.logic.storage.Place
import dev.marzahn.gloriana.logic.storage.Reordering
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.ReorderControl
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val KIND = "rows"

@OptIn(ExperimentalTestApi::class)
class ReorderableListTest {
  private object NeverMoves : Reordering {
    override suspend fun move(id: Uuid, to: Place): MoveResult = awaitCancellation()
  }

  private val ids = List(2) { Uuid.random() }

  private val identity = RowIdentity<Uuid>(id = { it }, name = { it.toString() })

  @Composable
  private fun rememberMoves(): UserOrderMoves<Uuid> {
    val scope = rememberCoroutineScope()
    return remember { UserOrderMoves(scope, NeverMoves, MutableStateFlow(ids)) { it } }
  }

  @Composable
  private fun Shown(content: @Composable () -> Unit) {
    GlorianaTheme(WidthClass.of(1200.dp)) {
      CompositionLocalProvider(LocalShellNavigator provides rememberShellNavigator(Destination.Library), content)
    }
  }

  @Test
  fun reorderingGoesOnWhileAnyRowShowsAndEndsWhenTheListHasNoRows() = runComposeUiTest {
    var rows by mutableStateOf(ids)
    var list: ReorderableList? = null
    var control: ReorderControl? = null
    setContent {
      Shown {
        val shown = rememberReorderableList(rememberMoves()) { it }
        list = shown
        control = shown.control(KIND, rows.size)
        ReorderableColumn(shown, rows, identity, PaddingValues()) {
          reorderableRows { row, _ -> Text(row.toString()) }
        }
      }
    }

    runOnIdle { checkNotNull(control).onStart() }
    rows = ids.take(1)
    runOnIdle { assertTrue(assertNotNull(control).active) }
    rows = emptyList()
    runOnIdle { assertNull(control) }
    rows = ids

    runOnIdle { assertFalse(checkNotNull(list).active) }
  }

  @Test
  fun aRowIsFoundAfterEveryItemListedAboveIt() = runComposeUiTest {
    var list: ReorderableList? = null
    setContent {
      Shown {
        val shown = rememberReorderableList(rememberMoves()) { it }
        list = shown
        ReorderableColumn(shown, ids, identity, PaddingValues()) {
          stickyHeader(key = "header") { Text("header") }
          item(key = "note") { Text("note") }
          items(1, key = { "line" }) { Text("line") }
          reorderableRows { row, _ -> Text(row.toString()) }
        }
      }
    }

    runOnIdle { assertEquals(listOf(3, 4), ids.map(checkNotNull(list)::indexOf)) }
  }

  @Test
  fun theRowsAreListedOnceEachTimeTheListIsLaidOut() = runComposeUiTest {
    var listings = 0
    var rows by mutableStateOf(ids)
    setContent {
      Shown {
        val list = rememberReorderableList(rememberMoves()) { it }
        ReorderableColumn(list, rows, identity, PaddingValues()) {
          listings++
          reorderableRows { row, _ -> Text(row.toString()) }
        }
      }
    }
    runOnIdle { listings = 0 }

    rows = ids.reversed()

    runOnIdle { assertEquals(1, listings) }
  }
}
