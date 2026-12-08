package dev.marzahn.gloriana.logic.shortcuts

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.settings.LibrarySetting
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.SettingChange
import dev.marzahn.gloriana.logic.storage.MoveResult
import dev.marzahn.gloriana.logic.storage.Place
import dev.marzahn.gloriana.logic.storage.Reordering
import dev.marzahn.gloriana.logic.storage.moved
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlin.uuid.Uuid

@Serializable
internal data class StoredShortcutButton(
  val id: Uuid,
  val label: String,
  val text: String,
  val caretOffset: Int? = null,
) {
  val button: ShortcutButton get() = ShortcutButton(id, ShortcutFields(label, text, caretOffset))

  companion object {
    fun of(id: Uuid, fields: ShortcutFields) = StoredShortcutButton(id, fields.label, fields.text, fields.caretOffset)
  }
}

internal val ShortcutButtonsSetting =
  LibrarySetting("composerShortcuts", ListSerializer(StoredShortcutButton.serializer()))

private typealias StoredButtons = List<StoredShortcutButton>

class ShortcutButtons(private val settings: LibrarySettings) : Reordering {
  val buttons: Flow<List<ShortcutButton>> =
    settings.observe(ShortcutButtonsSetting).map { stored -> stored.orEmpty().map(StoredShortcutButton::button) }

  fun button(id: Uuid): Flow<ShortcutButton?> =
    buttons.map { all -> all.firstOrNull { it.id == id } }.distinctUntilChanged()

  suspend fun idsInListOrder(): List<Uuid> = buttons.first().map(ShortcutButton::id)

  suspend fun create(id: Uuid, fields: ShortcutFields): ShortcutSaveResult = saving(id, fields) { stored, saved ->
    val written = if (stored.any { it.id == id }) stored.replacing(saved) else stored + saved
    SettingChange.Write(written, ShortcutSaveResult.Saved(id))
  }

  suspend fun update(id: Uuid, fields: ShortcutFields): ShortcutSaveResult = saving(id, fields) { stored, saved ->
    if (stored.none { it.id == id }) {
      SettingChange.Keep(ShortcutSaveResult.Gone)
    } else {
      SettingChange.Write(stored.replacing(saved), ShortcutSaveResult.Saved(id))
    }
  }

  suspend fun delete(id: Uuid): ShortcutDeleteResult = failingAs(ShortcutDeleteResult.Failed) {
    settings.update(ShortcutButtonsSetting) { stored ->
      val buttons = stored.orEmpty()
      if (buttons.none { it.id == id }) {
        SettingChange.Keep(ShortcutDeleteResult.Gone)
      } else {
        SettingChange.Write(buttons.filterNot { it.id == id }, ShortcutDeleteResult.Deleted)
      }
    }
  }

  override suspend fun move(id: Uuid, to: Place): MoveResult =
    failingAs({ if (it.isStorageFull()) MoveResult.StorageFull else MoveResult.Failed }) {
      settings.update(ShortcutButtonsSetting) { stored ->
        stored.orEmpty().moved(id, to, StoredShortcutButton::id)
          ?.let { SettingChange.Write(it, MoveResult.Moved) }
          ?: SettingChange.Keep(MoveResult.Gone)
      }
    }

  private suspend fun saving(
    id: Uuid,
    fields: ShortcutFields,
    change: (StoredButtons, saved: StoredShortcutButton) -> SettingChange<StoredButtons, ShortcutSaveResult>,
  ): ShortcutSaveResult {
    val refusals = fields.refusals
    if (refusals.isNotEmpty()) return ShortcutSaveResult.Refused(refusals)
    val saved = StoredShortcutButton.of(id, fields.normalised())
    return failingAs({ if (it.isStorageFull()) ShortcutSaveResult.StorageFull else ShortcutSaveResult.Failed }) {
      settings.update(ShortcutButtonsSetting) { stored -> change(stored.orEmpty(), saved) }
    }
  }
}

private fun StoredButtons.replacing(saved: StoredShortcutButton): StoredButtons =
  map { if (it.id == saved.id) saved else it }
