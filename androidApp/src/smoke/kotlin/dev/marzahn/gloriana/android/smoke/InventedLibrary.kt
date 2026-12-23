package dev.marzahn.gloriana.android.smoke

import android.content.res.AssetManager
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.BulkImporter
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.CharacterSaveResult
import dev.marzahn.gloriana.logic.characters.CharacterSaves
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.ChatChangeResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.chat.ChatSummary
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.ConnectionDraft
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.ConnectionSaveResult
import dev.marzahn.gloriana.logic.connection.KeyInput
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

private const val LIBRARY_FOLDER = "library"
private const val CHARACTER_AVATAR = "mira-vale.png"

private val InventedKinds = setOf(
  BulkItemKind.Character,
  BulkItemKind.Persona,
  BulkItemKind.Lorebook,
  BulkItemKind.Preset,
  BulkItemKind.Chat,
)

private val InventedConnection = ConnectionDraft(
  fields = ConnectionFields(
    name = "Practice Host",
    format = ApiFormat.OpenAiChatCompletions,
    baseUrl = "https://host.example/v1",
    model = FAKE_MODEL_ID,
  ),
  key = KeyInput.Entered("an-invented-key"),
)

internal class InventedLibrary(
  private val assets: AssetManager,
  private val importer: BulkImporter,
  private val characters: CharacterRepository,
  private val characterSaves: CharacterSaves,
  private val connections: ConnectionRepository,
  private val chats: ChatRepository,
  scope: ApplicationScope,
) {
  val filled: Deferred<Unit> = scope.async(start = CoroutineStart.LAZY) {
    val storedChats = chats.chats().first()
    if (storedChats.none(::tookLastFillStep)) {
      check(storedChats.isEmpty() && connections.connections().first().isEmpty()) {
        "The invented library is only partly filled. Clear the app's data and start again."
      }
      fill()
    }
  }

  private suspend fun fill() {
    val connectionId = createConnection()
    val imported = importFolder()
    giveAvatar(imported.getValue(BulkItemKind.Character))
    val chatId = imported.getValue(BulkItemKind.Chat)
    changeChat(chatId, ChatSettingChange.Preset(imported.getValue(BulkItemKind.Preset)))
    changeChat(chatId, ChatSettingChange.Connection(connectionId))
  }

  private fun tookLastFillStep(chat: ChatSummary): Boolean = chat.connectionId != null

  private suspend fun createConnection(): Uuid {
    val saved = connections.create(InventedConnection)
    check(saved is ConnectionSaveResult.Saved) { "The invented Connection wasn't saved: $saved" }
    return saved.connection.id
  }

  private suspend fun importFolder(): Map<BulkItemKind, Uuid> {
    val outcome = importer.import(
      source = BulkImportSource.SillyTavernDataFolder(AssetFolder(assets, LIBRARY_FOLDER)),
      alreadyInLibrary = AlreadyInLibraryQuestion { error("${it.fileName} is in the library already") },
    )
    check(outcome is ImportOutcome.Completed) { "The invented library wasn't imported: $outcome" }
    check(outcome.report.failed.isEmpty()) { "Parts of the invented library failed: ${outcome.report.failed}" }
    val imported = outcome.report.imported.associate { it.kind to it.id }
    val missing = InventedKinds - imported.keys
    check(missing.isEmpty()) { "Parts of the invented library are missing: $missing" }
    return imported
  }

  private suspend fun giveAvatar(characterId: Uuid) {
    val stored = characters.storedCharacter(characterId).first()
    check(stored is StoredCharacter.Readable) { "The invented Character can't be read: $stored" }
    val picked = characterSaves.pickAvatar(assets.pickedFile(CHARACTER_AVATAR))
    check(picked is AvatarPick.Picked) { "The invented avatar wasn't stored: $picked" }
    val loaded = CharacterDraft.of(stored.character)
    val saved = characterSaves.save(characterId, loaded, loaded.copy(avatar = picked.avatar))
    check(saved is CharacterSaveResult.Saved) { "The invented Character wasn't saved: $saved" }
  }

  private suspend fun changeChat(chatId: Uuid, change: ChatSettingChange) {
    val result = chats.change(chatId, change)
    check(result == ChatChangeResult.Changed) { "The invented chat didn't take $change: $result" }
  }
}
