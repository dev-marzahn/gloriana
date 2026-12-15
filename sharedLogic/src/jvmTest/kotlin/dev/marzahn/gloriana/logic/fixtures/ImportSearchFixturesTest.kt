package dev.marzahn.gloriana.logic.fixtures

import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.characters.ImporterCorpus
import dev.marzahn.gloriana.logic.characters.StoredKeptFields
import dev.marzahn.gloriana.logic.connection.Samplers
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.lorebook.file.CharacterFileNames
import dev.marzahn.gloriana.logic.lorebook.file.LorebookFileRead
import dev.marzahn.gloriana.logic.lorebook.file.LorebookJson
import dev.marzahn.gloriana.logic.presets.PresetImportFailure
import dev.marzahn.gloriana.logic.presets.PresetImportResult
import dev.marzahn.gloriana.logic.presets.PresetLibrary
import dev.marzahn.gloriana.logic.presets.PresetSampler
import dev.marzahn.gloriana.logic.presets.PresetSamplers
import dev.marzahn.gloriana.logic.regexscripts.RegexScriptJson
import dev.marzahn.gloriana.logic.regexscripts.RegexScriptJsonRead
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.stream.Collectors
import java.util.zip.ZipInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val MIN_SEARCH_CHARACTERS = 1_000
private const val MIN_SEARCH_CHATS = 200
private const val EXPECTED_BULK_COUNT = 500
private const val EXPECTED_SEARCH_PERSONAS = 30
private const val EXPECTED_SEARCH_LOREBOOKS = 30
private const val MAX_GENERATOR_MODULE_LINES = 500

class ImportSearchFixturesTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun generatorModulesStayUnderLineLimit() {
    val scripts = Files.walk(ImportSearchFixtures.toolsDir).use { stream ->
      stream.filter { Files.isRegularFile(it) && it.toString().endsWith(".mjs") }
        .sorted()
        .collect(Collectors.toList())
    }
    assertTrue(scripts.isNotEmpty())
    scripts.forEach { script ->
      val lineCount = Files.readAllLines(script).size
      assertTrue(lineCount < MAX_GENERATOR_MODULE_LINES, "$script has $lineCount lines")
    }
  }

  @Test
  fun sillyTavernCharactersLorebooksAndTagsMatchManifest() = runTest {
    val root = ImportSearchFixtures.sillyTavernDataDir
    val manifest = ImportSearchFixtures.sillyTavernManifest()
    assertEquals("1.19.1", manifest.sillyTavernVersion)

    val settings = Json.parseToJsonElement(Files.readString(root.resolve("settings.json"))).jsonObject
    val tagIdsByName = settings.getValue("tags").jsonArray.associate { element ->
      val obj = element.jsonObject
      obj.getValue("id").jsonPrimitive.content to obj.getValue("name").jsonPrimitive.content
    }
    assertEquals(manifest.tags, tagIdsByName)

    val tagMap = settings.getValue("tag_map").jsonObject.mapValues { (_, ids) ->
      ids.jsonArray.map { tagIdsByName.getValue(it.jsonPrimitive.content) }
    }

    val charFiles = listRegularFiles(root.resolve("characters"))
    assertEquals(manifest.counts.characters, charFiles.size)
    val observedCharacterTags = linkedMapOf<String, Set<String>>()
    CharacterLibrary(directory.resolve("st-chars")).use { library ->
      val pairs = charFiles.map { file ->
        val character = library.importedCharacter(CorpusFile(file.fileName.toString(), Files.readAllBytes(file)))
        val cardTags = assertIs<StoredKeptFields.Readable>(character.keptFields).fields.tags
        val mappedTags = tagMap[file.fileName.toString()].orEmpty()
        observedCharacterTags[character.fields.name] = (cardTags + mappedTags)
          .map { it.lowercase(Locale.ROOT) }
          .toSet()
        character.fields.name to character.fields.creator
      }
      assertEquals(pairs.size, pairs.toSet().size)
    }
    val expectedCharacterTags = manifest.characterTags.mapValues { (_, tags) ->
      tags.map { it.lowercase(Locale.ROOT) }.toSet()
    }
    assertEquals(expectedCharacterTags, observedCharacterTags)

    val worldFiles = listRegularFiles(root.resolve("worlds"))
    assertEquals(manifest.counts.lorebooks, worldFiles.size)
    worldFiles.forEach { file ->
      val parsed = LorebookJson.read(
        text = Files.readString(file),
        fallbackName = file.fileName.toString().removeSuffix(".json"),
        ids = UuidV7IdFactory,
        names = CharacterFileNames(emptyList()),
      )
      assertIs<LorebookFileRead.Read>(parsed, file.fileName.toString())
    }

    manifest.lorebookTagFilters.forEach { expected ->
      val lorebook = Json.parseToJsonElement(Files.readString(root.resolve(expected.file))).jsonObject
      val entries = lorebook.getValue("entries").jsonObject.values.map { it.jsonObject }
      val entry = entries.single { it.getValue("comment").jsonPrimitive.content == expected.comment }
      val filter = entry.getValue("characterFilter").jsonObject
      assertEquals(expected.exclude, filter.getValue("isExclude").jsonPrimitive.boolean, expected.comment)
      val tagIds = filter.getValue("tags").jsonArray.map { it.jsonPrimitive.content }
      assertEquals(expected.tagIds, tagIds)
      assertEquals(expected.expectedTagNames, tagIds.map { tagIdsByName.getValue(it) })
    }
  }

  @Test
  fun sillyTavernPresetsSecretsPersonasAndRegexMatchManifest() = runTest {
    val root = ImportSearchFixtures.sillyTavernDataDir
    val manifest = ImportSearchFixtures.sillyTavernManifest()
    val settings = Json.parseToJsonElement(Files.readString(root.resolve("settings.json"))).jsonObject

    val personas = settings.getValue("power_user").jsonObject.getValue("personas").jsonObject
    assertEquals(manifest.counts.personas, personas.size)
    personas.keys.forEach { avatar -> assertTrue(Files.isRegularFile(root.resolve("User Avatars/$avatar")), avatar) }

    val regexScripts = settings.getValue("extension_settings").jsonObject.getValue("regex").toString()
    val parsedRegex = assertIs<RegexScriptJsonRead.Parsed>(RegexScriptJson.parse(regexScripts, UuidV7IdFactory::newId))
    assertEquals(manifest.counts.regexScripts, parsedRegex.scripts.size)
    assertEquals(if (parsedRegex.scripts.isEmpty()) 0 else 1, manifest.counts.regexSets)

    val presetFiles = listRegularFiles(root.resolve("OpenAI Settings"))
    assertEquals(manifest.counts.presets, presetFiles.size)
    PresetLibrary(directory.resolve("st-presets")).use { library ->
      val voyagerPath = root.resolve(manifest.presetWithSamplers.file)
      val voyagerRaw = Files.readString(voyagerPath)
      listOf(
        manifest.markers.proxyUrl,
        manifest.markers.proxyPassword,
        manifest.markers.customUrl,
        manifest.markers.customHeaders,
        manifest.markers.customBody,
        manifest.markers.customExcludeBody,
      ).forEach { marker -> assertTrue(marker in voyagerRaw, marker) }
      val imported = assertIs<PresetImportResult.Imported>(
        library.import.import(CorpusFile(voyagerPath.fileName.toString(), Files.readAllBytes(voyagerPath))),
      )
      assertTrue(imported.credentialsSkipped)
      val exported = library.exported(imported.id).toString()
      manifest.markers.all.forEach { marker -> assertFalse(marker in exported, marker) }
      val expectedSamplers = PresetSamplers.of(
        Samplers(
          temperature = manifest.presetWithSamplers.temperature,
          topP = manifest.presetWithSamplers.topP,
          topK = manifest.presetWithSamplers.topK.toLong(),
          frequencyPenalty = manifest.presetWithSamplers.frequencyPenalty,
          presencePenalty = manifest.presetWithSamplers.presencePenalty,
          seed = manifest.presetWithSamplers.seed,
        ),
        mapOf(
          PresetSampler.WithoutConnectionField.TopA to 0.0,
          PresetSampler.WithoutConnectionField.MinP to 0.0,
          PresetSampler.WithoutConnectionField.RepetitionPenalty to 1.0,
        ),
      )
      assertEquals(expectedSamplers, imported.samplers)
    }

    val secretsText = Files.readString(root.resolve("secrets.json"))
    assertTrue(manifest.markers.secretKeyOpenAi in secretsText)
    assertTrue(manifest.markers.secretKeyClaude in secretsText)
  }

  @Test
  fun sillyTavernChatsAndSkippedFilesMatchManifest() {
    val root = ImportSearchFixtures.sillyTavernDataDir
    val manifest = ImportSearchFixtures.sillyTavernManifest()
    val characterNames = manifest.characterTags.keys
    val chatFiles = listRegularFilesRecursive(root.resolve("chats"))
    val (boundChats, orphanChats) = chatFiles.partition { it.parent.fileName.toString() in characterNames }
    assertEquals(manifest.counts.chats, boundChats.size)
    assertEquals(manifest.counts.chats, manifest.chats.size)
    assertEquals(manifest.counts.skippedOrphanChats, orphanChats.size)
    manifest.chats.forEach { chat ->
      assertTrue(chat.character in characterNames, chat.character)
      val lines = Files.readAllLines(root.resolve(chat.file)).filter { it.isNotBlank() }
      val header = Json.parseToJsonElement(lines.first()).jsonObject
      assertEquals(chat.character, header.getValue("character_name").jsonPrimitive.content, chat.file)
      assertEquals(chat.messageCount + 1, lines.size, chat.file)
    }

    val groupChats = listRegularFiles(root.resolve("group chats"))
    val groups = listRegularFiles(root.resolve("groups"))
    val themes = listRegularFiles(root.resolve("themes"))
    assertEquals(manifest.counts.skippedGroupChats, groupChats.size)
    assertEquals(manifest.counts.skippedThemes, themes.size)
    assertEquals(manifest.counts.skippedSettings, if (Files.isRegularFile(root.resolve("settings.json"))) 1 else 0)
    assertEquals(manifest.counts.skippedSecrets, if (Files.isRegularFile(root.resolve("secrets.json"))) 1 else 0)

    val expectedSkipped = (orphanChats + groupChats + groups + themes + listOf(root.resolve("secrets.json")))
      .map { root.relativize(it).toString().replace('\\', '/') }
      .sorted()
    assertEquals(expectedSkipped, manifest.skippedFiles.sorted())
  }

  @Test
  fun tavoExportsFixtureReadsEachSupportedKindAndSkipsOther() = runTest {
    val root = ImportSearchFixtures.tavoExportsDir
    val manifest = ImportSearchFixtures.tavoExportsManifest()
    val diskFiles = listRegularFiles(root)
      .map { it.fileName.toString() }
      .filter { it != "manifest.json" }
    assertEquals(diskFiles, manifest.files.map { it.file }.sorted())
    assertEquals(manifest.files.count { it.kind == "character" }, manifest.counts.characters)
    assertEquals(manifest.files.count { it.kind == "lorebook" }, manifest.counts.lorebooks)
    assertEquals(manifest.files.count { it.kind == "preset" }, manifest.counts.presets)
    assertEquals(manifest.files.count { it.kind == "regex" }, manifest.counts.regexSets)
    assertEquals(manifest.files.count { it.kind == "skipped" }, manifest.counts.skipped)

    val charEntry = manifest.files.single { it.kind == "character" }
    val lorebookEntry = manifest.files.single { it.kind == "lorebook" }
    val presetEntry = manifest.files.single { it.kind == "preset" }
    val regexEntry = manifest.files.single { it.kind == "regex" }
    val skippedEntry = manifest.files.single { it.kind == "skipped" }
    val charFile = root.resolve(charEntry.file)
    val lorebookFile = root.resolve(lorebookEntry.file)
    val presetFile = root.resolve(presetEntry.file)
    val regexFile = root.resolve(regexEntry.file)
    val skippedFile = root.resolve(skippedEntry.file)
    val skippedCorpusFile = CorpusFile(skippedFile.fileName.toString(), Files.readAllBytes(skippedFile))
    assertEquals(skippedEntry.file, skippedEntry.name)

    CharacterLibrary(directory.resolve("tavo-chars")).use { library ->
      val character = library.importedCharacter(CorpusFile(charFile.fileName.toString(), Files.readAllBytes(charFile)))
      assertEquals(charEntry.name, character.fields.name)
      assertEquals(FileImportResult.Failed(ImportFailure.NotACharacterCard), library.importOne(skippedCorpusFile))
    }

    val emptyNames = CharacterFileNames(emptyList())
    val lorebook = assertIs<LorebookFileRead.Read>(
      LorebookJson.read(Files.readString(lorebookFile), "fallback", UuidV7IdFactory, emptyNames),
    )
    assertEquals(lorebookEntry.name, lorebook.lorebook.name)
    assertIs<LorebookFileRead.NotALorebook>(
      LorebookJson.read(Files.readString(skippedFile), "fallback", UuidV7IdFactory, emptyNames),
    )

    PresetLibrary(directory.resolve("tavo-presets")).use { library ->
      val imported = assertIs<PresetImportResult.Imported>(
        library.import.import(CorpusFile(presetFile.fileName.toString(), Files.readAllBytes(presetFile))),
      )
      assertFalse(imported.credentialsSkipped)
      assertEquals(presetEntry.name, presetFile.fileName.toString().removeSuffix(".json"))
      assertEquals(PresetImportResult.Failed(PresetImportFailure.NotAPreset), library.import.import(skippedCorpusFile))
    }

    val parsedRegex = assertIs<RegexScriptJsonRead.Parsed>(
      RegexScriptJson.parse(Files.readString(regexFile), UuidV7IdFactory::newId),
    )
    assertEquals(listOf(regexEntry.name), parsedRegex.scripts.map { it.scriptName })
    assertIs<RegexScriptJsonRead.NotRegexScripts>(
      RegexScriptJson.parse(Files.readString(skippedFile), UuidV7IdFactory::newId),
    )
  }

  @Test
  fun searchCorpusMeetsScaleAndQueryExpectations() = runTest {
    val manifest = ImportSearchFixtures.searchCorpusManifest()
    val cards = ImportSearchFixtures.searchCorpusCards()
    assertTrue(cards.size >= MIN_SEARCH_CHARACTERS)
    assertEquals(manifest.counts.spotlightCharacters, manifest.spotlightCharacters.size)
    assertEquals(manifest.counts.totalCharacters, cards.size)
    assertEquals(manifest.counts.spotlightCharacters + manifest.counts.fillerCharacters, cards.size)
    assertEquals(cards.size, cards.map { it.name to it.creator }.toSet().size)
    assertTrue(cards.any { it.hasEmbeddedLorebook })
    assertTrue(cards.any { card -> card.name.any { it in '\u4e00'..'\u9fff' } })

    assertEquals(EXPECTED_SEARCH_PERSONAS, manifest.personas.size)
    assertEquals(manifest.counts.personas, manifest.personas.size)
    assertEquals(EXPECTED_SEARCH_LOREBOOKS, manifest.lorebooks.size)
    assertEquals(manifest.counts.lorebooks, manifest.lorebooks.size)

    val chats = ImportSearchFixtures.searchCorpusChats()
    assertTrue(chats.size >= MIN_SEARCH_CHATS)
    assertEquals(manifest.counts.spotlightChats, manifest.spotlightChats.size)
    assertEquals(manifest.counts.totalChats, chats.size)
    assertEquals(manifest.counts.spotlightChats + manifest.counts.fillerChats, chats.size)
    val fillerChats = chats.drop(manifest.spotlightChats.size)
    assertEquals(manifest.counts.fillerChatsWithSummary, fillerChats.count { it.summary != null })
    assertEquals(manifest.counts.fillerChatsWithoutSummary, fillerChats.count { it.summary == null })
    val cardNames = cards.map { it.name }.toSet()
    chats.forEach { chat -> assertTrue(chat.character in cardNames, chat.character) }

    val fillerBookSpec = manifest.fillerEmbeddedLorebook
    manifest.spotlightCharacters.forEachIndexed { index, spec ->
      val card = cards[index]
      assertEquals(spec.embeddedLorebook != null, card.hasEmbeddedLorebook, card.fileName)
      if (spec.embeddedLorebook != null) {
        assertEquals(spec.embeddedLorebook, card.embeddedLorebookName, card.fileName)
        assertEquals(listOf(spec.embeddedLorebook.lowercase(Locale.ROOT)), card.embeddedLorebookKeys, card.fileName)
        assertEquals("Lore for ${spec.name}.", card.embeddedLorebookContent, card.fileName)
      }
    }
    cards.drop(manifest.spotlightCharacters.size).forEachIndexed { zeroIndex, card ->
      val index = zeroIndex + 1
      val padded = index.toString().padStart(4, '0')
      val expectBook = index % fillerBookSpec.every == 0
      assertEquals(expectBook, card.hasEmbeddedLorebook, card.fileName)
      if (expectBook) {
        val expectedName = "${fillerBookSpec.namePrefix}$padded"
        assertEquals(expectedName, card.embeddedLorebookName, card.fileName)
        assertEquals(listOf(expectedName.lowercase(Locale.ROOT)), card.embeddedLorebookKeys, card.fileName)
        assertEquals("${fillerBookSpec.contentPrefix}$padded.", card.embeddedLorebookContent, card.fileName)
      }
    }

    assertTrue(manifest.expectedQueries.any { it.characterName != null })
    assertTrue(manifest.expectedQueries.any { it.id == "chat-summary-only-word" })
    assertTrue(manifest.expectedQueries.any { it.id == "char-cjk-substring" })
    val oracle = SearchCorpusOracle(manifest, cards, chats)
    manifest.expectedQueries.forEach { query ->
      assertEquals(query.expectedNames, oracle.evaluate(query), query.id)
    }

    CharacterLibrary(directory.resolve("search-sample")).use { library ->
      (cards.take(manifest.spotlightCharacters.size) + cards.last()).forEach { card ->
        val imported = library.importedCharacter(CorpusFile(card.fileName, card.jsonBytes))
        assertEquals(card.name, imported.fields.name)
      }
    }
  }

  @Test
  fun bulk500ZipHas500UniqueCharacterCards() = runTest {
    val manifest = ImportSearchFixtures.bulk500Manifest()
    assertEquals(EXPECTED_BULK_COUNT, manifest.count)
    val zipPath = ImportSearchFixtures.bulk500ZipPath()
    assertTrue(Files.size(zipPath) >= 250_000_000L, "Expected ~300 MB PNG zip, got ${Files.size(zipPath)} bytes")
    val cards = ImportSearchFixtures.bulk500Cards()
    assertEquals(EXPECTED_BULK_COUNT, cards.size)
    assertEquals(EXPECTED_BULK_COUNT, cards.map { it.name to it.creator }.toSet().size)
    assertTrue(cards.all { it.fileName.endsWith(".png") })

    java.util.zip.ZipFile(zipPath.toFile()).use { zip ->
      assertEquals(EXPECTED_BULK_COUNT, zip.size())
      CharacterLibrary(directory.resolve("bulk-sample")).use { library ->
        listOf(cards.first(), cards.last()).forEach { card ->
          val pngBytes = zip.getInputStream(zip.getEntry(card.fileName)).use { it.readBytes() }
          val imported = library.importedCharacter(CorpusFile(card.fileName, pngBytes))
          assertEquals(card.name, imported.fields.name)
        }
      }
    }
  }

  @Test
  fun importerCorpusCharxSharesATagInSameAndOtherLetterCaseWithCcv3Png() = runTest {
    CharacterLibrary(directory.resolve("corpus-tags")).use { library ->
      val pngKept = assertIs<StoredKeptFields.Readable>(
        library.importedCharacter(ImporterCorpus.ccv3PngFile).keptFields,
      )
      val charxKept = assertIs<StoredKeptFields.Readable>(
        library.importedCharacter(ImporterCorpus.charx).keptFields,
      )
      val pngTags = pngKept.fields.tags
      val charxTags = charxKept.fields.tags
      assertTrue(pngTags.any { tag -> charxTags.any { it == tag } })
      assertTrue(pngTags.any { tag -> charxTags.any { it != tag && it.equals(tag, ignoreCase = true) } })
    }
  }

  private fun listRegularFiles(dir: Path): List<Path> =
    Files.list(dir).use { stream -> stream.filter(Files::isRegularFile).sorted().collect(Collectors.toList()) }

  private fun listRegularFilesRecursive(dir: Path): List<Path> =
    Files.walk(dir).use { stream -> stream.filter(Files::isRegularFile).sorted().collect(Collectors.toList()) }
}
