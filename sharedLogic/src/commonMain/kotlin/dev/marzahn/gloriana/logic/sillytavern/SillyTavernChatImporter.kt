package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedDetail
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedItem
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkSkipReason
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.chat.ChatImport
import dev.marzahn.gloriana.logic.chat.ChatImportFingerprint
import dev.marzahn.gloriana.logic.chat.ImportChatResult
import dev.marzahn.gloriana.logic.chat.ImportedChat
import dev.marzahn.gloriana.logic.chat.ImportedMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.NewChatDefaults
import dev.marzahn.gloriana.logic.chat.fingerprint
import kotlin.uuid.Uuid

internal class SillyTavernChatImporter(
  private val reader: SillyTavernReader,
  private val chatDefaults: suspend () -> NewChatDefaults,
  private val chatImport: ChatImport,
) {
  suspend fun importAll(state: SillyTavernRunState) {
    if (state.layout.chats.isEmpty()) return
    val defaults = chatDefaults()
    val existingFingerprints = chatImport.existingFingerprints().toMutableSet()
    state.forEachUntilStorageFull(state.layout.chats, BulkItemKind.Chat, { it.path }) { _, chatEntry ->
      readAndImport(state, chatEntry, defaults, existingFingerprints)
    }
  }

  private suspend fun readAndImport(
    state: SillyTavernRunState,
    chatEntry: SillyTavernChatEntry,
    defaults: NewChatDefaults,
    existingFingerprints: MutableSet<ChatImportFingerprint>,
  ) {
    val text = state.valueOrFail(chatEntry.path, BulkItemKind.Chat, reader.text(chatEntry.entry)) ?: return
    when (val result = SillyTavernChatReader.read(text)) {
      SillyTavernChatRead.GroupChat ->
        state.tracker.recordSkipped(chatEntry.path, chatEntry.title, BulkItemKind.Chat, BulkSkipReason.GroupChat())
      SillyTavernChatRead.Damaged ->
        state.fail(chatEntry.path, BulkItemKind.Chat, BulkFileFailure.Damaged(DamagedAs.Json))
      is SillyTavernChatRead.Parsed ->
        saveParsed(state, chatEntry, result.chat, defaults, existingFingerprints)
    }
  }

  private suspend fun saveParsed(
    state: SillyTavernRunState,
    chatEntry: SillyTavernChatEntry,
    parsed: ParsedSillyTavernChat,
    defaults: NewChatDefaults,
    existingFingerprints: MutableSet<ChatImportFingerprint>,
  ) {
    val path = chatEntry.path
    val folderName = chatEntry.characterFolderName
    val characterName = parsed.characterName ?: folderName
    val characterId = state.resolveCharacterId(folderName)
    if (characterId == null) {
      val reason = if (state.isNotImportedCharacter(folderName)) {
        BulkSkipReason.CharacterNotImported
      } else {
        BulkSkipReason.MissingCharacter
      }
      state.tracker.recordSkipped(path, characterName, BulkItemKind.Chat, reason)
      return
    }
    val personaId = parsed.userName?.let { state.personaIdsByKey[matchKey(it)] } ?: defaults.personaId
    val presetId = defaults.presetId
    if (personaId == null || presetId == null) {
      state.fail(path, BulkItemKind.Chat, BulkFileFailure.CouldNotSave)
      return
    }
    val importedChat = ImportedChat(
      title = chatEntry.title,
      characterIds = listOf(characterId),
      personaId = personaId,
      presetId = presetId,
      messages = parsed.messages.map { it.toImportedMessage(characterId) },
    )
    persist(state, path, importedChat, existingFingerprints)
  }

  private suspend fun persist(
    state: SillyTavernRunState,
    path: String,
    chat: ImportedChat,
    existingFingerprints: MutableSet<ChatImportFingerprint>,
  ) {
    val fingerprint = chat.fingerprint()
    if (fingerprint in existingFingerprints) {
      state.tracker.recordSkipped(path, chat.title, BulkItemKind.Chat, BulkSkipReason.AlreadyInLibrary)
      return
    }
    when (val saved = chatImport.import(chat)) {
      is ImportChatResult.Imported -> {
        existingFingerprints += fingerprint
        val detail = BulkImportedDetail.ChatMessages(chat.messages.size)
        state.tracker.recordImported(path, BulkImportedItem(chat.title, BulkItemKind.Chat, saved.chatId, detail))
      }
      ImportChatResult.StorageFull ->
        state.fail(path, BulkItemKind.Chat, BulkFileFailure.StorageFull)
      ImportChatResult.Failed ->
        state.fail(path, BulkItemKind.Chat, BulkFileFailure.CouldNotSave)
    }
  }
}

private fun ParsedSillyTavernMessage.toImportedMessage(characterId: Uuid) = ImportedMessage(
  role = if (isUser) MessageRole.User else MessageRole.Character,
  speakingCharacterId = if (isUser) null else characterId,
  hidden = hidden,
  swipes = swipes,
  shownSwipe = shownSwipe,
)
