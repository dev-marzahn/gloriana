package dev.marzahn.gloriana.logic.tavo

internal class CorruptObjectBoxException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

internal data class TavoCharacterRow(
  val id: Long,
  val name: String,
  val personality: String,
  val scenario: String,
  val firstMessage: String,
  val exampleMessages: String,
  val avatar: String,
  val description: String,
  val creatorNotes: String,
  val systemPrompt: String,
  val postHistoryInstructions: String,
  val alternateGreetings: List<String>,
  val tags: List<String>,
  val creator: String,
  val characterVersion: String,
  val extensionsJson: String,
  val nickname: String,
  val source: List<String>,
  val groupOnlyGreetings: List<String>,
  val creationDate: Long?,
  val modificationDate: Long?,
  val creatorNotesMultilingualJson: String,
)

internal data class TavoPersonaRow(
  val id: Long,
  val name: String,
  val description: String,
  val avatar: String,
)

internal data class TavoLorebookRow(
  val id: Long,
  val name: String,
  val entriesJson: String,
)

internal data class TavoPresetRow(
  val id: Long,
  val name: String,
  val basicPromptsJson: String,
  val entriesJson: String,
)

internal data class TavoRegexRow(
  val id: Long,
  val name: String,
  val entriesJson: String,
)

internal data class TavoConversationRow(
  val id: Long,
  val title: String,
  val personaId: Long,
  val overridePresetId: Long,
  val characterIds: List<Long>,
  val overrideLorebookIds: List<Long>,
  val regexIds: List<Long>,
)

internal data class TavoMessageRow(
  val id: Long,
  val conversationId: Long,
  val characterId: Long,
  val content: String,
  val reasoning: String,
  val hidden: Boolean,
)

internal data class TavoMessageVariantRow(
  val id: Long,
  val conversationId: Long,
  val floorMessageId: Long,
  val position: Long,
  val selected: Boolean,
  val content: String,
  val reasoning: String,
)

internal typealias ConversationMessageIds = Map<Long, List<Long>>
internal typealias ConversationVariantIds = Map<Long, Map<Long, List<Long>>>

@Suppress("TooManyFunctions")
internal interface TavoDatabase : AutoCloseable {
  suspend fun skippedEndpointCount(): Int

  suspend fun characters(): List<TavoCharacterRow>

  suspend fun personas(): List<TavoPersonaRow>

  suspend fun lorebooks(): List<TavoLorebookRow>

  suspend fun presets(): List<TavoPresetRow>

  suspend fun regexSets(): List<TavoRegexRow>

  suspend fun conversations(): List<TavoConversationRow>

  suspend fun messageIdsByConversation(activeConversationIds: Set<Long>): ConversationMessageIds

  suspend fun variantIdsByConversation(activeConversationIds: Set<Long>): ConversationVariantIds

  fun readMessage(id: Long): TavoMessageRow?

  fun readMessageVariant(id: Long): TavoMessageVariantRow?
}

internal sealed interface TavoDatabaseOpenResult {
  class Opened(val database: TavoDatabase) : TavoDatabaseOpenResult

  data object Absent : TavoDatabaseOpenResult

  data class Failed(val problem: TavoBackupProblem) : TavoDatabaseOpenResult
}

internal interface TavoDatabaseOpener {
  suspend fun open(archive: TavoBackupArchive): TavoDatabaseOpenResult
}

internal fun TavoCharacterRow.label(): String = name.trim()

internal fun TavoPersonaRow.label(): String = name.trim()

internal fun TavoLorebookRow.label(): String = name.trim()

internal fun TavoPresetRow.label(): String = name.trim()

internal fun TavoRegexRow.label(): String = name.trim()

internal fun TavoConversationRow.label(characterNames: Map<Long, String>): String =
  title.trim().ifEmpty {
    characterIds.firstNotNullOfOrNull { characterNames[it]?.trim()?.takeIf(String::isNotEmpty) }.orEmpty()
  }
