package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.debug.RenderingFixtures
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoment
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.template.engine.QuickJsScriptEngine
import dev.marzahn.gloriana.logic.variables.VariableSession
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

@Serializable
private data class CapturedRegexGoldens(
  val sillyTavernVersion: String,
  val macros: Map<String, String>,
  val cases: List<CapturedRegexCase>,
)

@Serializable
private data class CapturedRegexCase(
  val name: String,
  val placement: Int,
  val mode: String,
  val depth: Int? = null,
  val input: String,
  val script: JsonObject,
  val output: String,
)

class RegexScriptRunnerTest {
  private val engine = QuickJsScriptEngine(Dispatchers.Default)

  private fun macros(
    charName: String = "Scout",
    userName: String = "Traveler",
  ): MacroContext = MacroContext.inChat(
    character = CharacterFields(name = charName),
    characterPronouns = Pronouns.None,
    persona = PersonaInPrompt(name = userName, description = "", pronouns = Pronouns.None),
    moment = fixedMoment,
    chatId = UuidV7IdFactory.newId(),
    variables = VariableSession(Variables.None),
  )

  private fun withMatcher(block: suspend (RegexMatcher) -> Unit) = runBlocking {
    val limits = RegexScriptRunner.sessionLimits.copy(perCall = GENEROUS_LIMIT, perTask = 30.seconds)
    engine.open(limits).use { session ->
      val matcher = RegexMatcher { pattern, flags, text, _ ->
        session.regexMatches(pattern, flags, text, GENEROUS_LIMIT)
      }
      block(matcher)
    }
  }

  private fun script(
    name: String = "Test",
    findRegex: String,
    replaceString: String,
    trimStrings: List<String> = emptyList(),
    placement: List<Int> = listOf(RegexPlacement.AiOutput.code),
    disabled: Boolean = false,
    markdownOnly: Boolean = false,
    promptOnly: Boolean = false,
    runOnEdit: Boolean = false,
    substituteRegex: Int = 0,
    minDepth: Int? = null,
    maxDepth: Int? = null,
    summarisationOnly: Boolean = false,
  ) = RegexScript(
    id = Uuid.random(),
    scriptName = name,
    findRegex = findRegex,
    replaceString = replaceString,
    trimStrings = trimStrings,
    placement = placement,
    disabled = disabled,
    markdownOnly = markdownOnly,
    promptOnly = promptOnly,
    runOnEdit = runOnEdit,
    substituteRegex = substituteRegex,
    minDepth = minDepth,
    maxDepth = maxDepth,
    summarisationOnly = summarisationOnly,
  )

  @Test
  fun capturedSillyTavernGoldensMatchForEveryPlacementAndFlag() = withMatcher { matcher ->
    val raw = checkNotNull(
      javaClass.getResourceAsStream("/regexGoldens/sillytavern-1.19.1.json"),
    ).bufferedReader().use { it.readText() }
    val suite = Json.decodeFromString<CapturedRegexGoldens>(raw)
    assertEquals("1.19.1", suite.sillyTavernVersion)
    assertTrue(suite.cases.size >= 20)
    val ctx = macros(
      charName = checkNotNull(suite.macros["char"]),
      userName = checkNotNull(suite.macros["user"]),
    )
    for (case in suite.cases) {
      val parsed = checkNotNull(RegexScriptJson.fromJsonObject(case.script, Uuid.random()))
      val placement = checkNotNull(RegexPlacement.entries.firstOrNull { it.code == case.placement })
      val mode = when (case.mode) {
        "display" -> RegexRunMode.Display
        "prompt" -> RegexRunMode.Prompt
        else -> error("Unknown mode: ${case.mode}")
      }
      val result = RegexScriptRunner.runAll(
        scripts = listOf(parsed),
        rawText = case.input,
        placement = placement,
        mode = mode,
        macros = ctx,
        matcher = matcher,
        depth = case.depth,
      )
      assertEquals(case.output, result.text, case.name)
      assertEquals(emptyList(), result.errors, case.name)
    }
  }

  @Test
  fun capturedSillyTavernFixturesMatchGoldenOutputs() = withMatcher { matcher ->
    val fixturesWithRegex = RenderingFixtures.all().filter { it.regexScripts.isNotEmpty() }
    assertTrue(fixturesWithRegex.isNotEmpty())
    for (fixture in fixturesWithRegex) {
      val golden = RenderingFixtures.golden(fixture.name)
      assertEquals(fixture.regexScripts.size, golden.regexOutputs.size, fixture.name)
      fixture.regexScripts.zip(golden.regexOutputs).forEach { (fixtureEntry, expected) ->
        val parsed = checkNotNull(RegexScriptJson.fromJsonObject(fixtureEntry.script, Uuid.random()))
        val result = RegexScriptRunner.runOne(parsed, expected.input, macros(), matcher)
        assertEquals(expected.output, result.text, "${fixture.name}/${expected.scriptName}")
        if (fixtureEntry.valid) {
          assertEquals(emptyList(), result.errors, "${fixture.name}/${expected.scriptName}")
        } else {
          assertEquals(1, result.errors.size, "${fixture.name}/${expected.scriptName}")
          assertIs<RegexFailureReason.InvalidPattern>(result.errors.single().reason)
        }
      }
    }
  }

  @Test
  fun eachFlagBehavesAsJavaScriptDoes() = withMatcher { matcher ->
    val global = script(findRegex = "/cat/g", replaceString = "dog")
    assertEquals("dog and dog", RegexScriptRunner.runOne(global, "cat and cat", macros(), matcher).text)

    val nonGlobal = script(findRegex = "/cat/", replaceString = "dog")
    assertEquals("dog and cat", RegexScriptRunner.runOne(nonGlobal, "cat and cat", macros(), matcher).text)

    val caseInsensitive = script(findRegex = "/cat/gi", replaceString = "dog")
    assertEquals("dog and dog", RegexScriptRunner.runOne(caseInsensitive, "Cat and CAT", macros(), matcher).text)

    val multiline = script(findRegex = "/^line/gm", replaceString = "row")
    assertEquals("row 1\nrow 2", RegexScriptRunner.runOne(multiline, "line 1\nline 2", macros(), matcher).text)

    val dotAll = script(findRegex = "/<tag>(.*?)<\\/tag>/gs", replaceString = "[$1]")
    assertEquals("[a\nb]", RegexScriptRunner.runOne(dotAll, "<tag>a\nb</tag>", macros(), matcher).text)

    val unicode = script(findRegex = "/\\p{Emoji_Presentation}/gu", replaceString = "*")
    assertEquals("hi *!", RegexScriptRunner.runOne(unicode, "hi \uD83D\uDE00!", macros(), matcher).text)

    val plainWithoutDelimiters = script(findRegex = "hello", replaceString = "world")
    assertEquals("world there", RegexScriptRunner.runOne(plainWithoutDelimiters, "hello there", macros(), matcher).text)
  }

  @Test
  fun replacementSupportsNumberedNamedMatchMacroTrimStringsAndMacros() = withMatcher { matcher ->
    val numberedAndTrim = script(
      findRegex = "/\\[(\\w+):([^\\]]+)\\]/g",
      replaceString = "{{user}} sees $1={{MATCH}} ($2)",
      trimStrings = listOf("extra ", "{{char}}"),
    )
    val result = RegexScriptRunner.runOne(
      numberedAndTrim,
      "[HP:extra 50 Scout]",
      macros(charName = "Scout", userName = "Ada"),
      matcher,
    )
    assertEquals("Ada sees HP=[HP:50 ] (50 )", result.text)

    val named = script(
      findRegex = "/(?<who>\\w+)=(?<val>\\d+)/g",
      replaceString = "\$<who>->\$<val>",
    )
    assertEquals("hp->42", RegexScriptRunner.runOne(named, "hp=42", macros(), matcher).text)
  }

  @Test
  fun substituteRegexSubstitutesMacrosRawOrEscapedInFindRegex() = withMatcher { matcher ->
    val ctx = macros(charName = "Dr. A+B")

    val none = script(findRegex = "/{{char}}/g", replaceString = "X", substituteRegex = 0)
    assertEquals("Dr. A+B", RegexScriptRunner.runOne(none, "Dr. A+B", ctx, matcher).text)

    val raw = script(findRegex = "/{{char}}/g", replaceString = "X", substituteRegex = 1)
    assertEquals("X", RegexScriptRunner.runOne(raw, "Dr! AAAB", ctx, matcher).text)

    val escaped = script(findRegex = "/{{char}} (\\w+)/g", replaceString = "[$1]", substituteRegex = 2)
    assertEquals("[here]", RegexScriptRunner.runOne(escaped, "Dr. A+B here", ctx, matcher).text)
    assertEquals("Dr! AAAB here", RegexScriptRunner.runOne(escaped, "Dr! AAAB here", ctx, matcher).text)
  }

  @Test
  fun eachPlacementAppliesOnlyToMatchingScripts() = withMatcher { matcher ->
    val byPlacement = RegexPlacement.entries.map { placement ->
      script(
        name = placement.name,
        findRegex = "/tag/g",
        replaceString = placement.name,
        placement = listOf(placement.code),
        markdownOnly = true,
      )
    }
    for (placement in RegexPlacement.entries) {
      val run = RegexScriptRunner.runAll(byPlacement, "tag", placement, RegexRunMode.Display, macros(), matcher)
      assertEquals(placement.name, run.text)
    }
  }

  @Test
  fun modesAndDisabledFilterCorrectly() = withMatcher { matcher ->
    val displayOnly = script(name = "Display", findRegex = "/a/g", replaceString = "D", markdownOnly = true)
    val promptOnly = script(name = "Send", findRegex = "/a/g", replaceString = "P", promptOnly = true)
    val bothFlags = script(
      name = "Both",
      findRegex = "/b/g",
      replaceString = "B",
      markdownOnly = true,
      promptOnly = true,
    )
    val receiveOnly = script(name = "Receive", findRegex = "/c/g", replaceString = "R")
    val receiveAndEdit = script(name = "ReceiveEdit", findRegex = "/d/g", replaceString = "E", runOnEdit = true)
    val disabled = script(
      name = "Disabled",
      findRegex = "/a/g",
      replaceString = "X",
      disabled = true,
      markdownOnly = true,
    )
    val scripts = listOf(displayOnly, promptOnly, bothFlags, receiveOnly, receiveAndEdit, disabled)

    val displayRun =
      RegexScriptRunner.runAll(scripts, "abcd", RegexPlacement.AiOutput, RegexRunMode.Display, macros(), matcher)
    assertEquals("DBcd", displayRun.text)
    assertEquals(listOf("Display", "Both"), displayRun.rewrittenBy)

    val promptRun =
      RegexScriptRunner.runAll(scripts, "abcd", RegexPlacement.AiOutput, RegexRunMode.Prompt, macros(), matcher)
    assertEquals("PBcd", promptRun.text)
    assertEquals(listOf("Send", "Both"), promptRun.rewrittenBy)

    val receiveRun =
      RegexScriptRunner.runAll(scripts, "abcd", RegexPlacement.AiOutput, RegexRunMode.Receive, macros(), matcher)
    assertEquals("abRE", receiveRun.text)
    assertEquals(listOf("Receive", "ReceiveEdit"), receiveRun.rewrittenBy)

    val editRun =
      RegexScriptRunner.runAll(scripts, "abcd", RegexPlacement.AiOutput, RegexRunMode.Edit, macros(), matcher)
    assertEquals("abcE", editRun.text)
    assertEquals(listOf("ReceiveEdit"), editRun.rewrittenBy)
  }

  @Test
  fun tavoTimingValuesAndSillyTavernFlagsMapToAllFiveTimings() {
    val expected = listOf(
      Triple("display", RegexTiming.Display, Triple(true, false, false)),
      Triple("send", RegexTiming.Send, Triple(false, true, false)),
      Triple("sendAndDisplay", RegexTiming.SendAndDisplay, Triple(true, true, false)),
      Triple("receive", RegexTiming.Receive, Triple(false, false, false)),
      Triple("editAndReceive", RegexTiming.ReceiveAndEdit, Triple(false, false, true)),
    )
    for ((tavo, timing, flags) in expected) {
      assertEquals(timing, RegexTiming.fromTavo(tavo))
      assertEquals(tavo, timing.tavoValue)
      assertEquals(flags.first, timing.markdownOnly)
      assertEquals(flags.second, timing.promptOnly)
      assertEquals(flags.third, timing.runOnEdit)
      assertEquals(timing, RegexTiming.fromFlags(flags.first, flags.second, flags.third))
    }
    assertEquals(RegexTiming.Receive, RegexTiming.fromTavo(null))
    assertEquals(RegexTiming.Receive, RegexTiming.fromTavo(""))
    assertEquals(null, RegexTiming.fromTavo("unknown"))
  }

  @Test
  fun depthLimitsFilterCorrectly() = withMatcher { matcher ->
    val depthLimited = listOf(
      script(findRegex = "/a/g", replaceString = "L", markdownOnly = true, minDepth = 1, maxDepth = 3),
    )

    assertEquals(
      "a",
      RegexScriptRunner.runAll(
        depthLimited,
        "a",
        RegexPlacement.AiOutput,
        RegexRunMode.Display,
        macros(),
        matcher,
        depth = 0,
      ).text,
    )
    assertEquals(
      "L",
      RegexScriptRunner.runAll(
        depthLimited,
        "a",
        RegexPlacement.AiOutput,
        RegexRunMode.Display,
        macros(),
        matcher,
        depth = 2,
      ).text,
    )
    assertEquals(
      "a",
      RegexScriptRunner.runAll(
        depthLimited,
        "a",
        RegexPlacement.AiOutput,
        RegexRunMode.Display,
        macros(),
        matcher,
        depth = 4,
      ).text,
    )
  }

  @Test
  fun invalidAndTimedOutRegexLeaveTextUnchangedWithError() {
    withMatcher { matcher ->
      val invalid = script(name = "Broken", findRegex = "/[unclosed/g", replaceString = "nope")
      val invalidResult = RegexScriptRunner.runOne(invalid, "keep me", macros(), matcher)
      assertEquals("keep me", invalidResult.text)
      assertEquals(1, invalidResult.errors.size)
      assertIs<RegexFailureReason.InvalidPattern>(invalidResult.errors.single().reason)
    }

    runBlocking {
      engine.open(RegexScriptRunner.sessionLimits).use { session ->
        val catastrophic = script(name = "Slow", findRegex = "/(a+)+$/", replaceString = "nope")
        val slowInput = "a".repeat(40) + "b"
        val timeoutResult = RegexScriptRunner.runOne(catastrophic, slowInput, macros(), session::regexMatches)
        assertEquals(slowInput, timeoutResult.text)
        assertEquals(1, timeoutResult.errors.size)
        assertEquals(RegexFailureReason.OutOfTime, timeoutResult.errors.single().reason)
      }
    }
  }

  private companion object {
    val GENEROUS_LIMIT = 5.seconds
  }
}
