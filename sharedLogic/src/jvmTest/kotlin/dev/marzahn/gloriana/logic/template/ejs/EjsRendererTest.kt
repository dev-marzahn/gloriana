package dev.marzahn.gloriana.logic.template.ejs

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookScope
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.prompt.macros.ClockReading
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import dev.marzahn.gloriana.logic.template.engine.generousPerTask
import dev.marzahn.gloriana.logic.variables.VariableChange
import dev.marzahn.gloriana.logic.variables.VariableScope
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

private val chatId = Uuid.parse("6f1c2a3b-0000-4000-8000-000000000001")

private const val MARCH_5_2024_14_07_UTC = 1_709_647_620_000L

private fun message(role: MessageRole, text: String, hidden: Boolean = false) = ChatMessage(
  Uuid.random(),
  0,
  role,
  null,
  hidden,
  Swipe(Uuid.random(), 0, text, "", SwipeEnd.Complete),
  1,
  failedNewSwipe = null,
)

private val ada = CharacterFields(
  name = "Ada",
  description = "Keeps a lighthouse.",
  personality = "Patient.",
  systemPrompt = "Stay in the lighthouse.",
)

private val harbor = Lorebook(
  id = Uuid.random(),
  name = "Harbor",
  global = false,
  entries = listOf(
    LorebookEntry(Uuid.random(), LorebookEntryFields(comment = "Tides", content = "High at <%= 3 + 3 %>.")),
    LorebookEntry(Uuid.random(), LorebookEntryFields(comment = "Bell", content = "It rings.", disabled = true)),
  ),
)

private val context = EjsContext(
  character = ada,
  persona = PersonaInPrompt("Sam", "", Pronouns.None),
  chatId = chatId,
  messages = listOf(
    message(MessageRole.Character, "Welcome."),
    message(MessageRole.User, "Hello there."),
    message(MessageRole.Character, "The tide is high."),
    message(MessageRole.User, "A secret.", hidden = true),
    message(MessageRole.User, "Where is the bell?"),
  ),
  lorebooks = listOf(AppliedLorebook(harbor, LorebookScope.Chat)),
  moment = MacroMoment(ClockReading(MARCH_5_2024_14_07_UTC, utcOffsetSeconds = 3600), seed = 7),
)

private fun EjsRenderer.rendering(variables: Variables = Variables.None, vararg fields: String): List<EjsResult> =
  runBlocking { forGeneration(context).use { generation -> fields.map { generation.render(it, variables) } } }

private fun rendering(variables: Variables = Variables.None, vararg fields: String): List<EjsResult> =
  ejsInTests.rendering(variables, *fields)

private fun rendered(field: String, variables: Variables = Variables.None): EjsResult.Rendered =
  assertIs<EjsResult.Rendered>(rendering(variables, field).single())

private fun text(field: String, variables: Variables = Variables.None): String = rendered(field, variables).text

private fun chat(vararg pairs: Pair<String, String>) = Variables(chat = mapOf(*pairs), global = emptyMap())

class EjsRendererTest {
  @Test
  fun aFieldWithoutATagComesBackAsWritten() {
    assertEquals(EjsResult.Rendered("Plain {{char}} text.", emptyList()), rendered("Plain {{char}} text."))
  }

  @Test
  fun anExpressionWritesItsValue() {
    assertEquals("Two and two: 4.", text("Two and two: <%= 2 + 2 %>."))
  }

  @Test
  fun getvarReadsTheChatVariableThenTheGlobalOne() {
    val variables = Variables(chat = mapOf("mood" to "calm"), global = mapOf("mood" to "wild", "day" to "3"))

    assertEquals("calm 3 wild none", text(
      "<%= getvar('mood') %> <%= getvar('day') + 0 %> <%= getvar('mood', 'global') %> " +
        "<%= getvar('missing', { defaults: 'none' }) %>",
      variables,
    ))
  }

  @Test
  fun setvarWritesTheChatVariableAndReturnsTheValue() {
    val result = rendered("<%= setvar('mood', 'calm') %>/<%= getvar('mood') %><% setvar('day', 2, 'global') %>")

    assertEquals("calm/calm", result.text)
    assertEquals(
      listOf(
        VariableChange.Set(VariableScope.Chat, "mood", "calm"),
        VariableChange.Set(VariableScope.Global, "day", "2"),
      ),
      result.writes,
    )
  }

  @Test
  fun incvarAddsOneOrTheAmountToANumber() {
    val result = rendered("<%= incvar('turns') %> <%= incvar('turns', 5) %>", chat("turns" to "2"))

    assertEquals("3 8", result.text)
    assertEquals(VariableChange.Set(VariableScope.Chat, "turns", "8"), result.writes.last())
  }

  @Test
  fun decvarTakesOneOrTheAmountAway() {
    assertEquals("1 -2", text("<%= decvar('turns') %> <%= decvar('turns', 3) %>", chat("turns" to "2")))
  }

  @Test
  fun delvarRemovesTheVariable() {
    val result = rendered("<% delvar('mood') %>[<%= getvar('mood') %>]", chat("mood" to "calm"))

    assertEquals("[]", result.text)
    assertEquals(listOf(VariableChange.Remove(VariableScope.Chat, "mood")), result.writes)
  }

  @Test
  fun getcharGivesTheCharacterCard() {
    assertEquals(
      """
      <Ada>
      System: Stay in the lighthouse.
      name: Ada
      personality: Patient.
      description: Keeps a lighthouse.
      </Ada>
      """.trimIndent(),
      text("<%= getchar() %>"),
    )
    assertEquals(
      "Ada: Patient.",
      text("<% const open = '<' + '%=', close = '%' + '>' %>" +
        "<%= getchar('Ada', `\${open} name \${close}: \${open} personality \${close}`) %>"),
    )
    assertEquals("[]", text("[<%= getchar('Someone else') %>]"))
  }

  @Test
  fun getwiGivesALorebookEntryRendered() {
    assertEquals(
      "High at 6./It rings./High at 6./[]",
      text("<%= await getwi('Tides') %>/<%= await getwi('Bell') %>/<%= await getwi('Harbor', /^Ti/) %>/" +
        "[<%= await getwi('Missing') %>]"),
    )
  }

  @Test
  fun getChatMessageCountsFromEitherEnd() {
    assertEquals(
      "Welcome.|Where is the bell?|Hello there.|A secret.",
      text("<%= getChatMessage(0) %>|<%= getChatMessage(-1) %>|<%= getChatMessage(0, 'user') %>|" +
        "<%= getChatMessage(0, 'system') %>"),
    )
  }

  @Test
  fun getChatMessagesTakesTheFirstOrLastOrARange() {
    assertEquals(
      "Welcome.,Hello there.|A secret.,Where is the bell?|Hello there.,The tide is high.|Where is the bell?|",
      text("<%= getChatMessages(2) %>|<%= getChatMessages(-2) %>|<%= getChatMessages(1, 3) %>|" +
        "<%= getChatMessages(-1, 'user') %>|<%= getChatMessages(0) %>"),
    )
  }

  @Test
  fun matchChatMessagesLooksAtTheLastTwoMessages() {
    assertEquals(
      "true false true false",
      text("<%= matchChatMessages('bell') %> <%= matchChatMessages('tide') %> " +
        "<%= matchChatMessages(['bell', /secret/], { and: false }) %> " +
        "<%= matchChatMessages(['bell', 'secret'], { and: true }) %>"),
    )
  }

  @Test
  fun printWritesIntoTheField() {
    assertEquals("a-b", text("<% print('a'); print('-'); print('b') %>"))
  }

  @Test
  fun theChatsNamesAndLastMessagesAreThere() {
    assertEquals(
      "Ada Sam $chatId|Where is the bell?|The tide is high.",
      text("<%= char %> <%= user %> <%= chat_id %>|<%= lastUserMessage %>|<%= lastCharMessage %>"),
    )
  }

  @Test
  fun anythingElseTheExtensionOffersThrowsANamedError() {
    val result = assertIs<EjsResult.Failed>(rendering(Variables.None, "<% execute('/echo hi') %>").single())

    assertEquals("<% execute('/echo hi') %>", result.text)
    assertEquals(EjsError.Threw("EjsUnavailableError: execute is not available in Gloriana", line = 1), result.error)
  }

  @Test
  fun brokenEjsKeepsTheFieldAsWrittenWithTheError() {
    val result = assertIs<EjsResult.Failed>(rendering(Variables.None, "Before <% if ( %> after").single())

    assertEquals("Before <% if ( %> after", result.text)
    val error = assertIs<EjsError.Threw>(result.error)
    assertTrue(error.message.startsWith("SyntaxError"), error.message)
  }

  @Test
  fun aThrowReportsItsLine() {
    val result = assertIs<EjsResult.Failed>(rendering(Variables.None, "one\ntwo\n<% null.x %>").single())

    assertEquals(3, assertIs<EjsError.Threw>(result.error).line)
  }

  @Test
  fun anEndlessLoopStopsAtTheFieldLimitAndLaterFieldsStillRender() {
    val (looped, after) = timedEjs(perCall = 250.milliseconds, perTask = generousPerTask)
      .rendering(Variables.None, "<% for (;;) {} %>", "<%= 1 + 1 %>")

    assertEquals(EjsResult.Failed("<% for (;;) {} %>", EjsError.FieldOutOfTime), looped)
    assertEquals(EjsResult.Rendered("2", emptyList()), after)
  }

  @Test
  fun fieldsPastTheGenerationLimitStopWithThatError() {
    val looping = "<% for (;;) {} %>"
    val results = timedEjs(perCall = 250.milliseconds, perTask = 600.milliseconds)
      .rendering(Variables.None, *Array(4) { looping })

    assertEquals(EjsResult.Failed(looping, EjsError.GenerationOutOfTime), results.last())
  }

  @Test
  fun noWayThroughDateReachesTheRealClock() {
    val field = "<%= new Date().constructor.now() %> <%= Date.prototype.constructor.now() %> " +
      "<%= typeof Object.getPrototypeOf(Date).now %>"

    assertEquals("$MARCH_5_2024_14_07_UTC $MARCH_5_2024_14_07_UTC undefined", text(field))
  }

  @Test
  fun aFieldCannotReplaceTheClockTheSeedOrGlorianaForTheFieldsAfterIt() {
    val tampering = "<% try { Math.random = () => 0.5 } catch (e) {} %>" +
      "<% try { Date.now = () => 1 } catch (e) {} %>" +
      "<% try { Date = null } catch (e) {} %>" +
      "<% try { Math = null } catch (e) {} %>" +
      "<% try { gloriana = null } catch (e) {} %>"
    val reading = "<%= Date.now() %> <%= Math.random() %>"

    val afterTampering = rendering(Variables.None, tampering, reading).last()

    assertEquals(rendering(Variables.None, reading).single(), afterTampering)
  }

  @Test
  fun aFieldCannotStartGlorianaAgain() {
    val field = "<% gloriana.start('{}') %>"

    assertEquals(
      EjsResult.Failed(field, EjsError.Threw("Error: Gloriana has already started", line = 1)),
      rendering(Variables.None, field).single(),
    )
  }

  @Test
  fun theLocalScopeWritesTheChatAndAnUnknownScopeThrowsANamedError() {
    assertEquals(
      listOf(VariableChange.Set(VariableScope.Chat, "mood", "calm")),
      rendered("<% setvar('mood', 'calm', 'local') %>").writes,
    )
    val unknown = "<% setvar('mood', 'calm', 'chat') %>"
    val failed = assertIs<EjsResult.Failed>(rendering(Variables.None, unknown).single())
    assertTrue(assertIs<EjsError.Threw>(failed.error).message.contains("'chat'"), "${failed.error}")
  }

  @Test
  fun aFieldUsingTooMuchMemoryStopsWithThatError() {
    val field = "<%= 'x'.repeat(40 * 1024 * 1024).length %>"

    assertEquals(EjsResult.Failed(field, EjsError.OutOfMemory), rendering(Variables.None, field).single())
  }

  @Test
  fun aFailedFieldWritesNoVariables() {
    val result = rendering(Variables.None, "<% setvar('mood', 'calm'); null.x %>", "<%= getvar('mood') ?? 'unset' %>")

    assertEquals(EjsResult.Rendered("unset", emptyList()), result.last())
  }

  @Test
  fun dateAndRandomFollowTheGivenClockAndSeed() {
    val field = "<%= Date.now() %> <%= new Date().getHours() %> <%= Math.random() %>"
    val first = text(field)

    assertTrue(first.startsWith("$MARCH_5_2024_14_07_UTC 15 0."), first)
    assertEquals(first, text(field))
  }
}
