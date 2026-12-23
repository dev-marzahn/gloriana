package dev.marzahn.gloriana.logic.presets

import dev.marzahn.gloriana.logic.connection.Samplers
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.roles.PromptRole
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PresetReaderTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun entriesFollowTheGlobalOrderWithTheirSettings() = runTest {
    PresetLibrary(directory).use { library ->
      val preset = library.stored(library.imported("sillytavern-full.json").id)

      assertEquals("sillytavern-full", preset.name)
      assertEquals(
        listOf("main", "personaDescription", "charDescription", "chatHistory", "3f0c9a2e-tone", "jailbreak"),
        preset.content.entries.map { it.identifier },
      )
      val tone = preset.content.entries.single { it.identifier == "3f0c9a2e-tone" }
      assertEquals(EntryPlacement.InChat(depth = 2), tone.placement)
      assertEquals(PromptRole.User, tone.role)
      assertEquals("Tone reminder", tone.name)
      assertEquals("Keep the tone quiet and warm.", tone.text)
      val description = preset.content.entries.single { it.identifier == "charDescription" }
      assertFalse(description.enabled)
      assertTrue(description.filledByApp)
      assertEquals("[Carry on from where you stopped.]", preset.content.wrappers[WrapperPrompt.ContinueNudge])
      assertEquals("{{persona}}", preset.content.wrappers[WrapperPrompt.PersonaDescription])
    }
  }

  @Test
  fun withoutAnOrderListThePromptsAreTheEntriesAllOn() = runTest {
    PresetLibrary(directory).use { library ->
      val entries = library.stored(library.imported("only-prompts.json").id).content.entries

      assertEquals(listOf("main", "aside", "deep", "nodepth"), entries.map { it.identifier })
      assertTrue(entries.all { it.enabled })
      assertEquals("First main.", entries[0].text)
      val aside = entries[1]
      assertEquals("aside", aside.name)
      assertEquals(PromptRole.System, aside.role)
      assertEquals(EntryPlacement.Relative, aside.placement)
      assertEquals(EntryPlacement.InChat(0), entries[2].placement)
      assertEquals(EntryPlacement.InChat(4), entries[3].placement)
      assertEquals(PromptRole.System, entries[3].role)
    }
  }

  @Test
  fun theFirstOrderListServesWithoutAGlobalOneAndSkipsDanglingAndRepeatedItems() = runTest {
    PresetLibrary(directory).use { library ->
      val content = library.stored(library.imported("odd-order.json").id).content

      assertEquals(
        listOf("main" to true, "chatHistory" to false, "tail" to true),
        content.entries.map { it.identifier to it.enabled },
      )
      assertEquals(listOf("Early", "main", "chatHistory", "Late", "tail"), content.rows.map(::label))
      assertEquals(WrapperPrompt.Impersonation.shippedDefault, content.wrappers[WrapperPrompt.Impersonation])
      assertEquals("[Begin]", content.wrappers[WrapperPrompt.NewChat])
    }
  }

  @Test
  fun groupsAndThePersonaWrapperComeBackFromGlorianasOwnKey() = runTest {
    PresetLibrary(directory).use { library ->
      val preset = library.stored(library.imported("gloriana-groups.json").id)

      assertEquals(
        listOf("Setup", "main", "personaDescription", "Story", "chatHistory", "aside", "Empty"),
        preset.content.rows.map(::label),
      )
      assertEquals("[You are: {{persona}}]", preset.content.wrappers[WrapperPrompt.PersonaDescription])
    }
  }

  @Test
  fun aByteOrderMarkBeforeTheJsonIsRead() = runTest {
    val withMark = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + PresetCorpus.bytes("minimal.json")

    PresetLibrary(directory).use { library ->
      assertIs<PresetImportResult.Imported>(library.import.import(CorpusFile("marked.json", withMark)))
    }
  }

  @Test
  fun aQuotedEnabledOrMarkerReadsAsItsBoolean() = runTest {
    val file = """
      {"prompts": [{"identifier": "main", "marker": "true"}, {"identifier": "aside"}],
       "prompt_order": [{"character_id": 100001, "order": [
         {"identifier": "main", "enabled": "true"}, {"identifier": "aside", "enabled": "false"}]}]}
    """

    PresetLibrary(directory).use { library ->
      val result = library.import.import(CorpusFile("quoted.json", file.encodeToByteArray()))
      val entries = library.stored(assertIs<PresetImportResult.Imported>(result).id).content.entries

      assertEquals(listOf(true, false), entries.map { it.enabled })
      assertEquals(listOf(true, false), entries.map { it.filledByApp })
    }
  }

  @Test
  fun samplersThatArentFiniteNumbersAreNotRead() = runTest {
    val file = """{"prompts": [], "temperature": 1e999, "top_p": "0.5", "seed": 3}"""

    PresetLibrary(directory).use { library ->
      val result = library.import.import(CorpusFile("odd.json", file.encodeToByteArray()))
      val imported = assertIs<PresetImportResult.Imported>(result)
      assertEquals(PresetSamplers.of(Samplers(seed = 3)), imported.samplers)
    }
  }

  @Test
  fun aSeedBeyondTheDoublesWholeNumbersKeepsItsExactValue() = runTest {
    val file = """{"prompts": [], "seed": 9007199254740993, "top_k": 4.0}"""

    PresetLibrary(directory).use { library ->
      val result = library.import.import(CorpusFile("seed.json", file.encodeToByteArray()))
      assertEquals(
        PresetSamplers.of(Samplers(topK = 4, seed = 9_007_199_254_740_993)),
        assertIs<PresetImportResult.Imported>(result).samplers,
      )
    }
  }

  @Test
  fun topKAtOrBelowZeroANegativeSeedAndWholeNumbersBeyondALongSetNothing() = runTest {
    val files = listOf(
      """{"prompts": [], "top_k": -3, "seed": -1}""",
      """{"prompts": [], "top_k": 0, "seed": 1e20}""",
      """{"prompts": [], "top_k": 1e20, "seed": -9223372036854775809}""",
      """{"prompts": [], "top_k": 4.5, "seed": 1.5}""",
      """{"prompts": [], "seed": 9223372036854775808}""",
    )

    PresetLibrary(directory).use { library ->
      files.forEachIndexed { index, file ->
        val result = library.import.import(CorpusFile("limits-$index.json", file.encodeToByteArray()))
        assertTrue(assertIs<PresetImportResult.Imported>(result).samplers.isEmpty, file)
      }
    }
  }

  @Test
  fun aNegativeDepthInAFileReadsAsZeroAndSavesButANegativeEditIsRefused() = runTest {
    PresetLibrary(directory).use { library ->
      val preset = library.stored(library.imported("only-prompts.json").id)
      val deep = preset.content.entries[2]

      assertEquals(EntryPlacement.InChat(0), deep.placement)
      assertEquals(PresetSaveResult.Saved, library.repository.save(preset))
      assertEquals(preset, library.stored(preset.id))
      val negative = deep.copy(placement = EntryPlacement.InChat(-3))
      val rows = preset.content.rows.map { if (it == deep) negative else it }
      assertEquals(
        PresetSaveResult.Refused(setOf(PresetProblem.NegativeDepth(deep.id))),
        library.repository.save(preset.copy(content = preset.content.copy(rows = rows))),
      )
    }
  }

  @Test
  fun theContinuePostfixIsReadFromTheKeptFileAndASpaceStandsInForAnyOtherValue() = runTest {
    PresetLibrary(directory).use { library ->
      suspend fun postfixOf(vararg keys: Pair<String, JsonElement>) =
        library.stored(library.shippedWith(*keys)).content.continuePostfix

      assertEquals(ContinuePostfix.Space, postfixOf())
      assertEquals(ContinuePostfix.Empty, postfixOf("continue_postfix" to JsonPrimitive("")))
      assertEquals(ContinuePostfix.Space, postfixOf("continue_postfix" to JsonPrimitive(" ")))
      assertEquals(ContinuePostfix.Newline, postfixOf("continue_postfix" to JsonPrimitive("\n")))
      assertEquals(ContinuePostfix.TwoNewlines, postfixOf("continue_postfix" to JsonPrimitive("\n\n")))
      assertEquals(ContinuePostfix.Space, postfixOf("continue_postfix" to JsonPrimitive(" -- ")))
      assertEquals(ContinuePostfix.Space, postfixOf("continue_postfix" to JsonPrimitive(1)))
    }
  }

  @Test
  fun theContinuePostfixOutlivesASaveAndGoesBackOutOnExport() = runTest {
    PresetLibrary(directory).use { library ->
      val id = library.shippedWith("continue_postfix" to JsonPrimitive("\n"))
      val preset = library.stored(id)

      assertEquals(PresetSaveResult.Saved, library.repository.save(preset.copy(name = "Renamed")))

      assertEquals(ContinuePostfix.Newline, library.stored(id).content.continuePostfix)
      assertEquals(JsonPrimitive("\n"), library.exported(id)["continue_postfix"])
    }
  }

  @Test
  fun aSavedPostfixIsWhatReadsBackAndGoesOutOnExport() = runTest {
    PresetLibrary(directory).use { library ->
      val id = library.shippedWith("continue_postfix" to JsonPrimitive("\n"))
      val preset = library.stored(id)
      val edited = preset.copy(content = preset.content.copy(continuePostfix = ContinuePostfix.TwoNewlines))

      assertEquals(PresetSaveResult.Saved, library.repository.save(edited))

      assertEquals(ContinuePostfix.TwoNewlines, library.stored(id).content.continuePostfix)
      assertEquals(JsonPrimitive("\n\n"), library.exported(id)["continue_postfix"])
    }
  }

  @Test
  fun aSaveLeavesAKeptPostfixItCannotNameAsItWas() = runTest {
    PresetLibrary(directory).use { library ->
      val id = library.shippedWith("continue_postfix" to JsonPrimitive(" -- "))

      assertEquals(PresetSaveResult.Saved, library.repository.save(library.stored(id).copy(name = "Renamed")))

      assertEquals(JsonPrimitive(" -- "), library.exported(id)["continue_postfix"])
    }
  }

  private fun label(row: PresetRow) = when (row) {
    is PresetEntry -> row.identifier
    is PresetGroup -> row.name
  }
}
