package dev.marzahn.gloriana.ui.settings.tavo

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.tavo.SUPPORTED_TAVO_RESTORE_VERSION
import dev.marzahn.gloriana.logic.tavo.TavoBackupProblem
import dev.marzahn.gloriana.logic.tavo.TavoFailedItem
import dev.marzahn.gloriana.logic.tavo.TavoImportedDetail
import dev.marzahn.gloriana.logic.tavo.TavoImportedItem
import dev.marzahn.gloriana.logic.tavo.TavoItemFailure
import dev.marzahn.gloriana.logic.tavo.TavoItemKind
import dev.marzahn.gloriana.logic.tavo.TavoSkipReason
import dev.marzahn.gloriana.logic.tavo.TavoSkippedItem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_badge_20
import dev.marzahn.gloriana.ui.resources.ic_code_20
import dev.marzahn.gloriana.ui.resources.ic_forum
import dev.marzahn.gloriana.ui.resources.ic_key
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.resources.ic_person_20
import dev.marzahn.gloriana.ui.resources.ic_tune_20
import dev.marzahn.gloriana.ui.resources.tavo_chat_messages
import dev.marzahn.gloriana.ui.resources.tavo_chat_row_title
import dev.marzahn.gloriana.ui.resources.tavo_fail_background_timeout
import dev.marzahn.gloriana.ui.resources.tavo_fail_could_not_save
import dev.marzahn.gloriana.ui.resources.tavo_fail_damaged
import dev.marzahn.gloriana.ui.resources.tavo_fail_missing_character
import dev.marzahn.gloriana.ui.resources.tavo_fail_missing_character_unnamed
import dev.marzahn.gloriana.ui.resources.tavo_fail_storage_full
import dev.marzahn.gloriana.ui.resources.tavo_imported_copy
import dev.marzahn.gloriana.ui.resources.tavo_imported_updated
import dev.marzahn.gloriana.ui.resources.tavo_kind_api_keys
import dev.marzahn.gloriana.ui.resources.tavo_kind_characters
import dev.marzahn.gloriana.ui.resources.tavo_kind_chats
import dev.marzahn.gloriana.ui.resources.tavo_kind_lorebooks
import dev.marzahn.gloriana.ui.resources.tavo_kind_personas
import dev.marzahn.gloriana.ui.resources.tavo_kind_presets
import dev.marzahn.gloriana.ui.resources.tavo_kind_regex_scripts
import dev.marzahn.gloriana.ui.resources.tavo_size_gb
import dev.marzahn.gloriana.ui.resources.tavo_size_mb
import dev.marzahn.gloriana.ui.resources.tavo_skip_already_in_library
import dev.marzahn.gloriana.ui.resources.tavo_skip_api_keys
import dev.marzahn.gloriana.ui.resources.tavo_skip_duplicate_left_out
import dev.marzahn.gloriana.ui.resources.tavo_skip_regex_scripts
import dev.marzahn.gloriana.ui.resources.tavo_whole_cant_open_detail
import dev.marzahn.gloriana.ui.resources.tavo_whole_cant_open_headline
import dev.marzahn.gloriana.ui.resources.tavo_whole_damaged_detail
import dev.marzahn.gloriana.ui.resources.tavo_whole_damaged_headline
import dev.marzahn.gloriana.ui.resources.tavo_whole_newer_detail
import dev.marzahn.gloriana.ui.resources.tavo_whole_newer_headline
import dev.marzahn.gloriana.ui.resources.tavo_whole_not_tavo_headline
import dev.marzahn.gloriana.ui.resources.tavo_whole_storage_detail
import dev.marzahn.gloriana.ui.resources.tavo_whole_storage_headline
import dev.marzahn.gloriana.ui.text.withOneDecimal
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val BYTES_PER_MB = 1_048_576.0
private const val BYTES_PER_GB = 1_073_741_824.0

internal val TavoItemKind.icon: DrawableResource
  get() = when (this) {
    TavoItemKind.Character -> Res.drawable.ic_person_20
    TavoItemKind.Persona -> Res.drawable.ic_badge_20
    TavoItemKind.Lorebook -> Res.drawable.ic_menu_book
    TavoItemKind.Preset -> Res.drawable.ic_tune_20
    TavoItemKind.RegexScript -> Res.drawable.ic_code_20
    TavoItemKind.Chat -> Res.drawable.ic_forum
    TavoItemKind.ApiKey -> Res.drawable.ic_key
  }

internal val TavoItemKind.label: StringResource
  get() = when (this) {
    TavoItemKind.Character -> Res.string.tavo_kind_characters
    TavoItemKind.Persona -> Res.string.tavo_kind_personas
    TavoItemKind.Lorebook -> Res.string.tavo_kind_lorebooks
    TavoItemKind.Preset -> Res.string.tavo_kind_presets
    TavoItemKind.RegexScript -> Res.string.tavo_kind_regex_scripts
    TavoItemKind.Chat -> Res.string.tavo_kind_chats
    TavoItemKind.ApiKey -> Res.string.tavo_kind_api_keys
  }

@Composable
internal fun itemTitle(kind: TavoItemKind, name: String): String = when {
  kind == TavoItemKind.Chat && name.isNotBlank() -> stringResource(Res.string.tavo_chat_row_title, name)
  name.isBlank() -> stringResource(kind.label)
  else -> name
}

@Composable
internal fun importedLine(item: TavoImportedItem): String? = when (val detail = item.detail) {
  TavoImportedDetail.New -> null
  TavoImportedDetail.Copied -> stringResource(Res.string.tavo_imported_copy)
  TavoImportedDetail.Updated -> stringResource(Res.string.tavo_imported_updated)
  is TavoImportedDetail.ChatMessages ->
    pluralStringResource(Res.plurals.tavo_chat_messages, detail.count, detail.count)
}

@Composable
internal fun skippedLine(item: TavoSkippedItem): String = when (item.reason) {
  TavoSkipReason.DuplicateLeftOut -> stringResource(Res.string.tavo_skip_duplicate_left_out)
  TavoSkipReason.DuplicateArchiveEntry,
  TavoSkipReason.AlreadyInLibrary,
  -> stringResource(Res.string.tavo_skip_already_in_library)
  TavoSkipReason.NotSupportedYet ->
    pluralStringResource(Res.plurals.tavo_skip_regex_scripts, item.count, item.count)
  TavoSkipReason.ApiKeysNotImported -> stringResource(Res.string.tavo_skip_api_keys)
}

@Composable
internal fun failedLine(item: TavoFailedItem): String = when (val reason = item.reason) {
  is TavoItemFailure.Card -> cardFailureLine(reason.reason)
  is TavoItemFailure.UnknownEnumValue,
  TavoItemFailure.Damaged,
  -> stringResource(Res.string.tavo_fail_damaged)
  is TavoItemFailure.MissingCharacter -> reason.characterName?.takeIf(String::isNotBlank)?.let { name ->
    stringResource(Res.string.tavo_fail_missing_character, name)
  } ?: stringResource(Res.string.tavo_fail_missing_character_unnamed)
  TavoItemFailure.StorageFull -> stringResource(Res.string.tavo_fail_storage_full)
  TavoItemFailure.CouldNotSave -> stringResource(Res.string.tavo_fail_could_not_save)
  TavoItemFailure.BackgroundTimeRanOut -> stringResource(Res.string.tavo_fail_background_timeout)
}

@Composable
private fun cardFailureLine(failure: ImportFailure): String = when (failure) {
  ImportFailure.StorageFull -> stringResource(Res.string.tavo_fail_storage_full)
  ImportFailure.CouldNotSave -> stringResource(Res.string.tavo_fail_could_not_save)
  ImportFailure.CantBeOpened,
  is ImportFailure.Damaged,
  ImportFailure.NotACharacterCard,
  is ImportFailure.TooLarge,
  ImportFailure.Unsafe,
  -> stringResource(Res.string.tavo_fail_damaged)
}

internal data class WholeFailureCopy(val headline: String, val detail: String?)

@Composable
internal fun wholeFailureCopy(fileName: String, problem: TavoBackupProblem): WholeFailureCopy = when (problem) {
  TavoBackupProblem.CantBeOpened -> WholeFailureCopy(
    stringResource(Res.string.tavo_whole_cant_open_headline, fileName),
    stringResource(Res.string.tavo_whole_cant_open_detail),
  )
  TavoBackupProblem.NotATavoBackup -> WholeFailureCopy(
    stringResource(Res.string.tavo_whole_not_tavo_headline, fileName),
    detail = null,
  )
  TavoBackupProblem.Damaged,
  TavoBackupProblem.Unsafe,
  is TavoBackupProblem.UnsupportedPageSize,
  -> WholeFailureCopy(
    stringResource(Res.string.tavo_whole_damaged_headline, fileName),
    stringResource(Res.string.tavo_whole_damaged_detail),
  )
  is TavoBackupProblem.NewerFormat -> WholeFailureCopy(
    stringResource(Res.string.tavo_whole_newer_headline, fileName, problem.minimumRestoreVersion.toString()),
    stringResource(Res.string.tavo_whole_newer_detail, SUPPORTED_TAVO_RESTORE_VERSION.toString()),
  )
  is TavoBackupProblem.NotEnoughStorage -> WholeFailureCopy(
    stringResource(Res.string.tavo_whole_storage_headline, fileName),
    stringResource(Res.string.tavo_whole_storage_detail, formatNeededSpace(problem.neededBytes)),
  )
}

@Composable
private fun formatNeededSpace(bytes: Long): String = if (bytes >= BYTES_PER_GB) {
  stringResource(Res.string.tavo_size_gb, withOneDecimal(bytes / BYTES_PER_GB))
} else {
  val mb = maxOf(0.1, bytes / BYTES_PER_MB)
  stringResource(Res.string.tavo_size_mb, withOneDecimal(mb))
}
