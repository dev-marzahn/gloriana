package dev.marzahn.gloriana.ui.connections

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.keys.HeaderName
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.FieldNote
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LabelledFieldLayout
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.onceLaidOut
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add_header
import dev.marzahn.gloriana.ui.resources.cancel_replace_value
import dev.marzahn.gloriana.ui.resources.enter_value
import dev.marzahn.gloriana.ui.resources.field_custom_headers
import dev.marzahn.gloriana.ui.resources.header_missing
import dev.marzahn.gloriana.ui.resources.header_name
import dev.marzahn.gloriana.ui.resources.header_unreadable_hint
import dev.marzahn.gloriana.ui.resources.header_value
import dev.marzahn.gloriana.ui.resources.header_value_placeholder
import dev.marzahn.gloriana.ui.resources.headers_hint
import dev.marzahn.gloriana.ui.resources.hide_value
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.ic_edit
import dev.marzahn.gloriana.ui.resources.ic_undo_20
import dev.marzahn.gloriana.ui.resources.key_missing_hint
import dev.marzahn.gloriana.ui.resources.keychain_unavailable_hint
import dev.marzahn.gloriana.ui.resources.remove_header
import dev.marzahn.gloriana.ui.resources.remove_header_named
import dev.marzahn.gloriana.ui.resources.replace_value
import dev.marzahn.gloriana.ui.resources.show_value
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal const val HEADER_BLOCK_TAG = "header-block"
private const val HEADER_NAME_EXAMPLE = "X-Title"
private const val NAME_SHARE = 0.4f
private const val VALUE_SHARE = 0.6f
private val OneRowWidth = 560.dp
private val RemoveButtonSize = 36.dp

@Composable
fun HeaderRows(page: ConnectionPageState.Shown, editing: FormEditing, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  var added by rememberSaveable { mutableStateOf<Int?>(null) }
  val headers = editing.form.headers
  Column(
    modifier
      .animateContentSize(GlorianaTheme.motion.spatial.default.spec())
      .onceLaidOut(added, headers) {
        headers.firstOrNull { it.id == added }?.let { row ->
          editing.focus(FormField.HeaderName(row.id)).requestFocus()
          added = null
        }
      },
    verticalArrangement = Arrangement.spacedBy(spacing.s10),
  ) {
    Text(
      stringResource(Res.string.field_custom_headers),
      style = GlorianaTheme.type.material.labelMedium,
      color = GlorianaTheme.colors.textSubtle,
    )
    if (headers.isNotEmpty()) {
      Column {
        headers.forEachIndexed { index, row ->
          if (index > 0) HeaderDivider()
          HeaderBlock(page, editing, row)
        }
      }
    }
    AddRow(
      stringResource(Res.string.add_header),
      { added = editing.addHeader() },
      density = ListDensity.Pane,
    )
    FieldNote(AnnotatedString(stringResource(Res.string.headers_hint)), null)
  }
}

private val StoredSecret.headerHint: StringResource?
  get() = when (this) {
    StoredSecret.Saved, StoredSecret.Locked -> null
    StoredSecret.Missing -> Res.string.key_missing_hint
    StoredSecret.KeychainUnavailable -> Res.string.keychain_unavailable_hint
    StoredSecret.Unreadable -> Res.string.header_unreadable_hint
  }

@Composable
private fun HeaderDivider() {
  Box(Modifier.height(GlorianaTheme.spacing.s12), contentAlignment = Alignment.Center) {
    HorizontalDivider(color = GlorianaTheme.colors.borderSubtle)
  }
}

@Composable
private fun HeaderBlock(page: ConnectionPageState.Shown, editing: FormEditing, row: HeaderRow) {
  val stored = row.storedName?.let { name -> page.secrets.stored { HeaderName.of(name) in it.headers } }
  val nameError = editing.error(FormField.HeaderName(row.id))?.text()
  val valueError = editing.error(FormField.HeaderValue(row.id))?.text()
  val valueHint = stored?.headerHint?.let { AnnotatedString(stringResource(it)) }
  val spacing = GlorianaTheme.spacing
  BoxWithConstraints(Modifier.testTag(HEADER_BLOCK_TAG)) {
    val inOneRow = GlorianaTheme.widthClass == WidthClass.Expanded && maxWidth >= OneRowWidth
    if (inOneRow) {
      Row(horizontalArrangement = Arrangement.spacedBy(spacing.s12)) {
        HeaderPart(stringResource(Res.string.header_name), nameError, null, Modifier.weight(NAME_SHARE)) {
          HeaderNameField(editing, row, nameError)
        }
        HeaderPart(stringResource(Res.string.header_value), valueError, valueHint, Modifier.weight(VALUE_SHARE)) {
          HeaderValueField(editing, row, stored, valueError)
          RemoveHeaderButton(editing, row)
        }
      }
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(spacing.s10)) {
        HeaderPart(stringResource(Res.string.header_name), nameError, null) {
          HeaderNameField(editing, row, nameError)
          RemoveHeaderButton(editing, row)
        }
        HeaderPart(stringResource(Res.string.header_value), valueError, valueHint) {
          HeaderValueField(editing, row, stored, valueError)
        }
      }
    }
  }
}

@Composable
private fun HeaderPart(
  label: String,
  error: String?,
  hint: AnnotatedString?,
  modifier: Modifier = Modifier,
  fields: @Composable RowScope.() -> Unit,
) {
  LabelledFieldLayout(
    gap = GlorianaTheme.spacing.s6,
    field = {
      Row(
        horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        content = fields,
      )
    },
    header = { Text(label, style = GlorianaTheme.type.material.labelMedium, color = GlorianaTheme.colors.textSubtle) },
    note = { FieldNote(hint, error) },
    modifier = modifier,
  )
}

@Composable
private fun RemoveHeaderButton(editing: FormEditing, row: HeaderRow) {
  val name = row.name.trim()
  val label = if (name.isEmpty()) {
    stringResource(Res.string.remove_header)
  } else {
    stringResource(Res.string.remove_header_named, name)
  }
  GlorianaIconButton(
    Res.drawable.ic_close,
    label,
    { editing.toggle { it.withoutHeader(row.id) } },
    Modifier.size(RemoveButtonSize),
    enabled = editing.enabled,
  )
}

@Composable
private fun RowScope.HeaderNameField(editing: FormEditing, row: HeaderRow, error: String?) {
  val nameField = FormField.HeaderName(row.id)
  GlorianaTextField(
    value = row.name,
    onValueChange = { text ->
      editing.edit(nameField) { it.withHeaderChanged(row.id) { header -> header.copy(name = text) } }
    },
    modifier = Modifier.weight(1f).focusRequester(editing.focus(nameField)),
    enabled = editing.enabled,
    placeholder = HEADER_NAME_EXAMPLE,
    error = error,
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
    answer = editing.answer,
  )
}

@Composable
private fun RowScope.HeaderValueField(editing: FormEditing, row: HeaderRow, stored: StoredSecret?, error: String?) {
  val valueField = FormField.HeaderValue(row.id)
  val setValue = { value: ValueEdit ->
    editing.edit(valueField) { it.withHeaderChanged(row.id) { header -> header.copy(value = value) } }
  }
  when (val value = row.value) {
    ValueEdit.Entering, is TypedSecret -> {
      SecretField(
        value.typedText,
        { setValue(ValueEdit.typing(it)) },
        SecretLabels(stringResource(Res.string.show_value), stringResource(Res.string.hide_value)),
        Modifier.weight(1f).focusRequester(editing.focus(valueField)),
        enabled = editing.enabled,
        error = error,
        placeholder = stringResource(Res.string.header_value_placeholder),
        answer = editing.answer,
      )
      if (stored != null) {
        GlorianaIconButton(
          Res.drawable.ic_undo_20,
          stringResource(Res.string.cancel_replace_value),
          { setValue(ValueEdit.Kept) },
          enabled = editing.enabled,
        )
      }
    }
    ValueEdit.Kept -> KeptHeaderValue(
      stored ?: StoredSecret.Saved,
      enabled = editing.enabled,
      onEnter = { setValue(ValueEdit.Entering) },
      enterFocus = editing.focus(valueField),
    )
  }
}

@Composable
private fun RowScope.KeptHeaderValue(
  secret: StoredSecret,
  enabled: Boolean,
  onEnter: () -> Unit,
  enterFocus: FocusRequester,
) {
  SecretStatus(secret, Res.string.header_missing, Modifier.weight(1f))
  if (secret == StoredSecret.Saved || secret == StoredSecret.Missing || secret == StoredSecret.Locked) {
    GlorianaIconButton(
      Res.drawable.ic_edit,
      stringResource(if (secret == StoredSecret.Missing) Res.string.enter_value else Res.string.replace_value),
      onEnter,
      Modifier.focusRequester(enterFocus),
      enabled = enabled,
    )
  }
}
