package dev.marzahn.gloriana.ui.connections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.BaseUrl
import dev.marzahn.gloriana.logic.connection.api.requestAddress
import dev.marzahn.gloriana.ui.components.FoldablePanel
import dev.marzahn.gloriana.ui.components.GlorianaDropdownField
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.InfoLine
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.PanelFold
import dev.marzahn.gloriana.ui.components.PanelRow
import dev.marzahn.gloriana.ui.components.textWith
import dev.marzahn.gloriana.ui.components.textWithCode
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.base_url_hint
import dev.marzahn.gloriana.ui.resources.base_url_hint_no_format
import dev.marzahn.gloriana.ui.resources.field_api_format
import dev.marzahn.gloriana.ui.resources.field_base_url
import dev.marzahn.gloriana.ui.resources.field_model
import dev.marzahn.gloriana.ui.resources.field_name
import dev.marzahn.gloriana.ui.resources.ic_list
import dev.marzahn.gloriana.ui.resources.ic_neurology_20
import dev.marzahn.gloriana.ui.resources.ic_send_20
import dev.marzahn.gloriana.ui.resources.ic_settings_ethernet_20
import dev.marzahn.gloriana.ui.resources.ic_tune_20
import dev.marzahn.gloriana.ui.resources.model_list_failed_field
import dev.marzahn.gloriana.ui.resources.model_list_none
import dev.marzahn.gloriana.ui.resources.model_placeholder
import dev.marzahn.gloriana.ui.resources.pick_api_format
import dev.marzahn.gloriana.ui.resources.pick_model
import dev.marzahn.gloriana.ui.resources.plain_http_note
import dev.marzahn.gloriana.ui.resources.request_fold_detail
import dev.marzahn.gloriana.ui.resources.request_fold_label
import dev.marzahn.gloriana.ui.resources.samplers_fold_detail
import dev.marzahn.gloriana.ui.resources.samplers_fold_label
import dev.marzahn.gloriana.ui.resources.section_model
import dev.marzahn.gloriana.ui.resources.section_request
import dev.marzahn.gloriana.ui.resources.section_samplers
import dev.marzahn.gloriana.ui.resources.section_where_requests_go
import dev.marzahn.gloriana.ui.resources.two_sentences
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal enum class OptionalPanel { Samplers, Request }

internal class ConnectionPanelFolds(
  private val samplersOpen: MutableState<Boolean>,
  private val requestOpen: MutableState<Boolean>,
) {
  fun isOpen(panel: OptionalPanel): Boolean = stateOf(panel).value

  fun toggle(panel: OptionalPanel) {
    val state = stateOf(panel)
    state.value = !state.value
  }

  fun unfoldFor(field: FormField): Boolean {
    val state = field.optionalPanel()?.let(::stateOf)
    val needsOpen = state != null && !state.value
    if (needsOpen) state.value = true
    return needsOpen
  }

  private fun stateOf(panel: OptionalPanel): MutableState<Boolean> = when (panel) {
    OptionalPanel.Samplers -> samplersOpen
    OptionalPanel.Request -> requestOpen
  }
}

@Composable
internal fun rememberConnectionFolds(key: Any): ConnectionPanelFolds {
  val samplersOpen = rememberSaveable(key) { mutableStateOf(false) }
  val requestOpen = rememberSaveable(key) { mutableStateOf(false) }
  return remember(samplersOpen, requestOpen) { ConnectionPanelFolds(samplersOpen, requestOpen) }
}

private fun FormField.optionalPanel(): OptionalPanel? = when (this) {
  is FormField.SamplerField -> OptionalPanel.Samplers
  FormField.Timeout,
  is FormField.HeaderName,
  is FormField.HeaderValue,
  FormField.CustomBody,
  -> OptionalPanel.Request
  FormField.Name,
  FormField.Format,
  FormField.BaseUrl,
  FormField.Key,
  FormField.Model,
  -> null
}

@Composable
private fun ConnectionPanelFolds.panelFold(
  panel: OptionalPanel,
  label: StringResource,
  detail: StringResource,
): PanelFold = PanelFold(stringResource(label), stringResource(detail), isOpen(panel)) { toggle(panel) }

@Composable
internal fun ConnectionPanels(
  page: ConnectionPageState.Shown,
  editing: FormEditing,
  modifier: Modifier = Modifier,
  folds: ConnectionPanelFolds? = null,
) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s16)) {
    Panel(Res.drawable.ic_send_20, stringResource(Res.string.section_where_requests_go), whereRows(page, editing))
    Panel(Res.drawable.ic_neurology_20, stringResource(Res.string.section_model), modelRows(editing))
    ConnectionSection(
      Res.drawable.ic_tune_20,
      stringResource(Res.string.section_samplers),
      listOf { SamplerRows(editing) },
      folds?.panelFold(OptionalPanel.Samplers, Res.string.samplers_fold_label, Res.string.samplers_fold_detail),
    )
    ConnectionSection(
      Res.drawable.ic_settings_ethernet_20,
      stringResource(Res.string.section_request),
      requestRows(page, editing),
      folds?.panelFold(OptionalPanel.Request, Res.string.request_fold_label, Res.string.request_fold_detail),
    )
  }
}

@Composable
private fun ConnectionSection(
  icon: DrawableResource,
  title: String,
  rows: List<PanelRow>,
  fold: PanelFold?,
) {
  if (fold != null) {
    FoldablePanel(icon, title, fold, rows)
  } else {
    Panel(icon, title, rows)
  }
}

@Composable
private fun TextRow(
  editing: FormEditing,
  field: FormField,
  label: String,
  value: String,
  onChange: (ConnectionForm, String) -> ConnectionForm,
  modifier: Modifier = Modifier,
  hint: AnnotatedString? = null,
  placeholder: String? = null,
  keyboardType: KeyboardType = KeyboardType.Text,
  trailing: (@Composable () -> Unit)? = null,
) {
  val error = editing.error(field)?.text()
  LabelledField(label, modifier, hint = hint, error = error) {
    GlorianaTextField(
      value = value,
      onValueChange = { text -> editing.edit(field) { onChange(it, text) } },
      modifier = Modifier.fillMaxWidth().focusRequester(editing.focus(field)),
      enabled = editing.enabled,
      placeholder = placeholder,
      error = error,
      keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
      trailing = trailing,
    )
  }
}

private fun whereRows(page: ConnectionPageState.Shown, editing: FormEditing): List<PanelRow> = listOf(
  {
    TextRow(editing, FormField.Name, stringResource(Res.string.field_name), editing.form.name, { form, text ->
      form.copy(name = text)
    })
  },
  { FormatRow(editing) },
  { BaseUrlRow(editing) },
  { KeyRow(page, editing) },
)

@Composable
private fun FormatRow(editing: FormEditing) {
  val error = editing.error(FormField.Format)?.text()
  LabelledField(stringResource(Res.string.field_api_format), error = error) {
    GlorianaDropdownField(
      selected = editing.form.format,
      options = ApiFormat.entries,
      label = { stringResource(it.label) },
      onSelect = { format -> editing.edit(FormField.Format) { it.copy(format = format) } },
      placeholder = stringResource(Res.string.pick_api_format),
      modifier = Modifier.focusRequester(editing.focus(FormField.Format)),
      error = error,
      enabled = editing.enabled,
    )
  }
}

@Composable
private fun BaseUrlRow(editing: FormEditing) {
  val form = editing.form
  val hint = form.format?.let { textWithCode(Res.string.base_url_hint, it.requestAddress(form.baseUrl)) }
    ?: AnnotatedString(stringResource(Res.string.base_url_hint_no_format))
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    TextRow(
      editing,
      FormField.BaseUrl,
      stringResource(Res.string.field_base_url),
      form.baseUrl,
      { current, text -> current.copy(baseUrl = text) },
      hint = hint,
      keyboardType = KeyboardType.Uri,
    )
    if (BaseUrl(form.baseUrl.trim()).isPlainHttp) InfoLine(stringResource(Res.string.plain_http_note))
  }
}

private fun modelRows(editing: FormEditing): List<PanelRow> = listOf(
  { ModelRow(editing) },
)

@Composable
private fun ModelRow(editing: FormEditing) {
  val note = when (val listNote = editing.page.modelListNote) {
    ModelListNote.NoneListed -> AnnotatedString(stringResource(Res.string.model_list_none))
    is ModelListNote.Failed -> textWith(
      Res.string.two_sentences,
      textWith(Res.string.model_list_failed_field, listNote.failure.reason()),
      AnnotatedString(listNote.failure.details(StepFor.ModelField)),
    )
    null -> null
  }
  TextRow(
    editing,
    FormField.Model,
    stringResource(Res.string.field_model),
    editing.form.model,
    { form, text -> form.withModel(text) },
    hint = note,
    placeholder = stringResource(Res.string.model_placeholder),
    trailing = {
      GlorianaIconButton(
        Res.drawable.ic_list,
        stringResource(Res.string.pick_model),
        editing::openModelList,
        enabled = editing.enabled,
      )
    },
  )
}

