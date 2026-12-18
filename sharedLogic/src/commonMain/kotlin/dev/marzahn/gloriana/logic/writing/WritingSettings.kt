package dev.marzahn.gloriana.logic.writing

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.SettingChange
import dev.marzahn.gloriana.logic.storage.ConnectionChoice
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.readTransaction
import dev.marzahn.gloriana.logic.storage.writeTransaction
import dev.marzahn.gloriana.logic.writing.storage.WritingConnectionSetting
import dev.marzahn.gloriana.logic.writing.storage.WritingPromptSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.uuid.Uuid

data class WritingSettings(
  val prompt: String = DEFAULT_PROMPT,
  val connection: ConnectionPick = ConnectionPick.CurrentChat,
) {
  fun problems(): Set<WritingSettingsProblem> = buildSet {
    if (prompt.isBlank()) add(WritingSettingsProblem.Prompt)
  }

  companion object {
    const val DEFAULT_PROMPT =
      "Improve the writing of the text below. Fix spelling, grammar and punctuation, and make it read smoothly. " +
        "Keep its meaning, its language, its voice, its person and tense, and its formatting, such as *actions* " +
        "and quoted speech. Keep every {{…}} macro exactly as written. Add nothing new. Reply with the improved " +
        "text only."
  }
}

enum class WritingSettingsProblem {
  Prompt,
  ConnectionMissing,
}

sealed interface WritingSettingsSave {
  data object Saved : WritingSettingsSave

  data class Refused(val problems: Set<WritingSettingsProblem>) : WritingSettingsSave

  data object StorageFull : WritingSettingsSave

  data object Failed : WritingSettingsSave
}

class WritingSettingsStore(
  private val database: GlorianaDatabase,
  private val settings: LibrarySettings,
  private val connections: ConnectionLookup,
) : ConnectionChoice {
  fun observe(): Flow<WritingSettings> = combine(
    settings.observe(WritingPromptSetting),
    settings.observe(WritingConnectionSetting),
    ::fromStored,
  ).distinctUntilChanged()

  suspend fun current(): WritingSettings = database.readTransaction {
    fromStored(
      prompt = settings.read(WritingPromptSetting),
      connectionId = settings.read(WritingConnectionSetting),
    )
  }

  suspend fun save(value: WritingSettings): WritingSettingsSave {
    val problems = value.problems()
    if (problems.isNotEmpty()) return WritingSettingsSave.Refused(problems)
    return failingAs({ if (it.isStorageFull()) WritingSettingsSave.StorageFull else WritingSettingsSave.Failed }) {
      database.writeTransaction {
        val chosenId = value.connection.chosenId
        if (chosenId != null && !connections.exists(chosenId)) {
          return@writeTransaction WritingSettingsSave.Refused(setOf(WritingSettingsProblem.ConnectionMissing))
        }
        settings.write(WritingPromptSetting, value.prompt)
        settings.write(WritingConnectionSetting, chosenId)
        WritingSettingsSave.Saved
      }
    }
  }

  override suspend fun onConnectionDeleted(deletedId: Uuid, fallback: Uuid?) {
    settings.update(WritingConnectionSetting) { current ->
      if (current == deletedId) SettingChange.Write(fallback, Unit) else SettingChange.Keep(Unit)
    }
  }
}

private fun fromStored(prompt: String?, connectionId: Uuid?): WritingSettings = WritingSettings(
  prompt = prompt ?: WritingSettings.DEFAULT_PROMPT,
  connection = ConnectionPick.fromStored(connectionId),
)
