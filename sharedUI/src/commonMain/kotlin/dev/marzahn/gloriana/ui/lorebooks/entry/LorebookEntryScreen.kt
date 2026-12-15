package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.ui.lorebooks.KnownTags
import dev.marzahn.gloriana.ui.components.BackButtonShown
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.components.UnsavedEdits
import dev.marzahn.gloriana.ui.lorebooks.LorebookEdit
import dev.marzahn.gloriana.ui.lorebooks.LorebookEntryRoute
import dev.marzahn.gloriana.ui.lorebooks.LorebookIntent
import dev.marzahn.gloriana.ui.lorebooks.LorebookPageState
import dev.marzahn.gloriana.ui.lorebooks.LorebookSaveButton
import dev.marzahn.gloriana.ui.lorebooks.LorebookSaveNote
import dev.marzahn.gloriana.ui.lorebooks.entriesInSendOrder
import dev.marzahn.gloriana.ui.lorebooks.entryName
import dev.marzahn.gloriana.ui.lorebooks.rememberLorebookPage
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.resources.lorebook_entry_more
import dev.marzahn.gloriana.ui.resources.lorebook_entry_new
import dev.marzahn.gloriana.ui.resources.lorebook_entry_not_saved_in
import dev.marzahn.gloriana.ui.resources.lorebook_entry_place_of
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun LorebookEntryScreen(route: LorebookEntryRoute, modifier: Modifier = Modifier) {
  val viewModel = rememberLorebookPage(route)
  val characters: FilterCharactersViewModel = koinViewModel()
  val navigator = LocalShellNavigator.current
  LaunchedEffect(viewModel) { viewModel.focusName.collect { navigator.pop(route.from.destination) } }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val knownTags by viewModel.knownTags.collectAsStateWithLifecycle()
  val filterCharacters by characters.characters.collectAsStateWithLifecycle()
  val page = state as? LorebookPageState.Shown
  val entry = page?.draft?.entries?.firstOrNull { it.id == route.entryId }
  LorebookEntryContent(
    page?.let { shown -> entry?.let { EntryPage(shown, it) } },
    EntryPageActions(
      onLeave = { navigator.pop(route.from.destination) },
      onIntent = viewModel::on,
      filterCharacters = filterCharacters,
      knownTags = knownTags,
    ),
    modifier,
  )
}

internal class EntryPage(val lorebookPage: LorebookPageState.Shown, val entry: LorebookEntry) {
  val lorebookName: String get() = lorebookPage.shownName

  val isNew: Boolean get() = entry.id !in lorebookPage.storedEntryIds

  val place: Int get() = lorebookPage.draft.entriesInSendOrder.indexOfFirst { it.id == entry.id } + 1

  val entries: Int get() = lorebookPage.draft.entries.size

  val unsavedEdits: UnsavedEdits
    get() = if (lorebookPage.session.unsaved == null) UnsavedEdits.Dropped else UnsavedEdits.Held
}

internal class EntryPageActions(
  val knownTags: KnownTags,
  val onLeave: () -> Unit = {},
  val onIntent: (LorebookIntent) -> Unit = {},
  val filterCharacters: FilterCharacters = FilterCharacters.Reading,
)

@Composable
internal fun LorebookEntryContent(page: EntryPage?, actions: EntryPageActions, modifier: Modifier = Modifier) {
  val numbers = page?.let { rememberEntryNumbers(it.entry.id, it.entry.fields, it.unsavedEdits) }
  val leave = {
    if (page == null || numbers == null || numbers.check(page.entry.fields)) actions.onLeave()
  }
  NavigationBackHandler(
    state = rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = page != null && numbers?.anyBad(page.entry.fields) == true,
    onBackCompleted = { leave() },
  )
  DetailPage(PageBack(page?.lorebookName.orEmpty(), leave, BackButtonShown.OnEveryWidth), modifier) {
    if (page == null || numbers == null) {
      DetailSkeleton(SkeletonHeader.None, buttons = 1)
    } else {
      EntryPageBody(page, numbers, actions)
    }
  }
}

@Composable
private fun EntryPageBody(page: EntryPage, numbers: EntryNumbers, actions: EntryPageActions) {
  val entry = page.entry
  val input = EntryInput(entry.id, entry.fields, numbers) { actions.onIntent(LorebookIntent.Edit(it)) }
  var unfolded by rememberSaveable(entry.id) { mutableStateOf(false) }
  LaunchedEffect(numbers.unfoldAsked) {
    if (numbers.unfoldAsked) {
      unfolded = true
      numbers.unfoldAsked = false
    }
  }
  EntryHeader(page, onDelete = { actions.onIntent(LorebookIntent.Edit(LorebookEdit.DeleteEntry(entry.id))) })
  LorebookSaveButton(page.lorebookPage, actions.onIntent, beforeSave = { numbers.check(entry.fields) })
  LorebookSaveNote(page.lorebookPage)
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s24)) {
    WhenSentPanel(input)
    TextPanel(input)
    WhereItGoesPanel(input)
    Column(
      Modifier.animateContentSize(GlorianaTheme.motion.standard.tween()),
      verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s24),
    ) {
      MoreSettingsFold(unfolded, { unfolded = !unfolded })
      if (unfolded) OtherSettings(input, actions.filterCharacters, actions.knownTags)
    }
  }
}

@Composable
private fun EntryHeader(page: EntryPage, onDelete: () -> Unit) {
  val name = entryName(page.entry.fields)
  val shownName = when {
    !name.isPlaceholder -> PageName.Named(name.text)
    page.isNew -> PageName.Unnamed(stringResource(Res.string.lorebook_entry_new))
    else -> PageName.Unnamed(name.text)
  }
  val intro = if (page.isNew) {
    stringResource(Res.string.lorebook_entry_not_saved_in, page.lorebookName)
  } else {
    stringResource(Res.string.lorebook_entry_place_of, page.place, page.entries, page.lorebookName)
  }
  DetailHeader(
    name = shownName,
    meta = {
      Text(intro, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
    },
    actions = {
      GlorianaMoreMenu(
        stringResource(Res.string.lorebook_entry_more),
        listOf(MenuItem(stringResource(Res.string.delete), Res.drawable.ic_delete, onDelete)),
      )
    },
  )
}
