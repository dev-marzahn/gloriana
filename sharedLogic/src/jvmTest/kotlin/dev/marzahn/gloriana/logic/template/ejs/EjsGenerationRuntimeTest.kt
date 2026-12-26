package dev.marzahn.gloriana.logic.template.ejs

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.prompt.macros.ClockReading
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import dev.marzahn.gloriana.logic.template.engine.RegexOutcome
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptLimits
import dev.marzahn.gloriana.logic.template.engine.ScriptResult
import dev.marzahn.gloriana.logic.template.engine.ScriptSession
import dev.marzahn.gloriana.logic.template.engine.generousEngine
import dev.marzahn.gloriana.logic.template.engine.generousPerCall
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private val context = EjsContext(
  character = CharacterFields(name = "Ada"),
  persona = PersonaInPrompt("Sam", "", Pronouns.None),
  chatId = Uuid.random(),
  messages = emptyList(),
  lorebooks = emptyList(),
  moment = MacroMoment(ClockReading(0, utcOffsetSeconds = 0), seed = 0),
)

private class TrackedSession(private val session: ScriptSession) : ScriptSession by session {
  var closed = false

  override fun close() {
    closed = true
    session.close()
  }
}

private class TrackingEngine : ScriptEngine {
  val opened = mutableListOf<TrackedSession>()

  override fun open(limits: ScriptLimits): ScriptSession =
    TrackedSession(generousEngine.open(limits)).also { opened += it }
}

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
