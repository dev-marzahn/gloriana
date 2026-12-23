package dev.marzahn.gloriana.logic.connection

import dev.marzahn.gloriana.logic.keys.HeaderName

internal fun ConnectionFields.normalised(): ConnectionFields =
  copy(name = name.trim(), model = model.trim(), baseUrl = BaseUrl(baseUrl.trim()).withoutTrailingSlash())

internal fun ConnectionFields.problems(): Set<ConnectionProblem> =
  textProblems(name, model, baseUrl) + timeoutProblems(timeoutSeconds) +
    samplerProblems(samplers, format) +
    setOfNotNull(ConnectionProblem.StreamNotBoolean.takeIf { streamValue == StreamValue.NotBoolean })

fun textProblems(name: String, model: String, baseUrl: String): Set<ConnectionProblem> = buildSet {
  if (name.trim().isEmpty()) add(ConnectionProblem.NameEmpty)
  if (model.trim().isEmpty()) add(ConnectionProblem.ModelEmpty)
  addAll(baseUrlProblems(BaseUrl(baseUrl.trim()).withoutTrailingSlash()))
}

fun timeoutProblems(timeoutSeconds: Int?): Set<ConnectionProblem> =
  setOfNotNull(ConnectionProblem.TimeoutNotPositive.takeIf { timeoutSeconds != null && timeoutSeconds <= 0 })

fun samplerProblems(samplers: Samplers, format: ApiFormat): List<ConnectionProblem> =
  Sampler.entries.mapNotNull { sampler ->
    val value = sampler.valueIn(samplers) ?: return@mapNotNull null
    val range = format.samplerRanges[sampler]
    if (range != null) {
      ConnectionProblem.SamplerOutOfRange(sampler, value, format, range).takeUnless { range.holds(value) }
    } else {
      ConnectionProblem.SamplerNotFinite(sampler).takeIf { sampler.kind.isNonFinite(value) }
    }
  }

internal sealed interface DraftCheck {
  class Ready(val fields: ConnectionFields, val sources: SecretSources) : DraftCheck

  class Refused(val problems: Set<ConnectionProblem>) : DraftCheck
}

internal fun ConnectionDraft.check(
  stored: Connection?,
  alsoRefused: Set<ConnectionProblem> = emptySet(),
  waivedFieldProblems: Set<ConnectionProblem> = emptySet(),
): DraftCheck {
  val normalised = fields.normalised()
  val problems = (normalised.problems() - waivedFieldProblems) + key.problems() + headers.problems() +
    headers.goneValues(stored) + alsoRefused
  return if (problems.isEmpty()) {
    DraftCheck.Ready(normalised, withTrimmedSecrets().secretSources(stored))
  } else {
    DraftCheck.Refused(problems)
  }
}

private fun ConnectionDraft.withTrimmedSecrets(): ConnectionDraft = copy(
  key = when (key) {
    is KeyInput.Entered -> KeyInput.Entered(withoutPadding(key.value))
    KeyInput.Kept, KeyInput.Removed -> key
  },
  headers = headers.map { header ->
    when (val value = header.value) {
      is HeaderValueInput.Entered -> header.copy(value = HeaderValueInput.Entered(withoutPadding(value.value)))
      is HeaderValueInput.Kept -> header
    }
  },
)

fun KeyInput.problems(): Set<ConnectionProblem> = when (this) {
  is KeyInput.Entered -> withoutPadding(value).let { sent ->
    setOfNotNull(
      ConnectionProblem.KeyBlank.takeIf { sent.isEmpty() },
      firstUnsendableCharacter(sent)?.let(ConnectionProblem::KeyBadCharacter),
    )
  }
  KeyInput.Kept, KeyInput.Removed -> emptySet()
}

fun List<HeaderDraft>.problems(): Set<ConnectionProblem> = buildSet {
  val seen = mutableSetOf<HeaderName>()
  this@problems.forEachIndexed { index, header ->
    val entered = (header.value as? HeaderValueInput.Entered)?.value
    val faults = headerFaults(header.name, entered)
    faults.forEach { add(it.problem(index)) }
    val nameIsUsable = faults.none { it is HeaderFault.OfName }
    if (nameIsUsable && !seen.add(HeaderName.of(header.name))) add(ConnectionProblem.HeaderNameRepeated(index))
  }
}

private fun List<HeaderDraft>.goneValues(stored: Connection?): Set<ConnectionProblem> {
  val storedSources = stored?.secretSources()
  return mapIndexedNotNull { index, header ->
    val kept = header.value as? HeaderValueInput.Kept
    ConnectionProblem.HeaderValueGone(index).takeIf { kept != null && storedSources?.sourceOf(kept) == null }
  }.toSet()
}

private fun HeaderFault.problem(index: Int): ConnectionProblem = when (this) {
  HeaderFault.NameEmpty -> ConnectionProblem.HeaderNameEmpty(index)
  is HeaderFault.NameNotToken -> ConnectionProblem.HeaderNameNotToken(index, character)
  HeaderFault.NameReserved -> ConnectionProblem.HeaderNameReserved(index)
  is HeaderFault.ValueBadCharacter -> ConnectionProblem.HeaderValueBadCharacter(index, character)
  HeaderFault.ContentTypeInvalid -> ConnectionProblem.HeaderContentTypeInvalid(index)
}
