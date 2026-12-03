package dev.marzahn.gloriana.logic.lorebook.activation

import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.DepthRole
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.sentOn
import dev.marzahn.gloriana.logic.template.ejs.EjsError
import dev.marzahn.gloriana.logic.template.ejs.RenderedText

private const val BUDGET_PERCENT = 25
private const val PERCENT = 100

class FiredEntry(
  val entry: LorebookEntry,
  val lorebookName: String,
  val keys: List<String>,
  val content: String,
  val ejsErrors: List<EjsError>,
) {
  val position: EntryPosition get() = entry.fields.position
  val depth: Int get() = entry.fields.depth
  val role: DepthRole get() = entry.fields.role
  val order: Int get() = entry.fields.order

  val name: String
    get() = entry.fields.comment.ifBlank { entry.fields.keys.joinToString(", ") }.ifBlank { content.lines().first() }
}

fun interface EntryRendering {
  suspend fun renderedIf(content: String, fits: suspend (RenderedText) -> Boolean): RenderedText?
}

class Activation(val scanned: List<AppliedLorebook>, val fired: List<FiredEntry>)

class LoreBudget(val tokens: Int, val count: suspend (String) -> Int) {
  companion object {
    fun shareOf(promptBudget: Int, count: suspend (String) -> Int): LoreBudget =
      LoreBudget(((promptBudget * BUDGET_PERCENT + PERCENT / 2) / PERCENT).coerceAtLeast(1), count)
  }
}

object LorebookActivation {
  suspend fun activate(
    scan: LoreScan,
    lorebooks: List<AppliedLorebook>,
    generationType: GenerationType,
    budget: LoreBudget,
    expandKey: (String) -> String,
    render: EntryRendering,
  ): Activation {
    val scanned = lorebooks.sortedBy { it.scope }
    val triggered = candidatesOf(scanned).mapNotNull { it.triggered(scan, generationType, expandKey) }
    return Activation(scanned, withinBudget(triggered, budget, render))
  }
}

private class Candidate(val entry: LorebookEntry, val lorebookName: String) {
  val fields: LorebookEntryFields get() = entry.fields
  val decorated: Decorated = decorated(fields.content)

  suspend fun triggered(scan: LoreScan, generationType: GenerationType, expand: (String) -> String): Triggered? = when {
    !canFire(generationType) -> null
    ACTIVATE in decorated.decorators -> Triggered(this, emptyList())
    DONT_ACTIVATE in decorated.decorators -> null
    fields.constant -> Triggered(this, emptyList())
    else -> KeyMatcher(fields, scan.text(fields.scanDepth, fields.alsoScans), expand).matchedKeys()
      ?.let { Triggered(this, it) }
  }

  private fun canFire(generationType: GenerationType): Boolean =
    !fields.disabled && fields.delayUntilRecursion == 0 && fields.firesOn(generationType)
}

private fun LorebookEntryFields.firesOn(generationType: GenerationType): Boolean =
  sentOn(generationType.trigger)

private class Triggered(val candidate: Candidate, val keys: List<String>) {
  val ignoresBudget: Boolean get() = candidate.fields.ignoreBudget

  fun fired(content: RenderedText) =
    FiredEntry(candidate.entry, candidate.lorebookName, keys, content.text, content.ejsErrors)
}

private fun candidatesOf(scanned: List<AppliedLorebook>): List<Candidate> =
  scanned.groupBy { it.scope }.values.flatMap { sameScope ->
    sameScope
      .flatMap { applied -> applied.lorebook.entries.map { Candidate(it, applied.lorebook.name) } }
      .sortedByDescending { it.fields.order }
  }

private suspend fun withinBudget(
  triggered: List<Triggered>,
  budget: LoreBudget,
  render: EntryRendering,
): List<FiredEntry> {
  val activatedText = StringBuilder()
  var overflowed = false
  val fired = mutableListOf<FiredEntry>()
  for (entry in triggered) {
    if (overflowed && !entry.ignoresBudget) continue
    val content = render.renderedIf(entry.candidate.decorated.content) { rendered ->
      entry.ignoresBudget || budget.count("$activatedText${rendered.text}\n") < budget.tokens
    }
    if (content == null) {
      overflowed = true
    } else {
      activatedText.append(content.text).append('\n')
      fired += entry.fired(content)
    }
  }
  return fired
}
