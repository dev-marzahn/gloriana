package dev.marzahn.gloriana.logic.connection

import dev.marzahn.gloriana.logic.chat.storage.ChatReferences
import dev.marzahn.gloriana.logic.connection.storage.ConnectionWrites
import dev.marzahn.gloriana.logic.connection.storage.DefaultConnection
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.keys.TinkKeyVault
import dev.marzahn.gloriana.logic.keys.Vaults
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.logic.writing.WritingSettingsStore
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import kotlinx.coroutines.flow.first
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertIs
import kotlin.uuid.Uuid

internal fun GlorianaDatabase.defaultConnection(settings: LibrarySettings, clock: UpdatedAtClock): DefaultConnection =
  DefaultConnection(this, settings, connectionDao(), ChatReferences(chatReferenceDao(), clock))

class ConnectionLibrary(
  val directory: Path,
  val database: GlorianaDatabase = guardedGlorianaDatabase(directory),
  vaults: Vaults = Vaults(directory),
  faults: Faults = Faults.None,
  ids: IdFactory = UuidV7IdFactory,
  vaultAround: ConnectionLibrary.(KeyVault) -> KeyVault = { it },
) : AutoCloseable {
  val clock = TestClock(epochMillis = 1_000)
  private val updatedAt = UpdatedAtClock(clock)
  val settings = LibrarySettings(database, updatedAt)
  internal val vault: TinkKeyVault =
    vaults.start(faults = faults, stored = ConnectionsNeedingDataKeys(database.connectionDao()))
  internal val default = database.defaultConnection(settings, updatedAt)
  val lookup = ConnectionLookup(database.connectionDao(), default)
  val summarySettings = SummarySettingsStore(database, settings, lookup)
  val writingSettings = WritingSettingsStore(database, settings, lookup)
  private val writes = ConnectionWrites(
    database,
    default,
    Tombstones(database, updatedAt),
    listOf(summarySettings, writingSettings),
    updatedAt,
    faults,
  )
  val tokenFactors = ConnectionTokenFactors(database.connectionDao(), writes)
  val repository = ConnectionRepository(
    dao = database.connectionDao(),
    writes = writes,
    default = default,
    vault = vaultAround(vault),
    ids = ids,
    summaries = summarySettings,
  )

  suspend fun created(draft: ConnectionDraft): Connection =
    stored(assertIs<ConnectionSaveResult.Saved>(repository.create(draft)).connection.id)

  suspend fun stored(id: Uuid): Connection = checkNotNull(repository.connection(id).first())

  suspend fun list(): List<Connection> = repository.connections().first()

  suspend fun default(): Uuid? = lookup.default().first()

  fun dataKeyFileHolds(id: Uuid): Boolean =
    dataKeyFile().let { Files.exists(it) && id.toString() in Files.readString(it) }

  fun dataKeyFile(): Path = directory.resolve("keys/connections.json")

  override fun close() = database.close()
}

fun draft(
  name: String = "Wren's host",
  baseUrl: String = "https://api.example.com/v1",
  model: String = "model-1",
  key: KeyInput = KeyInput.Kept,
  headers: List<HeaderDraft> = emptyList(),
) = ConnectionDraft(
  fields = ConnectionFields(
    name = name,
    format = ApiFormat.OpenAiChatCompletions,
    baseUrl = baseUrl,
    model = model,
    samplers = Samplers(),
  ),
  key = key,
  headers = headers,
)

fun ConnectionDraft.withFields(change: (ConnectionFields) -> ConnectionFields) = copy(fields = change(fields))

fun entered(value: String) = HeaderValueInput.Entered(value)
