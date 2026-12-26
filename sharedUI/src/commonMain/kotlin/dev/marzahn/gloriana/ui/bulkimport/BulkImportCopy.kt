package dev.marzahn.gloriana.ui.bulkimport

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.logic.bulkimport.BulkFailedFile
import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportProblem
import dev.marzahn.gloriana.logic.bulkimport.BulkImportReport
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedDetail
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedItem
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkSizeLimit
import dev.marzahn.gloriana.logic.bulkimport.BulkSkipReason
import dev.marzahn.gloriana.logic.bulkimport.BulkSkippedItem
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceKind
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.ui.components.LineTone
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.importing.ImportResultRow
import dev.marzahn.gloriana.ui.importing.ImportResultSegment
import dev.marzahn.gloriana.ui.importing.groupedImportRows
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.bulk_choose_another_folder
import dev.marzahn.gloriana.ui.resources.bulk_choose_another_zip
import dev.marzahn.gloriana.ui.resources.bulk_fail_cant_open
import dev.marzahn.gloriana.ui.resources.bulk_fail_damaged_charx
import dev.marzahn.gloriana.ui.resources.bulk_fail_damaged_json
import dev.marzahn.gloriana.ui.resources.bulk_fail_damaged_png
import dev.marzahn.gloriana.ui.resources.bulk_fail_damaged_zip
import dev.marzahn.gloriana.ui.resources.bulk_fail_not_supported
import dev.marzahn.gloriana.ui.resources.bulk_fail_too_large_card_json
import dev.marzahn.gloriana.ui.resources.bulk_fail_too_large_json
import dev.marzahn.gloriana.ui.resources.bulk_fail_too_large_zip_entries
import dev.marzahn.gloriana.ui.resources.bulk_fail_too_large_zip_size
import dev.marzahn.gloriana.ui.resources.bulk_fail_unsafe
import dev.marzahn.gloriana.ui.resources.bulk_group_chat_many
import dev.marzahn.gloriana.ui.resources.bulk_group_chat_one
import dev.marzahn.gloriana.ui.resources.bulk_group_chat_two
import dev.marzahn.gloriana.ui.resources.bulk_group_chat_unnamed
import dev.marzahn.gloriana.ui.resources.bulk_import_another_folder
import dev.marzahn.gloriana.ui.resources.bulk_import_another_sillytavern
import dev.marzahn.gloriana.ui.resources.bulk_import_another_zip
import dev.marzahn.gloriana.ui.resources.bulk_import_page_folder
import dev.marzahn.gloriana.ui.resources.bulk_import_page_sillytavern
import dev.marzahn.gloriana.ui.resources.bulk_import_page_zip
import dev.marzahn.gloriana.ui.resources.bulk_import_panel_folder
import dev.marzahn.gloriana.ui.resources.bulk_import_panel_sillytavern
import dev.marzahn.gloriana.ui.resources.bulk_import_panel_zip
import dev.marzahn.gloriana.ui.resources.bulk_kind_backgrounds
import dev.marzahn.gloriana.ui.resources.bulk_kind_groups
import dev.marzahn.gloriana.ui.resources.bulk_kind_other_files
import dev.marzahn.gloriana.ui.resources.bulk_kind_settings
import dev.marzahn.gloriana.ui.resources.bulk_kind_themes
import dev.marzahn.gloriana.ui.resources.bulk_preset_credentials_and_samplers
import dev.marzahn.gloriana.ui.resources.bulk_preset_credentials_skipped
import dev.marzahn.gloriana.ui.resources.bulk_preset_samplers_dropped
import dev.marzahn.gloriana.ui.resources.bulk_regex_replacements
import dev.marzahn.gloriana.ui.resources.bulk_skip_chat_missing_folder
import dev.marzahn.gloriana.ui.resources.bulk_skip_chat_not_imported
import dev.marzahn.gloriana.ui.resources.bulk_skip_group_chat
import dev.marzahn.gloriana.ui.resources.bulk_skip_sillytavern_api_keys
import dev.marzahn.gloriana.ui.resources.bulk_skip_unsupported_kind
import dev.marzahn.gloriana.ui.resources.bulk_whole_cant_open_headline
import dev.marzahn.gloriana.ui.resources.bulk_whole_could_not_save_headline
import dev.marzahn.gloriana.ui.resources.bulk_whole_damaged_headline
import dev.marzahn.gloriana.ui.resources.bulk_whole_empty_headline
import dev.marzahn.gloriana.ui.resources.bulk_whole_not_sillytavern_detail
import dev.marzahn.gloriana.ui.resources.bulk_whole_not_sillytavern_headline
import dev.marzahn.gloriana.ui.resources.bulk_whole_storage_detail
import dev.marzahn.gloriana.ui.resources.bulk_whole_storage_headline
import dev.marzahn.gloriana.ui.resources.bulk_whole_too_many_detail
import dev.marzahn.gloriana.ui.resources.bulk_whole_too_many_headline
import dev.marzahn.gloriana.ui.resources.bulk_whole_unsafe_detail
import dev.marzahn.gloriana.ui.resources.bulk_whole_unsafe_headline
import dev.marzahn.gloriana.ui.resources.ic_badge_20
import dev.marzahn.gloriana.ui.resources.ic_draft
import dev.marzahn.gloriana.ui.resources.ic_drive_folder_upload
import dev.marzahn.gloriana.ui.resources.ic_drive_folder_upload_20
import dev.marzahn.gloriana.ui.resources.ic_find_replace
import dev.marzahn.gloriana.ui.resources.ic_folder_zip
import dev.marzahn.gloriana.ui.resources.ic_folder_zip_20
import dev.marzahn.gloriana.ui.resources.ic_forum
import dev.marzahn.gloriana.ui.resources.ic_key_off_20
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.resources.ic_person_20
import dev.marzahn.gloriana.ui.resources.ic_tune_20
import dev.marzahn.gloriana.ui.resources.import_chat_messages
import dev.marzahn.gloriana.ui.resources.import_chat_row_title
import dev.marzahn.gloriana.ui.resources.import_detail_copied
import dev.marzahn.gloriana.ui.resources.import_detail_updated
import dev.marzahn.gloriana.ui.resources.import_fail_background_timeout
import dev.marzahn.gloriana.ui.resources.import_fail_could_not_save
import dev.marzahn.gloriana.ui.resources.import_fail_storage_full
import dev.marzahn.gloriana.ui.resources.import_kind_api_keys
import dev.marzahn.gloriana.ui.resources.import_kind_characters
import dev.marzahn.gloriana.ui.resources.import_kind_chats
import dev.marzahn.gloriana.ui.resources.import_kind_lorebooks
import dev.marzahn.gloriana.ui.resources.import_kind_personas
import dev.marzahn.gloriana.ui.resources.import_kind_presets
import dev.marzahn.gloriana.ui.resources.import_kind_regex_sets
import dev.marzahn.gloriana.ui.resources.import_skip_already_in_library
import dev.marzahn.gloriana.ui.resources.import_skip_duplicate_left_out
import dev.marzahn.gloriana.ui.resources.import_whole_cant_open_detail
import dev.marzahn.gloriana.ui.resources.import_whole_nothing_imported
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

internal val BulkItemKind.icon: DrawableResource
  get() = when (this) {
    BulkItemKind.Character -> Res.drawable.ic_person_20
    BulkItemKind.Persona -> Res.drawable.ic_badge_20
    BulkItemKind.Lorebook -> Res.drawable.ic_menu_book
    BulkItemKind.Preset -> Res.drawable.ic_tune_20
    BulkItemKind.RegexSet -> Res.drawable.ic_find_replace
    BulkItemKind.Chat -> Res.drawable.ic_forum
    BulkItemKind.ApiKeys -> Res.drawable.ic_key_off_20
    BulkItemKind.Settings,
    BulkItemKind.Theme,
    BulkItemKind.Background,
    BulkItemKind.Group,
    BulkItemKind.Other,
    -> Res.drawable.ic_draft
  }

internal val BulkItemKind.label: StringResource
  get() = when (this) {
    BulkItemKind.Character -> Res.string.import_kind_characters
    BulkItemKind.Persona -> Res.string.import_kind_personas
    BulkItemKind.Lorebook -> Res.string.import_kind_lorebooks
    BulkItemKind.Preset -> Res.string.import_kind_presets
    BulkItemKind.RegexSet -> Res.string.import_kind_regex_sets
    BulkItemKind.Chat -> Res.string.import_kind_chats
    BulkItemKind.ApiKeys -> Res.string.import_kind_api_keys
    BulkItemKind.Settings -> Res.string.bulk_kind_settings
    BulkItemKind.Theme -> Res.string.bulk_kind_themes
    BulkItemKind.Background -> Res.string.bulk_kind_backgrounds
    BulkItemKind.Group -> Res.string.bulk_kind_groups
    BulkItemKind.Other -> Res.string.bulk_kind_other_files
  }

internal enum class BulkSourceIcon(val regular: DrawableResource, val inButton: DrawableResource) {
  Folder(Res.drawable.ic_drive_folder_upload, Res.drawable.ic_drive_folder_upload_20),
  Zip(Res.drawable.ic_folder_zip, Res.drawable.ic_folder_zip_20),
}

internal val BulkSourceKind.icon: BulkSourceIcon
  get() = when (this) {
    BulkSourceKind.Zip -> BulkSourceIcon.Zip
    BulkSourceKind.Folder,
    BulkSourceKind.SillyTavernDataFolder,
    -> BulkSourceIcon.Folder
  }

internal val BulkSourceKind.runningTitle: StringResource
  get() = when (this) {
    BulkSourceKind.Folder -> Res.string.bulk_import_page_folder
    BulkSourceKind.Zip -> Res.string.bulk_import_page_zip
    BulkSourceKind.SillyTavernDataFolder -> Res.string.bulk_import_page_sillytavern
  }

internal val BulkSourceKind.panelTitle: StringResource
  get() = when (this) {
    BulkSourceKind.Folder -> Res.string.bulk_import_panel_folder
    BulkSourceKind.Zip -> Res.string.bulk_import_panel_zip
    BulkSourceKind.SillyTavernDataFolder -> Res.string.bulk_import_panel_sillytavern
  }

internal val BulkSourceKind.importAnotherLabel: StringResource
  get() = when (this) {
    BulkSourceKind.Folder -> Res.string.bulk_import_another_folder
    BulkSourceKind.Zip -> Res.string.bulk_import_another_zip
    BulkSourceKind.SillyTavernDataFolder -> Res.string.bulk_import_another_sillytavern
  }

internal val BulkSourceKind.chooseAnotherLabel: StringResource
  get() = when (this) {
    BulkSourceKind.Folder,
    BulkSourceKind.SillyTavernDataFolder,
    -> Res.string.bulk_choose_another_folder
    BulkSourceKind.Zip -> Res.string.bulk_choose_another_zip
  }

@Composable
private fun bulkImportedTitle(item: BulkImportedItem): String = when {
  item.kind == BulkItemKind.Chat && item.name.isNotBlank() ->
    stringResource(Res.string.import_chat_row_title, item.name)
  else -> item.name.ifBlank { stringResource(item.kind.label) }
}

@Composable
private fun bulkSkippedTitle(item: BulkSkippedItem): String = when (val reason = item.reason) {
  is BulkSkipReason.GroupChat -> groupChatTitle(reason.members, item.name)
  BulkSkipReason.MissingCharacter,
  BulkSkipReason.CharacterNotImported,
  -> if (item.name.isNotBlank()) {
    stringResource(Res.string.import_chat_row_title, item.name)
  } else {
    stringResource(item.kind.label)
  }
  else -> item.name.ifBlank { stringResource(item.kind.label) }
}

@Composable
private fun groupChatTitle(members: List<String>, fallback: String): String = when (members.size) {
  0 -> fallback.ifBlank { stringResource(Res.string.bulk_group_chat_unnamed) }
  1 -> stringResource(Res.string.bulk_group_chat_one, members[0])
  2 -> stringResource(Res.string.bulk_group_chat_two, members[0], members[1])
  else -> {
    val others = members.size - 2
    pluralStringResource(Res.plurals.bulk_group_chat_many, others, members[0], members[1], others)
  }
}

@Composable
internal fun bulkImportedLine(item: BulkImportedItem, samplersDroppedNoConnectionIds: Set<Uuid>): String? =
  when (val detail = item.detail) {
    BulkImportedDetail.New -> null
    BulkImportedDetail.Copied -> stringResource(Res.string.import_detail_copied)
    BulkImportedDetail.Updated -> stringResource(Res.string.import_detail_updated)
    is BulkImportedDetail.RegexSet ->
      pluralStringResource(Res.plurals.bulk_regex_replacements, detail.replacementCount, detail.replacementCount)
    is BulkImportedDetail.ChatMessages ->
      pluralStringResource(Res.plurals.import_chat_messages, detail.messageCount, detail.messageCount)
    is BulkImportedDetail.Preset -> {
      val dropped = detail.hasSamplers && item.id in samplersDroppedNoConnectionIds
      when {
        detail.credentialsSkipped && dropped -> stringResource(Res.string.bulk_preset_credentials_and_samplers)
        detail.credentialsSkipped -> stringResource(Res.string.bulk_preset_credentials_skipped)
        dropped -> stringResource(Res.string.bulk_preset_samplers_dropped)
        else -> null
      }
    }
  }

@Composable
internal fun bulkSkippedLine(item: BulkSkippedItem): String = when (item.reason) {
  BulkSkipReason.DuplicateLeftOut -> stringResource(Res.string.import_skip_duplicate_left_out)
  BulkSkipReason.AlreadyInLibrary -> stringResource(Res.string.import_skip_already_in_library)
  BulkSkipReason.UnsupportedKind ->
    pluralStringResource(Res.plurals.bulk_skip_unsupported_kind, item.count, item.count)
  BulkSkipReason.SecretsNotImported -> stringResource(Res.string.bulk_skip_sillytavern_api_keys)
  is BulkSkipReason.GroupChat -> stringResource(Res.string.bulk_skip_group_chat)
  BulkSkipReason.MissingCharacter -> stringResource(Res.string.bulk_skip_chat_missing_folder, item.name)
  BulkSkipReason.CharacterNotImported -> stringResource(Res.string.bulk_skip_chat_not_imported, item.name)
}

private val DamagedAs.bulkFailureRes: StringResource
  get() = when (this) {
    DamagedAs.Png -> Res.string.bulk_fail_damaged_png
    DamagedAs.Json -> Res.string.bulk_fail_damaged_json
    DamagedAs.Zip -> Res.string.bulk_fail_damaged_zip
    DamagedAs.CharxWithoutCard -> Res.string.bulk_fail_damaged_charx
  }

private val BulkSizeLimit.bulkFailureRes: StringResource
  get() = when (this) {
    BulkSizeLimit.CardJson -> Res.string.bulk_fail_too_large_card_json
    BulkSizeLimit.JsonFile -> Res.string.bulk_fail_too_large_json
    BulkSizeLimit.ZipEntryCount -> Res.string.bulk_fail_too_large_zip_entries
    BulkSizeLimit.ZipEntrySize -> Res.string.bulk_fail_too_large_zip_size
  }

@Composable
internal fun bulkFailedLine(item: BulkFailedFile): String {
  val res = when (val reason = item.reason) {
    BulkFileFailure.CantBeOpened -> Res.string.bulk_fail_cant_open
    is BulkFileFailure.Damaged -> reason.asKind.bulkFailureRes
    BulkFileFailure.NotSupported -> Res.string.bulk_fail_not_supported
    is BulkFileFailure.TooLarge -> reason.limit.bulkFailureRes
    BulkFileFailure.Unsafe -> Res.string.bulk_fail_unsafe
    BulkFileFailure.StorageFull -> Res.string.import_fail_storage_full
    BulkFileFailure.CouldNotSave -> Res.string.import_fail_could_not_save
    BulkFileFailure.BackgroundTimeRanOut -> Res.string.import_fail_background_timeout
  }
  return stringResource(res)
}

internal data class BulkWholeFailureCopy(val headline: String, val detail: String?)

@Composable
internal fun bulkWholeFailureCopy(sourceName: String, problem: BulkImportProblem): BulkWholeFailureCopy =
  when (problem) {
    BulkImportProblem.CantBeOpened -> BulkWholeFailureCopy(
      stringResource(Res.string.bulk_whole_cant_open_headline, sourceName),
      stringResource(Res.string.import_whole_cant_open_detail),
    )
    BulkImportProblem.Empty -> BulkWholeFailureCopy(
      stringResource(Res.string.bulk_whole_empty_headline, sourceName),
      detail = null,
    )
    BulkImportProblem.Damaged -> BulkWholeFailureCopy(
      stringResource(Res.string.bulk_whole_damaged_headline, sourceName),
      stringResource(Res.string.import_whole_nothing_imported),
    )
    BulkImportProblem.Unsafe -> BulkWholeFailureCopy(
      stringResource(Res.string.bulk_whole_unsafe_headline, sourceName),
      stringResource(Res.string.bulk_whole_unsafe_detail),
    )
    BulkImportProblem.TooManyEntries -> BulkWholeFailureCopy(
      stringResource(Res.string.bulk_whole_too_many_headline, sourceName),
      stringResource(Res.string.bulk_whole_too_many_detail),
    )
    BulkImportProblem.NotASillyTavernDataFolder -> BulkWholeFailureCopy(
      stringResource(Res.string.bulk_whole_not_sillytavern_headline, sourceName),
      stringResource(Res.string.bulk_whole_not_sillytavern_detail),
    )
    BulkImportProblem.StorageFull -> BulkWholeFailureCopy(
      stringResource(Res.string.bulk_whole_storage_headline, sourceName),
      stringResource(Res.string.bulk_whole_storage_detail),
    )
    BulkImportProblem.CouldNotSave -> BulkWholeFailureCopy(
      stringResource(Res.string.bulk_whole_could_not_save_headline, sourceName),
      stringResource(Res.string.import_whole_nothing_imported),
    )
  }

@Composable
internal fun bulkRowsFor(
  segment: ImportResultSegment,
  report: BulkImportReport,
  samplersDroppedNoConnectionIds: Set<Uuid>,
): List<ImportResultRow> = when (segment) {
  ImportResultSegment.Imported -> groupedImportRows(
    report.imported,
    BulkItemKind.entries,
    { it.kind },
    BulkItemKind::label,
  ) { index, item ->
    ImportResultRow.Item(
      key = "imported-${item.kind.name}-$index",
      icon = item.kind.icon,
      title = bulkImportedTitle(item),
      line = bulkImportedLine(item, samplersDroppedNoConnectionIds)?.let { RowLine.Plain(it) },
    )
  }
  ImportResultSegment.Skipped -> groupedImportRows(
    report.skipped,
    BulkItemKind.entries,
    { it.kind },
    BulkItemKind::label,
  ) { index, item ->
    ImportResultRow.Item(
      key = "skipped-${item.kind.name}-$index",
      icon = item.kind.icon,
      title = bulkSkippedTitle(item),
      line = RowLine.Explanation(bulkSkippedLine(item)),
    )
  }
  ImportResultSegment.Failed -> groupedImportRows(
    report.failed,
    BulkItemKind.entries,
    { it.kind ?: BulkItemKind.Other },
    BulkItemKind::label,
  ) { index, item ->
    val kind = item.kind ?: BulkItemKind.Other
    ImportResultRow.Item(
      key = "failed-${kind.name}-$index",
      icon = kind.icon,
      title = item.name,
      line = RowLine.Explanation(bulkFailedLine(item), LineTone.Danger),
    )
  }
}
