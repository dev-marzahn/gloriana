package dev.marzahn.gloriana.logic.presets

import dev.marzahn.gloriana.logic.chat.storage.ChatReferences
import dev.marzahn.gloriana.logic.connection.ConnectionLibrary
import dev.marzahn.gloriana.logic.connection.GlobalModelSettings
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.files.MemoryDestination
import dev.marzahn.gloriana.logic.presets.file.PresetJsonReader
import dev.marzahn.gloriana.logic.presets.storage.DefaultPreset
import dev.marzahn.gloriana.logic.presets.storage.PresetWrites
import dev.marzahn.gloriana.logic.presets.storage.SHIPPED_PRESET_JSON
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.tagLinkStore
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

internal fun GlorianaDatabase.presetWrites(clock: UpdatedAtClock, faults: Faults = Faults.None): PresetWrites =
  PresetWrites(this, UuidV7IdFactory, clock, Tombstones(this, clock), faults, tagLinkStore(clock))

class PresetLibrary(
  directory: Path,
  database: GlorianaDatabase = guardedGlorianaDatabase(directory),
  faults: Faults = Faults.None,
) : AutoCloseable {
  val connections = ConnectionLibrary(directory, database = database, faults = faults)
  val settings = connections.settings
  private val updatedAt = UpdatedAtClock(connections.clock)
  private val chats = ChatReferences(database.chatReferenceDao(), updatedAt)
  internal val writes = database.presetWrites(updatedAt, faults)
  private val reader = PresetJsonReader(UuidV7IdFactory)
  internal val default = DefaultPreset(database, settings, database.presetDao(), writes, chats)
  val repository = PresetRepository(database.presetDao(), writes, UuidV7IdFactory, default)
  val lookup = PresetLookup(database.presetDao(), default)
  val import = PresetImport(writes, reader)
  val global = GlobalModelSettings(settings)
  val offer = SamplerOffer(connections.repository, connections.lookup, global)

  suspend fun imported(corpusName: String): PresetImportResult.Imported =
    assertIs<PresetImportResult.Imported>(import.import(PresetCorpus.file(corpusName)))

  suspend fun shippedWith(vararg keys: Pair<String, JsonElement>): Uuid {
    val file = JsonObject(Json.parseToJsonElement(SHIPPED_PRESET_JSON).jsonObject + keys)
    val imported = import.import(CorpusFile("Shipped.json", file.toString().toByteArray()))
    return assertIs<PresetImportResult.Imported>(imported).id
  }

  suspend fun readable(id: Uuid): StoredPreset.Readable = assertIs<StoredPreset.Readable>(repository.preset(id).first())

  suspend fun stored(id: Uuid): Preset = readable(id).preset

  suspend fun exported(id: Uuid): JsonObject {
    val destination = MemoryDestination()
    assertEquals(PresetExportResult.Exported, repository.export(id, destination))
    return Json.parseToJsonElement(destination.bytes.decodeToString()).jsonObject
  }

  override fun close() = connections.close()
}

object PresetCorpus {
  val presets = listOf(
    "sillytavern-1.19.1.json",
    "sillytavern-full.json",
    "gloriana-groups.json",
    "minimal.json",
    "only-prompts.json",
    "odd-order.json",
    "gloriana-not-object.json",
  )

  val keysNeverStored = setOf(
    "temperature", "top_p", "top_k", "frequency_penalty", "presence_penalty", "seed", "top_a", "min_p",
    "repetition_penalty", "openai_max_context", "openai_max_tokens", "reverse_proxy", "proxy_password",
    "custom_url", "custom_include_body", "custom_exclude_body", "custom_include_headers", "vertexai_region",
    "vertexai_express_project_id", "azure_base_url", "azure_deployment_name", "workers_ai_account_id",
  )

  fun bytes(name: String): ByteArray =
    checkNotNull(PresetCorpus::class.java.getResourceAsStream("/presets/$name")) { name }.use { it.readBytes() }

  fun file(name: String) = CorpusFile(name, bytes(name))

  fun json(name: String): JsonObject = Json.parseToJsonElement(bytes(name).decodeToString()).jsonObject

  fun storedPart(name: String) = JsonObject(json(name) - keysNeverStored)
}
