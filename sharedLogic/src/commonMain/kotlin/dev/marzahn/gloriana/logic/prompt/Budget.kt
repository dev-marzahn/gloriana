package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.connection.api.adapter
import dev.marzahn.gloriana.logic.connection.promptBudget
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.summed

internal suspend fun withinBudget(
  placed: List<AssembledSection>,
  target: PromptTarget,
  counter: TokenCounter,
): SentSections {
  val counted = placed.map { counter.counted(it, target) }
  val window = VerbatimWindow(counted + listOfNotNull(counter.openingTurn(counted, target)))
  var total = window.wholeTokens
  var leftOut = 0
  while (leftOut < window.droppable && total > target.budget) {
    total -= window.oldest(leftOut).count.tokens
    leftOut++
  }
  return window.sentWithout(leftOut)
}

private val PromptTarget.budget: Int get() = connection.promptBudget

private class VerbatimWindow(private val sections: List<CountedSection>) {
  private val droppableAt = sections.indices.filter { sections[it].message != null }.dropLast(1)

  val wholeTokens = sections.sumOf { it.count.tokens }
  val droppable get() = droppableAt.size

  fun oldest(index: Int): CountedSection = sections[droppableAt[index]]

  fun sentWithout(leftOut: Int): SentSections {
    val dropped = droppableAt.take(leftOut).toSet()
    val sent = sections.filterIndexed { index, _ -> index !in dropped }
    return SentSections(sent, dropped.map(sections::get), totalOf(sent))
  }
}

private suspend fun TokenCounter.openingTurn(sections: List<CountedSection>, target: PromptTarget): CountedSection? =
  target.connection.format.adapter.openingTurn(sections.map { it.section })
    ?.let { CountedSection.Single(it, SectionOrigin.OpeningTurn, count(it.text, target), emptyList()) }

private suspend fun TokenCounter.counted(assembled: AssembledSection, target: PromptTarget): CountedSection {
  val sent = count(target.connection.format.adapter.sent(assembled.section).text, target)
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
