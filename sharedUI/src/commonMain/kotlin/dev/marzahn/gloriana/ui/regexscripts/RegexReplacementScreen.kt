package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.regexscripts.FindRegexProblem
import dev.marzahn.gloriana.logic.regexscripts.FindRegexValidation
import dev.marzahn.gloriana.logic.regexscripts.FindRegexValidator
import dev.marzahn.gloriana.logic.regexscripts.export.regexScriptExportName
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.ui.components.BackButtonShown
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.deleteMenuItem
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.PinnedActions
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SavedFileType
import dev.marzahn.gloriana.ui.files.proposedFileName
import dev.marzahn.gloriana.ui.files.rememberFileSaver
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.new_regex_set
import dev.marzahn.gloriana.ui.resources.regex_replacement_more
import dev.marzahn.gloriana.ui.resources.regex_replacement_new
import dev.marzahn.gloriana.ui.resources.regex_replacement_not_saved_in
import dev.marzahn.gloriana.ui.resources.regex_replacement_place_of
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

internal enum class ReplacementField { Name, Find, MinDepth, MaxDepth }

internal data class ReplacementErrors(
  val nameMissing: Boolean = false,
  val findMissing: Boolean = false,
  val badFindProblem: FindRegexProblem? = null,
  val minDepthInvalid: Boolean = false,
  val maxDepthInvalid: Boolean = false,
  val maxUnderMin: Boolean = false,
) {
  val firstBadField: ReplacementField?
    get() = when {
      nameMissing -> ReplacementField.Name
      findMissing || badFindProblem != null -> ReplacementField.Find
      minDepthInvalid -> ReplacementField.MinDepth
      maxDepthInvalid || maxUnderMin -> ReplacementField.MaxDepth
      else -> null
    }
}

internal class ReplacementPage(
  val setPage: RegexSetPageState.Shown,
  val script: RegexScript,
) {
  val isNew: Boolean get() = script.id !in setPage.storedScriptIds

  val place: Int get() = setPage.draft.scripts.indexOfFirst { it.id == script.id } + 1

  val total: Int get() = setPage.draft.scripts.size
}

@Composable
internal fun RegexReplacementScreen(route: RegexReplacementRoute, modifier: Modifier = Modifier) {
  val viewModel = rememberRegexSetPage(route)
  val validator: FindRegexValidator = koinInject()
  val navigator = LocalShellNavigator.current
  val destination = route.from.destination
  LaunchedEffect(viewModel, destination) {
    viewModel.saveRefused.collect { refusal ->
      if (refusal is RegexSetSaveRefusal.NoSetName) navigator.pop(destination)
    }
  }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val shown = state as? RegexSetPageState.Shown
  val script = shown?.draft?.scripts?.firstOrNull { it.id == route.scriptId }
  val saver = rememberFileSaver { target ->
    viewModel.on(RegexSetIntent.ExportScript(route.scriptId, target))
  }
  val page = shown?.let { s -> script?.let { ReplacementPage(s, it) } }
  RegexReplacementContent(
    page = page,
    onLeave = { navigator.pop(destination) },
    onIntent = viewModel::on,
    scriptNow = { viewModel.scriptNow(route.scriptId) },
    validateFind = validator::validate,
    onExport = {
      script?.let {
        val fileName = proposedFileName(regexScriptExportName(it.scriptName), SavedFileType.Json)
        saver.choose(fileName, SavedFileType.Json)
      }
    },
    modifier = modifier,
  )
}

@Composable
internal fun RegexReplacementContent(
  page: ReplacementPage?,
  onLeave: () -> Unit,
  onIntent: (RegexSetIntent) -> Unit,
  scriptNow: () -> RegexScript?,
  validateFind: suspend (String) -> FindRegexValidation,
  onExport: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val setTitle = page?.setPage?.shownName?.ifEmpty { stringResource(Res.string.new_regex_set) }.orEmpty()
  val back = PageBack(setTitle, onLeave, BackButtonShown.OnEveryWidth)
  if (page == null) {
    DetailPage(back, modifier) {
      DetailSkeleton(SkeletonHeader.None, buttons = 1)
    }
  } else {
    ReplacementDetailPage(page, setTitle, back, onLeave, onIntent, scriptNow, validateFind, onExport, modifier)
  }
}

private data class RegexReplacementNoticeKey(
  val notSaved: SaveFailure? = null,
  val export: ExportState? = null,
) {
  companion object {
    fun shownOn(page: ReplacementPage): RegexReplacementNoticeKey? =
      RegexReplacementNoticeKey(page.setPage.session.notSaved, page.setPage.export)
        .takeUnless { it == RegexReplacementNoticeKey() }
  }
}

@Composable
private fun ReplacementDetailPage(
  page: ReplacementPage,
  setTitle: String,
  back: PageBack,
  onLeave: () -> Unit,
  onIntent: (RegexSetIntent) -> Unit,
  scriptNow: () -> RegexScript?,
  validateFind: suspend (String) -> FindRegexValidation,
  onExport: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val script = page.script
  val enabled = !page.setPage.session.isSaving
  val scope = rememberCoroutineScope()
  val focusRequesters = remember { ReplacementField.entries.associateWith { FocusRequester() } }
  var minDepthText by rememberSaveable(script.id) { mutableStateOf(script.minDepth?.toString().orEmpty()) }
  var maxDepthText by rememberSaveable(script.id) { mutableStateOf(script.maxDepth?.toString().orEmpty()) }
  var trimText by rememberSaveable(script.id) { mutableStateOf(script.trimStrings.joinToString("\n")) }
  var errors by remember(script.id) { mutableStateOf(ReplacementErrors()) }
  var showTimingPicker by rememberSaveable(script.id) { mutableStateOf(false) }
  val update = { change: ScriptChange -> onIntent(RegexSetIntent.ChangeScript(script.id, change)) }
  DetailPage(
    back = back,
    modifier = modifier,
    header = { ReplacementHeader(page, setTitle) },
    headerActions = { ReplacementMenu(page, enabled, onLeave, onIntent, onExport) },
    pinnedActions = PinnedActions(RegexReplacementNoticeKey.shownOn(page)) {
      RegexSetSaveButton(page.setPage) {
        scope.launch {
          val typed = scriptNow() ?: return@launch
          val checked = validateReplacement(typed, minDepthText, maxDepthText, validateFind)
          errors = checked
          checked.firstBadField?.let { focusRequesters[it]?.requestFocus() } ?: onIntent(RegexSetIntent.Save)
        }
      }
    },
  ) {
    RegexSetSaveNote(page.setPage)
    RegexSetExportNote(page.setPage.export, onExport, { onIntent(RegexSetIntent.DismissExportNote) })
    ReplacementFormPanels(
      script = script,
      trimText = trimText,
      minDepthText = minDepthText,
      maxDepthText = maxDepthText,
      errors = errors,
      enabled = enabled,
      focusRequesters = focusRequesters,
      onUpdate = update,
      onErrorsChange = { change -> errors = change(errors) },
      onTrimChange = { text ->
        trimText = text
        update { it.copy(trimStrings = text.lines().filter(String::isNotEmpty)) }
      },
      onMinChange = { minDepthText = it; applyDepthEdit(script.id, DepthBound.Min, it, onIntent, update) },
      onMaxChange = { maxDepthText = it; applyDepthEdit(script.id, DepthBound.Max, it, onIntent, update) },
      onOpenTiming = { showTimingPicker = true },
    )
  }
  if (showTimingPicker) {
    TimingPickerDialog(
      current = script.timing,
      replacementName = script.scriptName,
      onSelect = { timing -> update { it.withTiming(timing) } },
      onDismiss = { showTimingPicker = false },
    )
  }
}

private fun applyDepthEdit(
  scriptId: Uuid,
  bound: DepthBound,
  text: String,
  onIntent: (RegexSetIntent) -> Unit,
  onUpdate: (ScriptChange) -> Unit,
) {
  val parsed = parseWholeNumberOrNull(text)
  onIntent(RegexSetIntent.SetDepthValidity(scriptId, bound, parsed != null))
  if (parsed != null) {
    onUpdate {
      when (bound) {
        DepthBound.Min -> it.copy(minDepth = parsed.value)
        DepthBound.Max -> it.copy(maxDepth = parsed.value)
      }
    }
  }
}

@Composable
private fun ReplacementFormPanels(
  script: RegexScript,
  trimText: String,
  minDepthText: String,
  maxDepthText: String,
  errors: ReplacementErrors,
  enabled: Boolean,
  focusRequesters: Map<ReplacementField, FocusRequester>,
  onUpdate: (ScriptChange) -> Unit,
  onErrorsChange: ((ReplacementErrors) -> ReplacementErrors) -> Unit,
  onTrimChange: (String) -> Unit,
  onMinChange: (String) -> Unit,
  onMaxChange: (String) -> Unit,
  onOpenTiming: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s24)) {
    FindAndReplacePanel(
      script = script,
      trimText = trimText,
      errors = errors,
      enabled = enabled,
      nameFocus = focusRequesters.getValue(ReplacementField.Name),
      findFocus = focusRequesters.getValue(ReplacementField.Find),
      onUpdate = onUpdate,
      onNameChange = { name ->
        onUpdate { it.copy(scriptName = name) }
        onErrorsChange { it.copy(nameMissing = false) }
      },
      onFindChange = { find ->
        onUpdate { it.copy(findRegex = find) }
        onErrorsChange { it.copy(findMissing = false, badFindProblem = null) }
      },
      onTrimChange = onTrimChange,
    )
    WhereItRunsPanel(script, enabled, onUpdate, onOpenTiming)
    DepthAndMacrosPanel(
      script = script,
      minDepthText = minDepthText,
      maxDepthText = maxDepthText,
      errors = errors,
      enabled = enabled,
      minFocus = focusRequesters.getValue(ReplacementField.MinDepth),
      maxFocus = focusRequesters.getValue(ReplacementField.MaxDepth),
      onMinChange = { text ->
        onMinChange(text)
        onErrorsChange { it.copy(minDepthInvalid = false, maxUnderMin = false) }
      },
      onMaxChange = { text ->
        onMaxChange(text)
        onErrorsChange { it.copy(maxDepthInvalid = false, maxUnderMin = false) }
      },
      onSubstituteChange = { mode -> onUpdate { it.copy(substituteRegex = mode.code) } },
    )
  }
}

@Composable
private fun ReplacementMenu(
  page: ReplacementPage,
  enabled: Boolean,
  onLeave: () -> Unit,
  onIntent: (RegexSetIntent) -> Unit,
  onExport: () -> Unit,
) {
  val items = buildList {
    if (!page.isNew) add(regexExportMenuItem(page.setPage.export, page.setPage.hasChanges, onExport))
    add(
      deleteMenuItem(enabled = enabled, onClick = {
        onIntent(RegexSetIntent.Edit(RegexSetEdit.DeleteScript(page.script.id)))
        onLeave()
      }),
    )
  }
  GlorianaMoreMenu(stringResource(Res.string.regex_replacement_more), items)
}

@Composable
private fun ReplacementHeader(page: ReplacementPage, setTitle: String) {
  val script = page.script
  DetailHeader(
    name = PageName.of(script.scriptName.trim(), stringResource(Res.string.regex_replacement_new)),
    meta = {
      val metaText = if (page.isNew) {
        stringResource(Res.string.regex_replacement_not_saved_in, setTitle)
      } else {
        stringResource(Res.string.regex_replacement_place_of, page.place, page.total, setTitle)
      }
      Text(metaText, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
    },
  )
}

internal data class ParsedOptionalInt(val value: Int?)

internal fun parseWholeNumberOrNull(text: String): ParsedOptionalInt? {
  val trimmed = text.trim()
  return when {
    trimmed.isEmpty() -> ParsedOptionalInt(null)
    else -> trimmed.toIntOrNull()?.takeIf { it >= 0 }?.let(::ParsedOptionalInt)
  }
}

internal suspend fun validateReplacement(
  script: RegexScript,
  minDepthText: String,
  maxDepthText: String,
  validateFind: suspend (String) -> FindRegexValidation,
): ReplacementErrors {
  val nameMissing = script.scriptName.isBlank()
  val findMissing = script.findRegex.isBlank()
  val badFindProblem = if (findMissing) {
    null
  } else {
    when (val validation = validateFind(script.findRegex)) {
      FindRegexValidation.Valid -> null
      is FindRegexValidation.Invalid -> validation.problem
    }
  }
  val parsedMin = parseWholeNumberOrNull(minDepthText)
  val parsedMax = parseWholeNumberOrNull(maxDepthText)
  val maxUnderMin = parsedMin?.value != null && parsedMax?.value != null && parsedMax.value < parsedMin.value
  return ReplacementErrors(
    nameMissing = nameMissing,
    findMissing = findMissing,
    badFindProblem = badFindProblem,
    minDepthInvalid = parsedMin == null,
    maxDepthInvalid = parsedMax == null,
    maxUnderMin = maxUnderMin,
  )
}
