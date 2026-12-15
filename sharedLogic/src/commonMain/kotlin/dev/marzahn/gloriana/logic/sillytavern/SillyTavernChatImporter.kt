package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedDetail
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedItem
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkSkipReason
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.chat.ChatFingerprintMessage
import dev.marzahn.gloriana.logic.chat.ChatImportFingerprint
import dev.marzahn.gloriana.logic.chat.ImportChatResult
import dev.marzahn.gloriana.logic.chat.ImportedChat
import dev.marzahn.gloriana.logic.chat.ImportedMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.NewChatDefaults
import dev.marzahn.gloriana.logic.chat.chatFingerprint
import dev.marzahn.gloriana.logic.files.stripFileExtension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

internal suspend fun importChats(state: SillyTavernRunState) {
  if (state.layout.chats.isEmpty()) return
  val defaults = state.stores.chatDefaults()
  val existingFingerprints = state.stores.chatImport.existingFingerprints().toMutableSet()
  state.forEachUntilStorageFull(state.layout.chats, BulkItemKind.Chat, { it.entry.relativePath }) { _, chatEntry ->
    readAndImportChat(state, chatEntry, defaults, existingFingerprints)
  }
}

private suspend fun readAndImportChat(
  state: SillyTavernRunState,
  chatEntry: SillyTavernChatEntry,
  defaults: NewChatDefaults,
  existingFingerprints: MutableSet<ChatImportFingerprint>,
) {
  val path = chatEntry.entry.relativePath
  val title = stripFileExtension(path.substringAfterLast('/'))
  val text = when (val read = withContext(Dispatchers.IO) { SillyTavernTextFiles.read(chatEntry.entry.file) }) {
    is SillyTavernTextRead.Read -> read.text
    is SillyTavernTextRead.Failed -> {
      state.fail(path, BulkItemKind.Chat, read.reason)
      return
    }
  }
  when (val result = SillyTavernChatReader.read(text)) {
    SillyTavernChatRead.GroupChat ->
      state.tracker.recordSkipped(path, title, BulkItemKind.Chat, BulkSkipReason.GroupChat())
    SillyTavernChatRead.Damaged ->
      state.fail(path, BulkItemKind.Chat, BulkFileFailure.Damaged(DamagedAs.Json))
    is SillyTavernChatRead.Parsed ->
      saveParsedChat(state, path, title, chatEntry.characterFolderName, result.chat, defaults, existingFingerprints)
  }
}

private suspend fun saveParsedChat(
  state: SillyTavernRunState,
  path: String,
  title: String,
  folderName: String,
  parsed: ParsedSillyTavernChat,
  defaults: NewChatDefaults,
  existingFingerprints: MutableSet<ChatImportFingerprint>,
) {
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
  persistChat(state, path, title, characterId, personaId, presetId, parsed.messages, existingFingerprints)
}

private suspend fun persistChat(
  state: SillyTavernRunState,
  path: String,
  title: String,
  characterId: Uuid,
  personaId: Uuid,
  presetId: Uuid,
  parsedMessages: List<ParsedSillyTavernMessage>,
  existingFingerprints: MutableSet<ChatImportFingerprint>,
) {
  val messages = parsedMessages.map { msg ->
    ImportedMessage(
      role = if (msg.isUser) MessageRole.User else MessageRole.Character,
      speakingCharacterId = if (msg.isUser) null else characterId,
      hidden = msg.hidden,
      swipes = msg.swipes,
      shownSwipe = msg.shownSwipe,
    )
  }
  val fingerprint = chatFingerprint(
    title = title,
    characterIds = listOf(characterId),
    messages = messages.map { msg ->
      val shown = msg.swipes[msg.shownSwipe]
      ChatFingerprintMessage(msg.role, msg.speakingCharacterId, msg.hidden, shown.text, shown.reasoning)
    },
  )
  if (fingerprint in existingFingerprints) {
    state.tracker.recordSkipped(path, title, BulkItemKind.Chat, BulkSkipReason.AlreadyInLibrary)
    return
  }
  val importedChat = ImportedChat(
    title = title,
    characterIds = listOf(characterId),
    personaId = personaId,
    presetId = presetId,
    messages = messages,
  )
  when (val saved = state.stores.chatImport.import(importedChat)) {
    is ImportChatResult.Imported -> {
      existingFingerprints += fingerprint
      state.tracker.recordImported(
        path,
        BulkImportedItem(title, BulkItemKind.Chat, saved.chatId, BulkImportedDetail.ChatMessages(messages.size)),
      )
    }
    ImportChatResult.StorageFull ->
      state.fail(path, BulkItemKind.Chat, BulkFileFailure.StorageFull)
    ImportChatResult.Failed ->
      state.fail(path, BulkItemKind.Chat, BulkFileFailure.CouldNotSave)
  }
}
