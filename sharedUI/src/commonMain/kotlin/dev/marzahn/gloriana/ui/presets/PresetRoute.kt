package dev.marzahn.gloriana.ui.presets

import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EditedItem
import dev.marzahn.gloriana.ui.navigation.ItemPageRoute
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.navigation.SharedContainerRoute
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.detailPage
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

data class EditedPreset(val id: Uuid) : EditedItem

sealed interface PresetPart : ItemPageRoute {
  val presetId: Uuid
  val from: LibraryPageFrom
  override val edited: EditedItem get() = EditedPreset(presetId)
}

@Serializable
data class PresetRoute(
  override val presetId: Uuid,
  override val from: LibraryPageFrom = LibraryPageFrom.Library,
) : PresetPart, SharedContainerRoute {
  override val sharedContainerKey: String get() = SharedItem.preset(presetId).containerKey
}

@Serializable
data class PresetEntryRoute(
  override val presetId: Uuid,
  val entryId: Uuid,
  override val from: LibraryPageFrom = LibraryPageFrom.Library,
) : PresetPart

@Serializable
data class PresetWrapperRoute(
  override val presetId: Uuid,
  val prompt: WrapperPrompt,
  override val from: LibraryPageFrom = LibraryPageFrom.Library,
) : PresetPart

fun ShellNavigator.showPresets() = showLibraryKind(LibraryKind.Presets)

fun ShellNavigator.openPreset(id: Uuid) {
  showLibraryKind(LibraryKind.Presets) { push(PresetRoute(id), Destination.Library) }
}

fun ShellNavigator.openPresetFromChat(id: Uuid) {
  push(PresetRoute(id, LibraryPageFrom.Chat), Destination.Chats)
}

fun ShellNavigator.pickPreset(id: Uuid) {
  replaceTop(Destination.Library, PresetRoute(id))
}

fun ShellNavigator.shownPreset(): Uuid? =
  stack(Destination.Library).filterIsInstance<PresetPart>().firstOrNull()?.presetId

fun ShellNavigator.presetPageInDetail(): Uuid? = (detailPage(Destination.Library) as? PresetRoute)?.presetId
