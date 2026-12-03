package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.connection.api.openedWith
import dev.marzahn.gloriana.logic.connection.api.openingTurn
import dev.marzahn.gloriana.logic.connection.promptBudget
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.summed

internal suspend fun withinBudget(
  placed: List<AssembledSection>,
  target: PromptTarget,
  counter: TokenCounter,
): SentSections {
  val window = VerbatimWindow(placed.map { counter.counted(it, target) })
  val opening = CountedOpeningTurn(target, counter)
  var total = window.wholeTokens
  var leftOut = 0
  while (leftOut < window.droppable && total + opening.tokensWithout(window, leftOut) > target.budget) {
    total -= window.oldest(leftOut).count.tokens
    leftOut++
  }
  return window.sentWithout(leftOut, opening.without(window, leftOut))
}

private val PromptTarget.budget: Int get() = connection.promptBudget

private class VerbatimWindow(private val sections: List<CountedSection>) {
  private val droppableAt = sections.indices.filter { sections[it].message != null }.dropLast(1)
  private val firstKeptSpoken = droppableAt.toSet().let { droppable ->
    sections.indices.firstOrNull { it !in droppable && sections[it].section.role != SectionRole.System }
  }

  val wholeTokens = sections.sumOf { it.count.tokens }
  val droppable get() = droppableAt.size

  fun oldest(index: Int): CountedSection = sections[droppableAt[index]]

  fun firstSpokenWithout(leftOut: Int): SectionRole? {
    val oldestKept = droppableAt.getOrNull(leftOut)?.takeIf { firstKeptSpoken == null || it < firstKeptSpoken }
    return (oldestKept ?: firstKeptSpoken)?.let { sections[it].section.role }
  }

  fun sentWithout(leftOut: Int, turn: CountedSection?): SentSections {
    val dropped = droppableAt.take(leftOut).toSet()
    val sent = sections.filterIndexed { index, _ -> index !in dropped }.openedWith(turn) { it.section.role }
    return SentSections(sent, dropped.map(sections::get), totalOf(sent))
  }
}

private class CountedOpeningTurn(private val target: PromptTarget, private val counter: TokenCounter) {
  private var counted: CountedSection? = null

  suspend fun without(window: VerbatimWindow, leftOut: Int): CountedSection? =
    target.connection.format.openingTurn(window.firstSpokenWithout(leftOut))?.let { turn -> counted ?: counted(turn) }

  suspend fun tokensWithout(window: VerbatimWindow, leftOut: Int): Int = without(window, leftOut)?.count?.tokens ?: 0

  private suspend fun counted(turn: PromptSection): CountedSection =
    CountedSection.Single(turn, SectionOrigin.OpeningTurn, counter.count(turn.text, target), emptyList())
      .also { counted = it }
}

private suspend fun TokenCounter.counted(assembled: AssembledSection, target: PromptTarget): CountedSection {
  val sent = count(assembled.section.text, target)
  return when (assembled) {
    is AssembledSection.Single -> CountedSection.Single(assembled.section, assembled.origin, sent, assembled.ejsErrors)
    is AssembledSection.Merged -> CountedSection.Merged(
      assembled.section,
      assembled.parts.map { CountedPart(it.origin, it.text, count(it.text, target), it.ejsErrors) },
      sent,
    )
  }
}

private suspend fun TokenCounter.count(text: String, target: PromptTarget): TokenCount =
  count(text, target.connection.model, target.factor)

private fun totalOf(sections: List<CountedSection>): TokenCount = sections.map { it.count }.summed()
