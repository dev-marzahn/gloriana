package dev.marzahn.gloriana.logic.debug

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.storage.DatabaseOpenedAtStart
import dev.marzahn.gloriana.logic.testing.stopBeforeItsDatabaseCloses
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val nothingLogged = ProblemLog { message, cause -> throw AssertionError("Logged: $message", cause) }

class RenderingFixturesTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun everyFixtureAndCapturedGoldenLoadsWithDistinctCharacters() {
    val expectedNames = listOf(
      "native-html-css",
      "javascript",
      "unsupported-css",
      "regex-to-html",
      "summarisation-regex",
      "ejs-with-macros",
      "broken-ejs",
      "invalid-regex",
      "hostile-web-script",
      "remote-font-and-script",
      "styled-messages",
    )
    assertEquals(expectedNames, RenderingFixtures.names)

    val fixtures = RenderingFixtures.all()
    val identities = fixtures.map { fixture ->
      val data = fixture.card.getValue("data").jsonObject
      data.getValue("name").jsonPrimitive.content to data.getValue("creator").jsonPrimitive.content
    }
    assertEquals(fixtures.size, identities.toSet().size)

    fixtures.forEach { fixture ->
      val golden = RenderingFixtures.golden(fixture.name)
      assertTrue(golden.sillyTavernVersion.isNotBlank(), fixture.name)
      assertEquals(fixture.name, golden.fixture)
      assertEquals(fixture.expectedTier, golden.expectedTier)
      assertTrue(golden.greetingHtml.isNotBlank(), fixture.name)
      assertTrue(golden.greetingText.isNotBlank(), fixture.name)
      assertEquals(fixture.regexScripts.size, golden.regexOutputs.size, fixture.name)
    }
  }

  @Test
  fun ejsFixturesCaptureEvaluatedOutputAndBrokenEjsError() {
    val ejsFixture = RenderingFixtures.byName("ejs-with-macros")
    val ejsGreeting = ejsFixture.card.getValue("data").jsonObject.getValue("first_mes").jsonPrimitive.content
    assertTrue("<%" in ejsGreeting)
    val ejsGolden = RenderingFixtures.golden("ejs-with-macros")
    assertFalse(ejsGolden.promptTemplateVersion.isNullOrBlank())
    assertTrue("EJS with Macros" in ejsGolden.greetingText)
    assertTrue("(first, beacon: lit)" in ejsGolden.greetingText)
    assertFalse("<%" in ejsGolden.greetingHtml)

    val brokenFixture = RenderingFixtures.byName("broken-ejs")
    val brokenGreeting = brokenFixture.card.getValue("data").jsonObject.getValue("first_mes").jsonPrimitive.content
    assertTrue("<%" in brokenGreeting)
    val brokenGolden = RenderingFixtures.golden("broken-ejs")
    assertFalse(brokenGolden.promptTemplateVersion.isNullOrBlank())
    assertFalse(brokenGolden.ejsError.isNullOrBlank())
    assertTrue("Unclosed EJS" in brokenGolden.greetingText)
  }

  @Test
  fun everyRegexScriptCarriesAllSillyTavernFieldsAndMatchesEmbeddedCardScripts() {
    val requiredKeys = setOf(
      "id",
      "scriptName",
      "findRegex",
      "replaceString",
      "trimStrings",
      "placement",
      "disabled",
      "markdownOnly",
      "promptOnly",
      "runOnEdit",
      "substituteRegex",
      "minDepth",
      "maxDepth",
    )
    val fixtures = RenderingFixtures.all()
    assertEquals(
      setOf("regex-to-html", "summarisation-regex", "invalid-regex"),
      fixtures.filter { it.regexScripts.isNotEmpty() }.map { it.name }.toSet(),
    )
    fixtures.forEach { fixture ->
      fixture.regexScripts.forEach { entry ->
        assertEquals(requiredKeys, entry.script.keys, entry.script["scriptName"]?.toString())
      }
      val embedded = fixture.card.getValue("data").jsonObject
        .getValue("extensions").jsonObject["regex_scripts"]
        ?.jsonArray?.map { it.jsonObject }
        .orEmpty()
      val characterScoped = fixture.regexScripts
        .filter { it.scope == RenderingFixtureScope.Character }
        .map { it.script }
      assertEquals(characterScoped, embedded, fixture.name)
    }
    val summary = RenderingFixtures.byName("summarisation-regex")
    assertEquals("MARKER-SUMMARY-REGEX", summary.marker)
    val summaryOutput = RenderingFixtures.golden("summarisation-regex").regexOutputs.single().output
    assertTrue(summaryOutput.contains("MARKER-SUMMARY-REGEX"))
  }

  @Test
  fun debuggableBuildLoadsEveryFixtureOnceWhenSwitchIsOn() = runTest {
    val libraryDir = enableFixtureSwitch(directory.resolve("library"))
    withFixtureLoader { repository, load ->
      val switches = DebugHooks(LibraryDirectory { libraryDir }, DebuggableBuild { true })
      val imported = load(switches)
      assertEquals(RenderingFixtures.names.size, imported.size)
      imported.forEach { assertIs<FileImportResult.Imported>(it) }

      val skipped = load(switches)
      assertEquals(RenderingFixtures.names.size, skipped.size)
      skipped.forEach { assertEquals(FileImportResult.LeftOut, it) }
      assertEquals(RenderingFixtures.names.size, repository.characters().first().size)
    }
  }

  @Test
  fun releaseBuildAndUnsetSwitchLoadNoFixtures() = runTest {
    val libraryDir = enableFixtureSwitch(directory.resolve("library-off"))
    withFixtureLoader { repository, load ->
      val releaseSwitches = DebugHooks(LibraryDirectory { libraryDir }, DebuggableBuild { false })
      assertEquals(emptyList(), load(releaseSwitches))
      assertEquals(emptyList(), load(DebugSwitches.None))
      assertEquals(emptyList(), repository.characters().first())
    }
  }

  private fun enableFixtureSwitch(libraryDir: Path): Path {
    val hooksFile = libraryDir.resolve("debug/hooks.properties")
    Files.createDirectories(hooksFile.parent)
    Files.writeString(hooksFile, "${RenderingFixtureSwitch.Load.key}=on\n")
    return libraryDir
  }

  private suspend fun withFixtureLoader(
    block: suspend (CharacterRepository, suspend (DebugSwitches) -> List<FileImportResult>) -> Unit,
  ) {
    CharacterLibrary(directory).use { library ->
      val scope = ApplicationScope { throw it }
      try {
        val databaseOpened = DatabaseOpenedAtStart(library.database, scope)
        block(library.repository) { switches ->
          RenderingFixturesAtStart(
            characters = library.repository,
            switches = switches,
            log = nothingLogged,
            database = databaseOpened,
            scope = scope,
          ).loaded.await()
        }
      } finally {
        scope.stopBeforeItsDatabaseCloses()
      }
    }
  }
}
