package dev.marzahn.gloriana.ui.presets

import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EditedItem
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.ItemPageRoute
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.SharedContainerRoute
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.detailPage
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

sealed interface EditedPreset : EditedItem {
  val id: Uuid
  val storedId: Uuid?

  data class Stored(override val id: Uuid) : EditedPreset {
    override val storedId: Uuid get() = id
  }

  data class New(val opening: Opening, val targetFolderId: Uuid? = null) : EditedPreset {
    override val id: Uuid get() = opening.id
    override val storedId: Uuid? get() = null
  }
}

sealed interface PresetPart : ItemPageRoute, FullWidthDetailRoute {
  override val edited: EditedPreset
  val from: LibraryPageFrom
}

@Serializable
sealed interface PresetPageRoute : PresetPart

@Serializable
data class PresetRoute(
  val presetId: Uuid,
  override val from: LibraryPageFrom = LibraryPageFrom.Library,
) : PresetPageRoute, SharedContainerRoute {
  override val edited: EditedPreset.Stored get() = EditedPreset.Stored(presetId)
  override val sharedContainerKey: String get() = SharedItem.preset(presetId).containerKey
}

@Serializable
data class NewPresetRoute(
  val opening: Opening,
  val targetFolderId: Uuid? = null,
) : PresetPageRoute {
  override val edited: EditedPreset.New get() = EditedPreset.New(opening, targetFolderId)
  override val from: LibraryPageFrom get() = LibraryPageFrom.Library
}

@Serializable
data class PresetEntryRoute(
  val preset: PresetPageRoute,
  val entryId: Uuid,
) : PresetPart {
  override val edited: EditedPreset get() = preset.edited
  override val from: LibraryPageFrom get() = preset.from
}

@Serializable
data class PresetWrapperRoute(
  val preset: PresetPageRoute,
  val prompt: WrapperPrompt,
) : PresetPart {
  override val edited: EditedPreset get() = preset.edited
  override val from: LibraryPageFrom get() = preset.from
}

fun PresetPageRoute.entryRoute(entryId: Uuid): PresetEntryRoute = PresetEntryRoute(this, entryId)

fun PresetPageRoute.wrapperRoute(prompt: WrapperPrompt): PresetWrapperRoute = PresetWrapperRoute(this, prompt)

val PresetPart.page: PresetPageRoute
  get() = when (this) {
    is PresetEntryRoute -> preset
    is PresetWrapperRoute -> preset
    is PresetPageRoute -> this
  }

internal fun PresetPart.onPage(page: PresetPageRoute): PresetPart = when (this) {
  is PresetEntryRoute -> page.entryRoute(entryId)
  is PresetWrapperRoute -> page.wrapperRoute(prompt)
  is PresetPageRoute -> page
}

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

fun ShellNavigator.createPreset(ids: IdFactory, folderId: Uuid? = null) {
  replaceTop(Destination.Library, NewPresetRoute(Opening.fresh(ids), folderId))
}

fun ShellNavigator.shownPreset(): Uuid? =
  stack(Destination.Library).filterIsInstance<PresetPart>().firstNotNullOfOrNull { it.edited.storedId }

fun ShellNavigator.presetPageInDetail(): Uuid? = (detailPage(Destination.Library) as? PresetRoute)?.presetId
