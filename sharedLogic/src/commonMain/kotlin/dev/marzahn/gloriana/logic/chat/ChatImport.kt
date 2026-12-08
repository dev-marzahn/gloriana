package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.chat.storage.ChatDao
import dev.marzahn.gloriana.logic.chat.storage.ChatWrites
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves

internal class ChatImport(
  private val dao: ChatDao,
  private val writes: ChatWrites,
  private val lorebookLinks: LorebookLinkSaves,
) {
  suspend fun import(chat: ImportedChat): ImportChatResult =
    failingAs({ if (it.isStorageFull()) ImportChatResult.StorageFull else ImportChatResult.Failed }) {
      ImportChatResult.Imported(writes.import(chat, lorebookLinks.ofChat(chat.lorebookIds)))
    }

  suspend fun existingFingerprints(): Set<ChatImportFingerprint> = dao.ids().mapNotNull { id ->
    val rows = dao.rows(id) ?: return@mapNotNull null
    val messages = dao.shownMessages(id).map { row ->
      ChatFingerprintMessage(
        role = row.message.role,
        speakingCharacterId = row.message.speakingCharacterId,
        hidden = row.message.hidden,
        text = row.shown.text,
        reasoning = row.shown.reasoning,
      )
    }
    chatFingerprint(
      title = rows.chat.title,
      characterIds = rows.characters.sortedBy { it.position }.map { it.characterId },
      messages = messages,
    )
  }.toSet()
}
