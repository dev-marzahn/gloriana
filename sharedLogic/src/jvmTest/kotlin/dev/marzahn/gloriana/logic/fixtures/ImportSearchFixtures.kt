package dev.marzahn.gloriana.logic.fixtures

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Base64
import java.util.zip.ZipFile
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

  fun bulk500ZipPath(): Path =
    generatedBundleDir.resolve("bulk-500").resolve(bulk500Manifest().zipFileName)

  fun bulk500Cards(): List<GeneratedCardEntry> =
    readCardsFromZipFile(bulk500ZipPath())

  fun searchCorpusSillyTavernDir(): Path =
    generatedBundleDir.resolve("search-corpus/sillytavern-data")

  fun searchCorpusCards(): List<GeneratedCardEntry> =
    readCardsFromZip(Files.readAllBytes(generatedBundleDir.resolve("search-corpus/characters.zip")))

  fun searchCorpusChats(): List<SearchChatSpec> =
    Json.decodeFromString(Files.readString(generatedBundleDir.resolve("search-corpus/chats.json")))

  private fun readCardsFromZipFile(zipPath: Path): List<GeneratedCardEntry> {
    val cards = mutableListOf<GeneratedCardEntry>()
    ZipFile(zipPath.toFile()).use { zip ->
      val entries = zip.entries()
      while (entries.hasMoreElements()) {
        val entry = entries.nextElement()
        if (entry.isDirectory) continue
        val jsonBytes = if (entry.name.endsWith(".png", ignoreCase = true)) {
          zip.getInputStream(entry).use { extractCcv3JsonFromPng(it) }
        } else {
          zip.getInputStream(entry).use { it.readBytes() }
        }
        cards += parseGeneratedCardEntry(entry.name, jsonBytes)
      }
    }
    return cards
  }

  private fun readCardsFromZip(zipBytes: ByteArray): List<GeneratedCardEntry> {
    val cards = mutableListOf<GeneratedCardEntry>()
    ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        if (!entry.isDirectory) {
          cards += parseGeneratedCardEntry(entry.name, zis.readBytes())
        }
        entry = zis.nextEntry
      }
    }
    return cards
  }

  private fun parseGeneratedCardEntry(fileName: String, jsonBytes: ByteArray): GeneratedCardEntry {
    val data = Json.parseToJsonElement(jsonBytes.decodeToString()).jsonObject.getValue("data").jsonObject
    val book = data["character_book"]?.jsonObject
    val bookEntries = book?.get("entries")?.jsonArray?.map { it.jsonObject }.orEmpty()
    return GeneratedCardEntry(
      fileName = fileName,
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
      jsonBytes = jsonBytes,
    )
  }

  private fun extractCcv3JsonFromPng(stream: java.io.InputStream): ByteArray {
    val data = DataInputStream(stream)
    val sig = ByteArray(8)
    data.readFully(sig)
    while (true) {
      val length = data.readInt()
      val type = ByteArray(4).also { data.readFully(it) }.decodeToString()
      if (type == "tEXt") {
        val payload = ByteArray(length).also { data.readFully(it) }
        data.readInt()
        val sep = payload.indexOf(0)
        if (sep > 0 && payload.decodeToString(0, sep) == "ccv3") {
          val base64 = payload.decodeToString(sep + 1, payload.size)
          return Base64.getDecoder().decode(base64)
        }
      } else {
        skipFully(data, length.toLong() + 4L)
        if (type == "IEND") error("PNG has no ccv3 chunk")
      }
    }
  }

  private fun skipFully(stream: DataInputStream, bytes: Long) {
    var remaining = bytes
    while (remaining > 0) {
      val skipped = stream.skip(remaining)
      if (skipped <= 0) {
        if (stream.read() < 0) error("Unexpected EOF in PNG")
        remaining--
      } else {
        remaining -= skipped
      }
    }
  }
}
