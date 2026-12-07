package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.SettingChange
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.SummaryConnectionChoice
import dev.marzahn.gloriana.logic.storage.readTransaction
import dev.marzahn.gloriana.logic.storage.writeTransaction
import dev.marzahn.gloriana.logic.summary.storage.SummaryConnectionSetting
import dev.marzahn.gloriana.logic.summary.storage.SummaryLayerSizeSetting
import dev.marzahn.gloriana.logic.summary.storage.SummaryLayersSetting
import dev.marzahn.gloriana.logic.summary.storage.SummaryPromptSetting
import dev.marzahn.gloriana.logic.summary.storage.SummaryPromotedSetting
import dev.marzahn.gloriana.logic.summary.storage.SummarySnippetMessagesSetting
import dev.marzahn.gloriana.logic.summary.storage.SummaryVerbatimMessagesSetting
import dev.marzahn.gloriana.logic.summary.storage.SummaryVerbatimTokensSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.uuid.Uuid

sealed interface SummaryConnection {
  data object CurrentChat : SummaryConnection

  data class Chosen(val id: Uuid) : SummaryConnection
}

data class SummarySettings(
  val verbatimMessages: Int = DEFAULT_VERBATIM_MESSAGES,
  val verbatimTokens: Int? = null,
  val snippetMessages: Int = DEFAULT_SNIPPET_MESSAGES,
  val layerSize: Int = DEFAULT_LAYER_SIZE,
  val promoted: Int = DEFAULT_PROMOTED,
  val layers: Int = DEFAULT_LAYERS,
  val summaryPrompt: String = DEFAULT_SUMMARY_PROMPT,
  val summaryConnection: SummaryConnection = SummaryConnection.CurrentChat,
) {
  val cutThreshold: Int get() = verbatimMessages + snippetMessages

  fun problems(): Set<SummarySettingsProblem> = buildSet {
    if (verbatimMessages !in VERBATIM_MESSAGES_RANGE) add(SummarySettingsProblem.VerbatimMessages)
    if (verbatimTokens != null && verbatimTokens !in VERBATIM_TOKENS_RANGE) add(SummarySettingsProblem.VerbatimTokens)
    if (snippetMessages !in SNIPPET_MESSAGES_RANGE) add(SummarySettingsProblem.SnippetMessages)
    if (layerSize !in LAYER_SIZE_RANGE) add(SummarySettingsProblem.LayerSize)
    if (promoted < MIN_PROMOTED || promoted > layerSize) add(SummarySettingsProblem.Promoted)
    if (layers !in LAYERS_RANGE) add(SummarySettingsProblem.Layers)
    if (summaryPrompt.isBlank()) add(SummarySettingsProblem.SummaryPrompt)
  }

  companion object {
    const val DEFAULT_VERBATIM_MESSAGES = 30
    const val DEFAULT_SNIPPET_MESSAGES = 3
    const val DEFAULT_LAYER_SIZE = 5
    const val DEFAULT_PROMOTED = 3
    const val DEFAULT_LAYERS = 3
    val VERBATIM_MESSAGES_RANGE = 2..1_000
    val VERBATIM_TOKENS_RANGE = 500..1_000_000
    val SNIPPET_MESSAGES_RANGE = 1..50
    val LAYER_SIZE_RANGE = 2..50
    const val MIN_PROMOTED = 2
    val LAYERS_RANGE = 1..10
    const val DEFAULT_SUMMARY_PROMPT =
      "Summarise these messages from the story between {{char}} and {{user}} in under 150 words, in the past tense " +
        "and the third person. Keep names, places, promises and anything left unresolved. Write only the summary."
  }
}

enum class SummarySettingsProblem {
  VerbatimMessages,
  VerbatimTokens,
  SnippetMessages,
  LayerSize,
  Promoted,
  Layers,
  SummaryPrompt,
  SummaryConnectionMissing,
}

sealed interface SummarySettingsSave {
  data object Saved : SummarySettingsSave

  data class Refused(val problems: Set<SummarySettingsProblem>) : SummarySettingsSave

  data object StorageFull : SummarySettingsSave

  data object Failed : SummarySettingsSave
}

class SummarySettingsStore(
  private val database: GlorianaDatabase,
  private val settings: LibrarySettings,
  private val connections: ConnectionLookup,
) : SummaryConnectionChoice {
  fun observe(): Flow<SummarySettings> {
    val window = combine(
      settings.observe(SummaryVerbatimMessagesSetting),
      settings.observe(SummaryVerbatimTokensSetting),
      settings.observe(SummarySnippetMessagesSetting),
      ::WindowLimits,
    )
    val layers = combine(
      settings.observe(SummaryLayerSizeSetting),
      settings.observe(SummaryPromotedSetting),
      settings.observe(SummaryLayersSetting),
      ::LayerLimits,
    )
    return combine(
      window,
      layers,
      settings.observe(SummaryPromptSetting),
      settings.observe(SummaryConnectionSetting),
      ::fromStored,
    ).distinctUntilChanged()
  }

  suspend fun current(): SummarySettings = database.readTransaction {
    fromStored(
      window = WindowLimits(
        verbatimMessages = settings.read(SummaryVerbatimMessagesSetting),
        verbatimTokens = settings.read(SummaryVerbatimTokensSetting),
        snippetMessages = settings.read(SummarySnippetMessagesSetting),
      ),
      layers = LayerLimits(
        layerSize = settings.read(SummaryLayerSizeSetting),
        promoted = settings.read(SummaryPromotedSetting),
        layers = settings.read(SummaryLayersSetting),
      ),
      summaryPrompt = settings.read(SummaryPromptSetting),
      summaryConnectionId = settings.read(SummaryConnectionSetting),
    )
  }

  suspend fun save(value: SummarySettings): SummarySettingsSave {
    val problems = value.problems()
    if (problems.isNotEmpty()) return SummarySettingsSave.Refused(problems)
    return failingAs({ if (it.isStorageFull()) SummarySettingsSave.StorageFull else SummarySettingsSave.Failed }) {
      database.writeTransaction {
        val chosenId = (value.summaryConnection as? SummaryConnection.Chosen)?.id
        if (chosenId != null && !connections.exists(chosenId)) {
          return@writeTransaction SummarySettingsSave.Refused(setOf(SummarySettingsProblem.SummaryConnectionMissing))
        }
        settings.write(SummaryVerbatimMessagesSetting, value.verbatimMessages)
        settings.write(SummaryVerbatimTokensSetting, value.verbatimTokens)
        settings.write(SummarySnippetMessagesSetting, value.snippetMessages)
        settings.write(SummaryLayerSizeSetting, value.layerSize)
        settings.write(SummaryPromotedSetting, value.promoted)
        settings.write(SummaryLayersSetting, value.layers)
        settings.write(SummaryPromptSetting, value.summaryPrompt)
        settings.write(SummaryConnectionSetting, chosenId)
        SummarySettingsSave.Saved
      }
    }
  }

  override fun observeChosen(): Flow<Uuid?> = settings.observe(SummaryConnectionSetting)

  override suspend fun onConnectionDeleted(deletedId: Uuid, fallback: Uuid?) {
    settings.update(SummaryConnectionSetting) { current ->
      if (current == deletedId) SettingChange.Write(fallback, Unit) else SettingChange.Keep(Unit)
    }
  }
}

private data class WindowLimits(val verbatimMessages: Int?, val verbatimTokens: Int?, val snippetMessages: Int?)

private data class LayerLimits(val layerSize: Int?, val promoted: Int?, val layers: Int?)

private fun fromStored(
  window: WindowLimits,
  layers: LayerLimits,
  summaryPrompt: String?,
  summaryConnectionId: Uuid?,
): SummarySettings = SummarySettings(
  verbatimMessages = window.verbatimMessages ?: SummarySettings.DEFAULT_VERBATIM_MESSAGES,
  verbatimTokens = window.verbatimTokens,
  snippetMessages = window.snippetMessages ?: SummarySettings.DEFAULT_SNIPPET_MESSAGES,
  layerSize = layers.layerSize ?: SummarySettings.DEFAULT_LAYER_SIZE,
  promoted = layers.promoted ?: SummarySettings.DEFAULT_PROMOTED,
  layers = layers.layers ?: SummarySettings.DEFAULT_LAYERS,
  summaryPrompt = summaryPrompt ?: SummarySettings.DEFAULT_SUMMARY_PROMPT,
  summaryConnection = if (summaryConnectionId == null) {
    SummaryConnection.CurrentChat
  } else {
    SummaryConnection.Chosen(summaryConnectionId)
  },
)
