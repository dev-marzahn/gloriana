package dev.marzahn.gloriana.logic.template.ejs

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.prompt.macros.ClockReading
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import dev.marzahn.gloriana.logic.template.engine.QuickJsScriptEngine
import dev.marzahn.gloriana.logic.template.engine.RegexOutcome
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptLimits
import dev.marzahn.gloriana.logic.template.engine.ScriptResult
import dev.marzahn.gloriana.logic.template.engine.ScriptSession
import dev.marzahn.gloriana.logic.template.engine.generousPerCall
import dev.marzahn.gloriana.logic.template.engine.generousPerTask
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

private val context = EjsContext(
  character = CharacterFields(name = "Ada"),
  persona = PersonaInPrompt("Sam", "", Pronouns.None),
  chatId = Uuid.random(),
  messages = emptyList(),
  lorebooks = emptyList(),
  moment = MacroMoment(ClockReading(0, utcOffsetSeconds = 0), seed = 0),
)

private val keyLimit = 5.milliseconds

private class TrackedSession(private val session: ScriptSession) : ScriptSession by session {
  var closed = false

  override fun close() {
    closed = true
    session.close()
  }
}

private class TrackingEngine : ScriptEngine {
  private val engine = QuickJsScriptEngine()
  val opened = mutableListOf<TrackedSession>()

  override fun open(limits: ScriptLimits): ScriptSession {
    val generousLimits = limits.copy(perCall = generousPerCall, perTask = generousPerTask)
    return TrackedSession(engine.open(generousLimits)).also { opened += it }
  }
}

private suspend fun EjsGeneration.slowKey() = regex("(a+)+$", "", "a".repeat(40) + "b", keyLimit)

private suspend fun EjsGeneration.fastKey() = regex("lit", "", "the lantern is lit", generousPerCall)

private val litAt = ScriptResult.Value(RegexOutcome.Match(index = 15, groups = listOf("lit")))

class EjsGenerationRuntimeTest {
  @Test
  fun regexKeysAndTemplatesShareTheGenerationsOneRuntime() = runBlocking {
    val engine = TrackingEngine()

    EjsRenderer(engine, ResourceEjsLibrary).forGeneration(context).use { generation ->
      assertEquals(litAt, generation.fastKey())
      assertEquals(EjsResult.Rendered("4", emptyList()), generation.render("<%= 2 + 2 %>", Variables.None))
      assertEquals(litAt, generation.fastKey())
    }

    assertEquals(1, engine.opened.size)
    assertEquals(true, engine.opened.single().closed)
  }

  @Test
  fun slowRegexKeysLeaveTheTemplateBudgetWhole() = runBlocking {
    val keysOverTheTemplateBudget = (EjsRenderer.limits.perTask / keyLimit).toInt() + 20

    ejsInTests.forGeneration(context).use { generation ->
      repeat(keysOverTheTemplateBudget) { assertEquals(ScriptResult.OutOfTime, generation.slowKey()) }

      assertEquals(EjsResult.Rendered("4", emptyList()), generation.render("<%= 2 + 2 %>", Variables.None))
    }
  }

  @Test
  fun aBrokenInstallClosesItsRuntimeAndRegexKeysRunInAFreshOne() = runBlocking {
    val engine = TrackingEngine()
    val broken = EjsLibrary { "throw new Error('broken library')" }

    EjsRenderer(engine, broken).forGeneration(context).use { generation ->
      assertIs<EjsResult.Failed>(generation.render("<%= 2 + 2 %>", Variables.None))
      assertEquals(listOf(true), engine.opened.map { it.closed }.take(1))

      assertEquals(litAt, generation.fastKey())
    }

    assertEquals(listOf(true, true), engine.opened.map { it.closed })
  }
}
