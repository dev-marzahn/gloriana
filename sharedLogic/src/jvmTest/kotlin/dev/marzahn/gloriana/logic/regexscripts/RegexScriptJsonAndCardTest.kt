package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.characters.CardFormat
import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.characters.ExportResult
import dev.marzahn.gloriana.logic.debug.RenderingFixtures
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScope
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScriptTarget
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class RegexScriptJsonAndCardTest {
  @Test
  fun eachFixtureScriptExportsToJsonEqualToItsSource() {
    val fixtureScripts = RenderingFixtures.all().flatMap { it.regexScripts }
    assertTrue(fixtureScripts.isNotEmpty())
    for (entry in fixtureScripts) {
      val parsed = checkNotNull(RegexScriptJson.fromJsonObject(entry.script, Uuid.random()))
      val exported = RegexScriptJson.toJsonObject(parsed)
      assertEquals(entry.script, exported, parsed.scriptName)
    }
  }

  @Test
  fun parseSupportsSingleScriptArrayAndPreservesUnknownFields() {
    val raw = """
      {
        "id": "custom-1",
        "scriptName": "With Extra",
        "findRegex": "/foo/g",
        "replaceString": "bar",
        "trimStrings": ["x"],
        "placement": [1, 2],
        "disabled": false,
        "markdownOnly": true,
        "promptOnly": false,
        "runOnEdit": true,
        "substituteRegex": 2,
        "minDepth": 0,
        "maxDepth": 5,
        "futureField": "kept"
      }
    """.trimIndent()
    val single = assertIs<RegexScriptJsonRead.Parsed>(RegexScriptJson.parse(raw, UuidV7IdFactory::newId))
    assertEquals(1, single.scripts.size)
    assertEquals(Json.parseToJsonElement(raw).jsonObject, RegexScriptJson.toJsonObject(single.scripts.single()))

    val listRead = assertIs<RegexScriptJsonRead.Parsed>(
      RegexScriptJson.parse("[$raw]", UuidV7IdFactory::newId),
    )
    assertEquals(1, listRead.scripts.size)
    assertEquals(RegexScriptJsonRead.NotRegexScripts, RegexScriptJson.parse("{\"not\":1}", UuidV7IdFactory::newId))
    assertEquals(RegexScriptJsonRead.NotRegexScripts, RegexScriptJson.parse("[]", UuidV7IdFactory::newId))
  }

  @Test
  fun characterCardEmbeddedScriptsImportAttachedAndEmbedAgainOnExport(@TempDir dir: Path) = runBlocking {
    val fixture = RenderingFixtures.byName("regex-to-html")
    val expectedScript = fixture.regexScripts.single().script
    CharacterLibrary(dir).use { library ->
      val path = dir.resolve("regex-to-html.json")
      Files.write(path, fixture.cardBytes())
      val imported = library.importedCharacter(DesktopPickedFile(path))

      val attached = library.regexScripts.forTarget(RegexScriptTarget.Character(imported.id))
      assertEquals(1, attached.size)
      assertEquals(setOf(RegexScope.Character), attached.single().scopes)
      assertEquals(expectedScript, RegexScriptJson.toJsonObject(attached.single()))

      val (exportResult, bytes) = library.export(imported.id, CardFormat.Json)
      assertIs<ExportResult.Saved>(exportResult)
      val exportedCard = Json.parseToJsonElement(bytes.decodeToString()).jsonObject
      val exportedScripts = exportedCard["data"]!!.jsonObject["extensions"]!!.jsonObject["regex_scripts"] as JsonArray
      assertEquals(1, exportedScripts.size)
      assertEquals(expectedScript, exportedScripts.single() as JsonObject)
    }
  }

  @Test
  fun legacyBooleanSubstituteRegexRoundTripsVerbatim() {
    val raw = """
      {
        "id": "legacy-bool",
        "scriptName": "Legacy",
        "findRegex": "/{{char}}/g",
        "replaceString": "X",
        "trimStrings": [],
        "placement": [2],
        "disabled": false,
        "markdownOnly": true,
        "promptOnly": false,
        "runOnEdit": false,
        "substituteRegex": true,
        "minDepth": null,
        "maxDepth": null
      }
    """.trimIndent()
    val source = Json.parseToJsonElement(raw).jsonObject
    val parsed = checkNotNull(RegexScriptJson.fromJsonObject(source, Uuid.random()))
    assertEquals(1, parsed.substituteRegex)
    assertEquals(source, RegexScriptJson.toJsonObject(parsed))
  }
}
