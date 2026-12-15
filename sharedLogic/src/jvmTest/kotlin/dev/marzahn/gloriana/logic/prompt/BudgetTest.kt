package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.EntryRole
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoment
import dev.marzahn.gloriana.logic.summary.MessageRange
import dev.marzahn.gloriana.logic.summary.Snippet
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.template.ejs.ejsInTests
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val MESSAGE_LENGTH = 10

private fun entry(identifier: String, text: String = "", filledByApp: Boolean = false) = PresetEntry(
  Uuid.random(),
  identifier,
  identifier,
  text,
  filledByApp,
  true,
  EntryRole.System,
  EntryPlacement.Relative,
)

private fun message(index: Int, role: MessageRole = MessageRole.User, hidden: Boolean = false) =
  ChatMessage(
    Uuid.random(),
    index.toLong(),
    role,
    null,
    hidden,
    Swipe(Uuid.random(), 0, "message-%02d".format(index), "", SwipeEnd.Complete),
    swipeCount = 1,
    failedNewSwipe = null,
  )

private val source = PromptSource(
  CharacterFields(name = "Ada"),
  Pronouns.None,
  PersonaInPrompt("Sam", "", Pronouns.None),
  PresetContent(
    listOf(entry("main", "System."), entry("chatHistory", filledByApp = true)),
    WrapperPrompts.Defaults,
    ContinuePostfix.Default,
  ),
  lorebooks = emptyList(),
  cast = ChatCast.Empty,
)

private fun assembled(
  messages: List<ChatMessage>,
  contextTokens: Int = Int.MAX_VALUE,
  format: ApiFormat = ApiFormat.OpenAiChatCompletions,
  counter: TokenCounter = lengthCounter(),
  promptSource: PromptSource = source,
): AssembledPrompt = runBlocking {
  val target = target(contextTokens, format)
  PromptAssembly(counter, ejsInTests).assemble(
    promptSource, messages, PromptAsk.NextReply, fixedMoment, Uuid.random(), target, Variables.None,
  )
}

private val AssembledPrompt.messageIds: List<Uuid>
  get() = sections.mapNotNull { it.message?.id }

private val AssembledPrompt.droppedIds: List<Uuid>
  get() = dropped.map { assertNotNull(it.message).id }

private val CountedSection.origin: SectionOrigin
  get() = assertIs<CountedSection.Single>(this).origin

class BudgetTest {
  private val messages = (1..5).map(::message)
  private val whole = assembled(messages)

  @Test
  fun aPromptWithinItsBudgetDropsNothing() {
    val withHidden = messages + message(6, hidden = true)

    val prompt = assembled(withHidden, contextTokens = contextFor(whole.total.tokens + MESSAGE_LENGTH))

    assertEquals(messages.map { it.id }, prompt.messageIds)
    assertEquals(emptyList(), prompt.dropped)
  }

  @Test
  fun aPromptOverItsBudgetDropsTheOldestMessagesFirstAndListsThem() {
    val prompt = assembled(messages, contextTokens = contextFor(whole.total.tokens - 2 * MESSAGE_LENGTH))

    assertEquals(messages.take(2).map { it.id }, prompt.droppedIds)
    assertEquals(messages.drop(2).map { it.id }, prompt.messageIds)
    assertEquals(whole.total.tokens - 2 * MESSAGE_LENGTH, prompt.total.tokens)
  }

  @Test
  fun oneTokenOverDropsOneWholeMessage() {
    val prompt = assembled(messages, contextTokens = contextFor(whole.total.tokens - 1))

    assertEquals(listOf(messages.first().id), prompt.droppedIds)
  }

  @Test
  fun theLatestMessageIsSentEvenWhenItAloneIsOverTheBudget() {
    val prompt = assembled(messages, contextTokens = contextFor(1))

    assertEquals(messages.dropLast(1).map { it.id }, prompt.droppedIds)
    assertEquals(listOf(messages.last().id), prompt.messageIds)
    assertTrue(prompt.total.tokens > 1)
  }

  @Test
  fun eachSectionCarriesItsOriginAndCountAndTheTotalIsTheirSum() {
    assertEquals(
      listOf(SectionOrigin.Entry("main", filledWith = null), SectionOrigin.NewChat) +
        messages.map { SectionOrigin.Message(it.id, it.role) },
      whole.sections.map { it.origin },
    )
    whole.sections.forEach { assertEquals(it.section.text.length, it.count.tokens) }
    assertEquals(whole.sections.sumOf { it.count.tokens }, whole.total.tokens)
    assertEquals(CountKind.Exact, whole.total.kind)
  }

  @Test
  fun estimatedSectionsMakeAnEstimatedTotal() {
    val prompt = assembled(messages, counter = lengthCounter(CountKind.Estimate))

    assertEquals(CountKind.Estimate, prompt.total.kind)
  }

  @Test
  fun anOpeningTurnTheFormatAddsToAPromptOfOnlySystemTextIsASectionOfItsOwnAndCounts() {
    val prompt = assembled(emptyList(), format = ApiFormat.AnthropicMessages)

    val opening = prompt.sections.last()
    assertEquals(SectionOrigin.OpeningTurn, opening.origin)
    assertEquals(SectionRole.User, opening.section.role)
    assertEquals(prompt.sections.sumOf { it.count.tokens }, prompt.total.tokens)
  }

  @Test
  fun aPromptOpenedByTheCharacterGetsNoOpeningTurn() {
    val prompt = assembled(listOf(message(1, MessageRole.Character), message(2)), format = ApiFormat.AnthropicMessages)

    assertTrue(prompt.sections.none { it.origin == SectionOrigin.OpeningTurn })
  }

  @Test
  fun budgetTrimsOnlyWithinTheVerbatimWindowAndKeepsTheSummary() {
    val snippet = Snippet(Uuid.random(), Uuid.random(), 0, 0, "Summary of 1-2.", null, false, MessageRange(1, 2), null)
    val summarySource = PromptSource(
      source.character,
      source.characterPronouns,
      source.persona,
      PresetContent(
        listOf(entry("main", "System."), entry("summary", "{{summary}}"), entry("chatHistory", filledByApp = true)),
        WrapperPrompts.Defaults,
        ContinuePostfix.Default,
      ),
      lorebooks = emptyList(),
      cast = ChatCast.Empty,
      summary = PromptSummary(listOf(snippet), lastCoveredPosition = 2),
    )
    val fullWithSummary = assembled(messages, promptSource = summarySource)

    val trimmed = assembled(
      messages,
      contextTokens = contextFor(fullWithSummary.total.tokens - MESSAGE_LENGTH),
      promptSource = summarySource,
    )

    assertEquals(listOf(messages[2].id), trimmed.droppedIds)
    assertEquals(listOf(messages[3].id, messages[4].id), trimmed.messageIds)
    assertTrue(trimmed.sections.any { it.section.text == "Summary of 1-2." })
  }
}
