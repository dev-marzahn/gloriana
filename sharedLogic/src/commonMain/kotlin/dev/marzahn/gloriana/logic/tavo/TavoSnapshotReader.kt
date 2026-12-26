package dev.marzahn.gloriana.logic.tavo

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

internal class TavoSnapshotReader(private val databaseReads: CoroutineDispatcher = Dispatchers.IO) {
  suspend fun read(database: TavoDatabase): DatabaseSnapshot = withContext(databaseReads) {
    val conversations = database.conversations()
    val activeConvIds = conversations.map { it.id }.toSet()
    DatabaseSnapshot(
      library = TavoLibraryRows(
        characters = database.characters(),
        personas = database.personas(),
        lorebooks = database.lorebooks(),
        presets = database.presets(),
        regexSets = database.regexSets(),
      ),
      conversations = conversations,
      messageIdsByConversation = database.messageIdsByConversation(activeConvIds),
      variantIdsByConversation = database.variantIdsByConversation(activeConvIds),
      activeEndpointCount = database.skippedEndpointCount(),
    )
  }
}

internal class TavoLibraryRows(
  val characters: List<TavoCharacterRow>,
  val personas: List<TavoPersonaRow>,
  val lorebooks: List<TavoLorebookRow>,
  val presets: List<TavoPresetRow>,
  val regexSets: List<TavoRegexRow>,
) {
  val characterNames: Map<Long, String> = characters.associate { it.id to it.name }

  val totalsByKind: List<Pair<TavoItemKind, Int>> = listOf(
    TavoItemKind.Character to characters.size,
    TavoItemKind.Persona to personas.size,
    TavoItemKind.Lorebook to lorebooks.size,
    TavoItemKind.Preset to presets.size,
    TavoItemKind.RegexSet to regexSets.size,
  )

  fun plannedItems(): List<Pair<String, TavoItemKind>> =
    characters.map { it.label() to TavoItemKind.Character } +
      personas.map { it.label() to TavoItemKind.Persona } +
      lorebooks.map { it.label() to TavoItemKind.Lorebook } +
      presets.map { it.label() to TavoItemKind.Preset } +
      regexSets.map { it.label() to TavoItemKind.RegexSet }
}

internal class DatabaseSnapshot(
  val library: TavoLibraryRows,
  val conversations: List<TavoConversationRow>,
  val messageIdsByConversation: Map<Long, List<Long>>,
  val variantIdsByConversation: Map<Long, Map<Long, List<Long>>>,
  val activeEndpointCount: Int,
) {
  val totalsByKind: List<Pair<TavoItemKind, Int>> = library.totalsByKind + (TavoItemKind.Chat to conversations.size)

  val totalItems: Int = totalsByKind.sumOf { (_, total) -> total }

  val plannedItems: List<Pair<String, TavoItemKind>> by lazy {
    library.plannedItems() + conversations.map { it.label(library.characterNames) to TavoItemKind.Chat }
  }
}
