package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.EntryRole
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoment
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
    0,
    role,
    null,
    hidden,
    Swipe(0, "message-%02d".format(index), "", SwipeState.Complete),
    swipeCount = 1,
    newSwipeFailed = false,
  )

private val source = PromptSource(
  CharacterFields(name = "Ada"),
  Pronouns.None,
  PersonaInPrompt("Sam", "", Pronouns.None),
  PresetContent(listOf(entry("main", "System."), entry("chatHistory", filledByApp = true)), WrapperPrompts.Defaults),
  lorebooks = emptyList(),
)

private fun assembled(
  messages: List<ChatMessage>,
  contextTokens: Int = Int.MAX_VALUE,
  format: ApiFormat = ApiFormat.OpenAiChatCompletions,
  counter: TokenCounter = lengthCounter(),
): AssembledPrompt = runBlocking {
  val target = target(contextTokens, format)
  PromptAssembly(counter, ejsInTests).assemble(
    source, messages, PromptAsk.NextReply, fixedMoment, Uuid.random(), target, Variables.None,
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
  fun anOpeningTurnTheFormatAddsIsASectionOfItsOwnAndCounts() {
    val fromTheCharacter = listOf(message(1, MessageRole.Character), message(2))

    val prompt = assembled(fromTheCharacter, format = ApiFormat.AnthropicMessages)

    val opening = prompt.sections.single { it.origin == SectionOrigin.OpeningTurn }
    assertEquals(SectionRole.User, opening.section.role)
    assertEquals(2, prompt.sections.indexOf(opening))
    assertEquals(prompt.sections.sumOf { it.count.tokens }, prompt.total.tokens)
  }

  @Test
  fun anOpeningTurnThatADropWouldAddCountsAgainstTheBudget() {
    val thread = listOf(message(1), message(2, MessageRole.Character), message(3))
    val full = assembled(thread, format = ApiFormat.AnthropicMessages)
    val openedByTheCharacter = assembled(thread.drop(1), format = ApiFormat.AnthropicMessages)
    assertTrue(openedByTheCharacter.total.tokens > full.total.tokens)

    val prompt =
      assembled(thread, contextTokens = contextFor(full.total.tokens - 1), format = ApiFormat.AnthropicMessages)

    assertEquals(thread.take(2).map { it.id }, prompt.droppedIds)
    assertTrue(prompt.sections.none { it.origin == SectionOrigin.OpeningTurn })
  }
}
