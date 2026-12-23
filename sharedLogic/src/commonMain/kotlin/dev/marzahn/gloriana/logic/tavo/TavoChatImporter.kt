package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.chat.ChatFingerprintMessage
import dev.marzahn.gloriana.logic.chat.ChatImport
import dev.marzahn.gloriana.logic.chat.ChatImportFingerprint
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ImportChatResult
import dev.marzahn.gloriana.logic.chat.ImportedChat
import dev.marzahn.gloriana.logic.chat.ImportedMessage
import dev.marzahn.gloriana.logic.chat.ImportedSwipe
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.chatFingerprint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

internal class TavoChatImporter(
  private val chats: ChatRepository,
  private val chatImport: ChatImport,
  private val databaseReads: CoroutineDispatcher = Dispatchers.IO,
) {
  suspend fun importAll(
    database: TavoDatabase,
    snapshot: DatabaseSnapshot,
    state: TavoRunState,
  ) {
    if (snapshot.conversations.isEmpty()) return
    state.startKind(TavoItemKind.Chat)
    val defaults = chats.newChatDefaults()
    val context = ChatImportContext(
      database = database,
      defaultPersonaId = defaults.personaId,
      defaultPresetId = defaults.presetId,
      existingFingerprints = chatImport.existingFingerprints().toMutableSet(),
    )
    for (conv in snapshot.conversations) {
      val work = ChatWorkItem(
        conv = conv,
        label = conv.label(state.characterNames),
        messageIds = snapshot.messageIdsByConversation[conv.id].orEmpty(),
        variantsByMessage = snapshot.variantIdsByConversation[conv.id].orEmpty(),
      )
      importOne(work, context, state)
      state.advance()
    }
  }

  private suspend fun importOne(work: ChatWorkItem, context: ChatImportContext, state: TavoRunState) {
    when (val resolved = resolveChatInputs(work.conv, context, state)) {
      is ChatInputs.Failed -> state.failed += TavoFailedItem(work.label, TavoItemKind.Chat, resolved.reason)
      is ChatInputs.Ready -> persistChat(work, resolved, context, state)
    }
  }

  private suspend fun persistChat(
    work: ChatWorkItem,
    inputs: ChatInputs.Ready,
    context: ChatImportContext,
    state: TavoRunState,
  ) {
    val messages = try {
      withContext(databaseReads) { readChatMessages(context.database, work, inputs.characterIds, state) }
    } catch (_: CorruptObjectBoxException) {
      state.failed += TavoFailedItem(work.label, TavoItemKind.Chat, TavoItemFailure.Damaged)
      return
    }
    val fingerprint = fingerprintFor(work.label, inputs.characterIds, messages)
    if (fingerprint in context.existingFingerprints) {
      state.skipped += TavoSkippedItem(work.label, TavoItemKind.Chat, TavoSkipReason.AlreadyInLibrary)
      return
    }
    val lorebookIds = work.conv.overrideLorebookIds.mapNotNull { state.lorebookIds[it] }
    val regexSetIds = work.conv.regexIds.mapNotNull { state.regexSetIds[it] }
    val imported = ImportedChat(
      title = work.label,
      characterIds = inputs.characterIds,
      personaId = inputs.personaId,
      presetId = inputs.presetId,
      messages = messages,
      lorebookIds = lorebookIds,
      regexSetIds = regexSetIds,
    )
    when (val saved = chatImport.import(imported)) {
      is ImportChatResult.Imported -> {
        context.existingFingerprints += fingerprint
        state.imported += TavoImportedItem(
          work.label,
          TavoItemKind.Chat,
          saved.chatId,
          TavoImportedDetail.ChatMessages(messages.size),
        )
      }
      ImportChatResult.StorageFull -> {
        state.storageFull = true
        state.failed += TavoFailedItem(work.label, TavoItemKind.Chat, TavoItemFailure.StorageFull)
      }
      ImportChatResult.Failed ->
        state.failed += TavoFailedItem(work.label, TavoItemKind.Chat, TavoItemFailure.CouldNotSave)
    }
  }

  private fun resolveChatInputs(
    conv: TavoConversationRow,
    context: ChatImportContext,
    state: TavoRunState,
  ): ChatInputs {
    val resolvedChars = resolveChatCharacters(conv.characterIds, state)
    val personaId = state.personaIds[conv.personaId] ?: context.defaultPersonaId
    val presetId = state.presetIds[conv.overridePresetId] ?: context.defaultPresetId
    return when {
      state.storageFull -> ChatInputs.Failed(TavoItemFailure.StorageFull)
      resolvedChars == null -> ChatInputs.Failed(TavoItemFailure.MissingCharacter(missingCharName(conv, state)))
      personaId == null || presetId == null -> ChatInputs.Failed(TavoItemFailure.CouldNotSave)
      else -> ChatInputs.Ready(resolvedChars, personaId, presetId)
    }
  }
}

private class ChatWorkItem(
  val conv: TavoConversationRow,
  val label: String,
  val messageIds: List<Long>,
  val variantsByMessage: Map<Long, List<Long>>,
)

private class ChatImportContext(
  val database: TavoDatabase,
  val defaultPersonaId: Uuid?,
  val defaultPresetId: Uuid?,
  val existingFingerprints: MutableSet<ChatImportFingerprint>,
)

private sealed interface ChatInputs {
  class Ready(val characterIds: List<Uuid>, val personaId: Uuid, val presetId: Uuid) : ChatInputs

  class Failed(val reason: TavoItemFailure) : ChatInputs
}

private fun resolveChatCharacters(tavoCharIds: List<Long>, state: TavoRunState): List<Uuid>? {
  if (tavoCharIds.isEmpty()) return null
  val resolved = tavoCharIds.mapNotNull { state.characterIds[it] }
  return resolved.takeIf { it.size == tavoCharIds.size }
}

private fun missingCharName(conv: TavoConversationRow, state: TavoRunState): String? =
  conv.characterIds.firstOrNull { it !in state.characterIds }
    ?.let { state.characterNames[it] }
    ?.trim()
    ?.takeIf { it.isNotEmpty() }

private fun readChatMessages(
  database: TavoDatabase,
  work: ChatWorkItem,
  chatCharacterIds: List<Uuid>,
  state: TavoRunState,
): List<ImportedMessage> {
  val chatCharacters = chatCharacterIds.toSet()
  return work.messageIds.mapNotNull { messageId ->
    val msg = database.readMessage(messageId) ?: return@mapNotNull null
    val role = if (msg.characterId == 0L) MessageRole.User else MessageRole.Character
    val speaker = if (msg.characterId == 0L) {
      null
    } else {
      state.characterIds[msg.characterId]?.takeIf { it in chatCharacters }
    }
    val variants = work.variantsByMessage[messageId].orEmpty()
      .mapNotNull { database.readMessageVariant(it) }
      .sortedBy { it.position }
    val (swipes, shown) = if (variants.isNotEmpty()) {
      val selectedIndex = variants.indexOfFirst { it.selected }.takeIf { it >= 0 } ?: 0
      variants.map { ImportedSwipe(it.content, it.reasoning) } to selectedIndex
    } else {
      listOf(ImportedSwipe(msg.content, msg.reasoning)) to 0
    }
    ImportedMessage(
      role = role,
      speakingCharacterId = speaker,
      hidden = msg.hidden,
      swipes = swipes,
      shownSwipe = shown,
    )
  }
}

private fun fingerprintFor(
  title: String,
  characterIds: List<Uuid>,
  messages: List<ImportedMessage>,
): ChatImportFingerprint = chatFingerprint(
  title = title,
  characterIds = characterIds,
  messages = messages.map { msg ->
    val shown = msg.swipes[msg.shownSwipe]
    ChatFingerprintMessage(msg.role, msg.speakingCharacterId, msg.hidden, shown.text, shown.reasoning)
  },
)
