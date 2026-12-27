package dev.marzahn.gloriana.ui.lorebooks.attach

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.attach_detach
import dev.marzahn.gloriana.ui.resources.edit_item
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ChatLorebookRowTest {
  @Test
  fun onAWideWindowThePencilAndDetachShareOneCentreLine() = runComposeUiTest {
    val harbor = LorebookItem(Uuid.random(), "Harbor town", global = false, entryCount = 2)
    setContent {
      GlorianaTheme(WidthClass.Expanded) { ChatLorebookRow(harbor, onEdit = {}, onDetach = {}) }
    }

    val pencil = centreLineOf(getString(Res.string.edit_item, harbor.name))
    val detach = centreLineOf(getString(Res.string.attach_detach, harbor.name))

    assertOn(detach, pencil, "the pencil's centre line")
  }

  private fun ComposeUiTest.centreLineOf(description: String): Dp {
    val bounds = onNodeWithContentDescription(description).getBoundsInRoot()
    return (bounds.top + bounds.bottom) / 2
  }
}
