package dev.marzahn.gloriana.logic.lorebook.activation

import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.ScanSource
import dev.marzahn.gloriana.logic.lorebook.sentOn
import dev.marzahn.gloriana.logic.prompt.TimedStateWrite
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.template.ejs.EjsError
import dev.marzahn.gloriana.logic.template.ejs.RenderedText
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

private const val BUDGET_PERCENT = 25
private const val PERCENT = 100

class FiredEntry(
  val entry: LorebookEntry,
  val lorebookName: String,
  val keys: List<String>,
  val content: String,
  val ejsErrors: List<EjsError>,
  val placesSummary: Boolean,
) {
  val position: EntryPosition get() = entry.fields.position
  val depth: Int get() = entry.fields.depth
  val role: PromptRole get() = entry.fields.role
  val order: Int get() = entry.fields.order

  val name: String
    get() = entry.fields.comment.ifBlank { entry.fields.keys.joinToString(", ") }.ifBlank { content.lines().first() }

  fun withContent(content: String) = FiredEntry(entry, lorebookName, keys, content, ejsErrors, placesSummary)
}

fun interface EntryRendering {
  suspend fun renderedIf(content: String, fits: suspend (RenderedText) -> Boolean): RenderedText?
}

class Activation(
  val scanned: List<AppliedLorebook>,
  val fired: List<FiredEntry>,
  val timedWrites: TimedStateWrite,
  val failedKeys: List<FailedKey>,
)

class LoreBudget(val tokens: Int, val count: suspend (String) -> Int) {
  companion object {
    fun shareOf(promptBudget: Int, count: suspend (String) -> Int): LoreBudget =
      LoreBudget(((promptBudget * BUDGET_PERCENT + PERCENT / 2) / PERCENT).coerceAtLeast(1), count)
  }
}

class LorebookActivation(
  private val expandKey: (String) -> String,
  private val regex: KeyRegex,
  private val render: EntryRendering,
  private val clock: TimeSource = TimeSource.Monotonic,
) {
  suspend fun activate(
    scan: LoreScan,
    lorebooks: List<AppliedLorebook>,
    budget: LoreBudget,
    turn: LoreTurn,
  ): Activation {
    val scanned = lorebooks.sortedBy { it.scope }
    val candidates = candidatesOf(scanned)
    val timed = TimedEffects(turn.timedState, candidates.associate { it.id to it.fields }, turn.chatLength)
    val reading = KeyReading(expandKey, regex, clock)
    val run = ActivationRun(scan, turn, candidates, budget, timed, reading, render)
    val fired = run.fired()
    return Activation(scanned, fired, timed.writesAfter(fired.map { it.entry }), run.failedKeys)
  }
}

internal class Candidate(val entry: LorebookEntry, val lorebookName: String) {
  val id: Uuid get() = entry.id
  val fields: LorebookEntryFields get() = entry.fields
  val decorated: Decorated = decorated(fields.content)
  val name: String get() = fields.comment.ifBlank { fields.keys.joinToString(", ") }

  fun canFire(turn: LoreTurn): Boolean = !fields.disabled &&
    fields.sentOn(turn.generationType.trigger) &&
    fields.characterFilter.admits(turn.cast)
}

internal class Triggered(val candidate: Candidate, val keys: List<String>) {
  val id: Uuid get() = candidate.id
  val fields: LorebookEntryFields get() = candidate.fields
  val order: Int get() = fields.order
  val ignoresBudget: Boolean get() = fields.ignoreBudget

  fun fired(content: RenderedText) = FiredEntry(
    candidate.entry,
    candidate.lorebookName,
    keys,
    content.text,
    content.ejsErrors,
    content.placesSummary,
  )
}

private data class ScanStep(val recursion: Boolean, val level: Int) {
  fun admits(fields: LorebookEntryFields): Boolean = if (recursion) {
    fields.delayUntilRecursion <= level && !fields.excludeRecursion
  } else {
    fields.delayUntilRecursion == 0
  }
}

private data class ScanReach(val depth: Int?, val alsoScans: Set<ScanSource>)

private class ActivationRun(
  private val scan: LoreScan,
  private val turn: LoreTurn,
  private val candidates: List<Candidate>,
  private val budget: LoreBudget,
  private val timed: TimedEffects,
  private val reading: KeyReading,
  private val render: EntryRendering,
) {
  private val draws = turn.draws()
  private val activated = LinkedHashMap<Uuid, FiredEntry>()
  private val failedProbability = mutableSetOf<Uuid>()
  private val failures = LinkedHashMap<Pair<Uuid, String>, FailedKey>()
  private val recursed = mutableListOf<String>()
  private val groups = InclusionGroups(timed, draws)
  private val scanTexts = HashMap<ScanReach, String>()
  private val matchers = HashMap<Uuid, KeyMatcher>()
  private var recursionText = ""
  private var overflowed = false

  val failedKeys: List<FailedKey> get() = failures.values.toList()

  suspend fun fired(): List<FiredEntry> {
    val levels = ArrayDeque(candidates.map { it.fields.delayUntilRecursion }.filter { it != 0 }.distinct().sorted())
    var step = ScanStep(recursion = false, level = levels.removeFirstOrNull() ?: 0)
    while (true) {
      val forRecursion = pass(step).filterNot { it.fields.preventRecursion }
      step = when {
        !overflowed && forRecursion.isNotEmpty() -> step.copy(recursion = true)
        levels.isNotEmpty() -> ScanStep(recursion = true, level = levels.removeFirst())
        else -> return activated.values.toList()
      }
      recursedAfter(forRecursion)
    }
  }

  private suspend fun pass(step: ScanStep): List<Triggered> {
    val triggered = candidates
      .filter { considered(it, step) }
      .mapNotNull { triggered(it) }
      .sortedByDescending { timed.isSticky(it.id) }
    val activatedGroups = activated.values.map { it.entry.fields.group }.toSet()
    val chosen = groups.winners(triggered, activatedGroups) { matcherFor(it.candidate).score() }
    val before = if (recursionText.isEmpty()) 0 else budget.count(recursionText)
    val passText = StringBuilder()
    chosen.forEach { if (!overflowed || it.ignoresBudget) tried(it, before, passText) }
    return chosen.filterNot { it.id in failedProbability }
  }

  private fun considered(candidate: Candidate, step: ScanStep): Boolean = when {
    candidate.id in failedProbability || candidate.id in activated -> false
    !candidate.canFire(turn) || timed.isDelayed(candidate.id) -> false
    else -> timed.isSticky(candidate.id) || (!timed.onCooldown(candidate.id) && step.admits(candidate.fields))
  }

  private suspend fun triggered(candidate: Candidate): Triggered? = when {
    ACTIVATE in candidate.decorated.decorators -> Triggered(candidate, emptyList())
    DONT_ACTIVATE in candidate.decorated.decorators -> null
    candidate.fields.constant || timed.isSticky(candidate.id) -> Triggered(candidate, emptyList())
    else -> matcherFor(candidate).matchedKeys()?.let { Triggered(candidate, it) }
  }

  private suspend fun matcherFor(candidate: Candidate): KeyMatcher = matchers.getOrPut(candidate.id) {
    KeyMatcher(candidate.fields, scanTextFor(candidate.fields), reading) { key, failure ->
      val failedKey = candidate.id to key
      if (failedKey !in failures) {
        failures[failedKey] = FailedKey(candidate.name, candidate.lorebookName, key, failure)
      }
    }
  }

  private suspend fun scanTextFor(fields: LorebookEntryFields): String {
    val reach = ScanReach(fields.scanDepth, fields.alsoScans)
    return scanTexts.getOrPut(reach) { scan.text(reach.depth, reach.alsoScans, recursed) }
  }

  private suspend fun tried(entry: Triggered, before: Int, passText: StringBuilder) {
    if (!passesProbability(entry)) {
      failedProbability += entry.id
      return
    }
    val content = render.renderedIf(entry.candidate.decorated.content) { rendered ->
      entry.ignoresBudget || before + budget.count("$passText${rendered.text}\n") < budget.tokens
    }
    if (content == null) {
      overflowed = true
    } else {
      passText.append(content.text).append('\n')
      activated[entry.id] = entry.fired(content)
    }
  }

  private fun passesProbability(entry: Triggered): Boolean {
    val fields = entry.fields
    return !fields.useProbability || fields.probability == PERCENT || timed.isSticky(entry.id) ||
      draws.nextDouble() * PERCENT <= fields.probability
  }

  private fun recursedAfter(forRecursion: List<Triggered>) {
    val text = forRecursion.joinToString("\n") { activated[it.id]?.content ?: it.candidate.decorated.content }
    if (text.isEmpty()) return
    scanTexts.clear()
    matchers.clear()
    recursed += text
    recursionText = "$text\n$recursionText"
  }
}

private fun candidatesOf(scanned: List<AppliedLorebook>): List<Candidate> =
  scanned.groupBy { it.scope }.values.flatMap { sameScope ->
    sameScope
      .flatMap { applied -> applied.lorebook.entries.map { Candidate(it, applied.lorebook.name) } }
      .sortedByDescending { it.fields.order }
  }
