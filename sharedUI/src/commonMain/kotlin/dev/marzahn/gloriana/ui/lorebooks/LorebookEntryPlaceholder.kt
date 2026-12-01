package dev.marzahn.gloriana.ui.lorebooks

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.new_lorebook
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LorebookEntryPlaceholder(route: LorebookEntryRoute) {
  val viewModel = rememberLorebookPage(route)
  val navigator = LocalShellNavigator.current
  val state by viewModel.state.collectAsStateWithLifecycle()
  val page = state as? LorebookPageState.Shown ?: return
  val lorebookName = page.shownName.ifEmpty { stringResource(Res.string.new_lorebook) }
  DetailPage(PageBack(lorebookName, { navigator.pop(Destination.Library) })) {
    page.draft.entries.firstOrNull { it.id == route.entryId }?.let { entry ->
      val name = entryName(entry.fields)
      val colors = GlorianaTheme.colors
      Text(
        name.text,
        style = GlorianaTheme.type.material.headlineLarge,
        color = if (name.isPlaceholder) colors.textSubtle else colors.text,
      )
    }
    LorebookSaveButton(page, viewModel::on)
    LorebookSaveNote(page)
  }
}
