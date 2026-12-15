package dev.marzahn.gloriana.logic.fixtures

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.zip.ZipInputStream

private const val RESOURCE_ROOT = "/importSearchFixtures"
private const val TOOLS_DIR_PROPERTY = "gloriana.importSearchFixtureTools"
private const val BUNDLE_DIR_PROPERTY = "gloriana.importSearchFixtureBundle"

data class GeneratedCardEntry(
  val fileName: String,
  val name: String,
  val creator: String,
  val description: String,
  val creatorNotes: String,
  val tags: List<String>,
  val hasEmbeddedLorebook: Boolean,
  val embeddedLorebookName: String?,
  val embeddedLorebookKeys: List<String>,
  val embeddedLorebookContent: String?,
  val jsonBytes: ByteArray,
)

object ImportSearchFixtures {
  val rootDir: Path by lazy {
    val url = checkNotNull(ImportSearchFixtures::class.java.getResource(RESOURCE_ROOT)) {
      "Missing fixture root $RESOURCE_ROOT"
    }
    Paths.get(url.toURI())
  }

  val toolsDir: Path by lazy {
    val configured = System.getProperty(TOOLS_DIR_PROPERTY)
    val path = if (configured != null) {
      Paths.get(configured).toAbsolutePath().normalize()
    } else {
      Paths.get("..", "tools", "import-search-fixtures").toAbsolutePath().normalize()
    }
    check(Files.isDirectory(path)) { "Missing fixture tools directory $path" }
    path
  }

  val sillyTavernDataDir: Path
    get() = rootDir.resolve("sillytavern-data")

  val tavoExportsDir: Path
    get() = rootDir.resolve("tavo-exports")

  private val generatedBundleDir: Path by lazy {
    val configured = checkNotNull(System.getProperty(BUNDLE_DIR_PROPERTY)) {
      "Missing system property $BUNDLE_DIR_PROPERTY; run tests via Gradle :sharedLogic:jvmTest"
    }
    val path = Paths.get(configured).toAbsolutePath().normalize()
    check(Files.isDirectory(path)) { "Missing generated fixture bundle directory $path" }
    path
  }

  fun sillyTavernManifest(): SillyTavernFixtureManifest =
    Json.decodeFromString(Files.readString(sillyTavernDataDir.resolve("manifest.json")))

  fun tavoExportsManifest(): TavoExportsFixtureManifest =
    Json.decodeFromString(Files.readString(tavoExportsDir.resolve("manifest.json")))

  fun searchCorpusManifest(): SearchCorpusManifest =
    Json.decodeFromString(Files.readString(rootDir.resolve("search-corpus/manifest.json")))

  fun bulk500Manifest(): Bulk500Manifest =
    Json.decodeFromString(Files.readString(rootDir.resolve("bulk-500/manifest.json")))

  fun bulk500ZipBytes(): ByteArray =
    Files.readAllBytes(generatedBundleDir.resolve("bulk-500").resolve(bulk500Manifest().zipFileName))

  fun bulk500Cards(): List<GeneratedCardEntry> =
    readCardsFromZip(bulk500ZipBytes())

  fun searchCorpusCards(): List<GeneratedCardEntry> =
    readCardsFromZip(Files.readAllBytes(generatedBundleDir.resolve("search-corpus/characters.zip")))

  fun searchCorpusChats(): List<SearchChatSpec> =
    Json.decodeFromString(Files.readString(generatedBundleDir.resolve("search-corpus/chats.json")))

  private fun readCardsFromZip(zipBytes: ByteArray): List<GeneratedCardEntry> {
    val cards = mutableListOf<GeneratedCardEntry>()
    ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        if (!entry.isDirectory) {
          val bytes = zis.readBytes()
          val data = Json.parseToJsonElement(bytes.decodeToString()).jsonObject.getValue("data").jsonObject
          val book = data["character_book"]?.jsonObject
          val bookEntries = book?.get("entries")?.jsonArray?.map { it.jsonObject }.orEmpty()
          cards += GeneratedCardEntry(
            fileName = entry.name,
            name = data.getValue("name").jsonPrimitive.content,
            creator = data.getValue("creator").jsonPrimitive.content,
            description = data.getValue("description").jsonPrimitive.content,
            creatorNotes = data.getValue("creator_notes").jsonPrimitive.content,
            tags = data.getValue("tags").jsonArray.map { it.jsonPrimitive.content },
            hasEmbeddedLorebook = book != null,
            embeddedLorebookName = book?.get("name")?.jsonPrimitive?.content,
            embeddedLorebookKeys = bookEntries.flatMap { bookEntry ->
              bookEntry.getValue("keys").jsonArray.map { it.jsonPrimitive.content }
            },
            embeddedLorebookContent = bookEntries.singleOrNull()?.get("content")?.jsonPrimitive?.content,
            jsonBytes = bytes,
          )
        }
        entry = zis.nextEntry
      }
    }
    return cards
  }
}
