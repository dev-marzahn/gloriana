package dev.marzahn.gloriana.ui.settings.summary

import dev.marzahn.gloriana.logic.summary.SummaryConnection
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsProblem
import dev.marzahn.gloriana.ui.components.FieldRule
import dev.marzahn.gloriana.ui.components.ReadField
import dev.marzahn.gloriana.ui.state.DraftEdit

sealed interface SummaryField {
  data object Connection : SummaryField

  enum class Text : SummaryField {
    Prompt,
    VerbatimMessages,
    VerbatimTokens,
    SnippetMessages,
    LayerSize,
    Promoted,
    Layers,
  }

  companion object {
    val focusOrder: List<SummaryField> = listOf(Connection) + Text.entries
  }
}

sealed interface SummaryFieldError {
  data object BlankPrompt : SummaryFieldError

  data object ConnectionMissing : SummaryFieldError

  data class WholeNumberRange(val min: Int, val max: Int) : SummaryFieldError

  data class PromotedRange(val max: Int) : SummaryFieldError

  companion object {
    fun forRange(range: IntRange): WholeNumberRange = WholeNumberRange(range.first, range.last)
  }
}

data class SummaryPreview(
  val verbatimMessages: Int,
  val maxVerbatimMessages: Int,
  val layerCoverages: List<Long>,
)

internal sealed interface ParsedSummary {
  data class Valid(val settings: SummarySettings) : ParsedSummary

  data class Invalid(val errors: Map<SummaryField, SummaryFieldError>) : ParsedSummary
}

data class SummarySettingsDraft(
  val connection: SummaryConnection,
  val prompt: String,
  val verbatimMessages: String,
  val verbatimTokens: String,
  val snippetMessages: String,
  val layerSize: String,
  val promoted: String,
  val layers: String,
) {
  fun withText(field: SummaryField.Text, text: String): SummarySettingsDraft = when (field) {
    SummaryField.Text.Prompt -> copy(prompt = text)
    SummaryField.Text.VerbatimMessages -> copy(verbatimMessages = text)
    SummaryField.Text.VerbatimTokens -> copy(verbatimTokens = text)
    SummaryField.Text.SnippetMessages -> copy(snippetMessages = text)
    SummaryField.Text.LayerSize -> copy(layerSize = text)
    SummaryField.Text.Promoted -> copy(promoted = text)
    SummaryField.Text.Layers -> copy(layers = text)
  }

  fun sameAs(other: SummarySettingsDraft): Boolean =
    connection == other.connection &&
      prompt == other.prompt &&
      sameNumber(FieldRule.RequiredNumber, verbatimMessages, other.verbatimMessages) &&
      sameNumber(FieldRule.OptionalNumber, verbatimTokens, other.verbatimTokens) &&
      sameNumber(FieldRule.RequiredNumber, snippetMessages, other.snippetMessages) &&
      sameNumber(FieldRule.RequiredNumber, layerSize, other.layerSize) &&
      sameNumber(FieldRule.RequiredNumber, promoted, other.promoted) &&
      sameNumber(FieldRule.RequiredNumber, layers, other.layers)

  internal fun parse(): ParsedSummary {
    val parsed = readNumbers()
    val validLayerSize = parsed.s?.takeIf { it in SummarySettings.LAYER_SIZE_RANGE }
    val complete = parsed.asSettings(prompt, connection)
    val problems = complete?.problems() ?: parsed.partialProblems(prompt, validLayerSize)
    return if (complete != null && problems.isEmpty()) {
      ParsedSummary.Valid(complete)
    } else {
      ParsedSummary.Invalid(problems.toFieldErrors(validLayerSize))
    }
  }

  fun preview(): SummaryPreview? {
    val parsed = readNumbers()
    val k = parsed.k?.takeIf { it in SummarySettings.VERBATIM_MESSAGES_RANGE }
    val b = parsed.b?.takeIf { it in SummarySettings.SNIPPET_MESSAGES_RANGE }
    val s = parsed.s?.takeIf { it in SummarySettings.LAYER_SIZE_RANGE }
    val p = parsed.p?.takeIf { s != null && it in SummarySettings.MIN_PROMOTED..s }
    val l = parsed.l?.takeIf { it in SummarySettings.LAYERS_RANGE }
    val window = if (k != null && b != null) k to b else null
    val depth = if (p != null && l != null) p to l else null
    return if (window != null && depth != null) {
      val coverages = buildList(depth.second) {
        var covered = window.second.toLong()
        repeat(depth.second) {
          add(covered)
          covered *= depth.first.toLong()
        }
      }
      SummaryPreview(window.first, window.first + window.second, coverages)
    } else {
      null
    }
  }

  private fun readNumbers(): ReadSummaryNumbers = ReadSummaryNumbers(
    k = FieldRule.RequiredNumber.valueOf(verbatimMessages),
    t = FieldRule.OptionalNumber.read(verbatimTokens),
    b = FieldRule.RequiredNumber.valueOf(snippetMessages),
    s = FieldRule.RequiredNumber.valueOf(layerSize),
    p = FieldRule.RequiredNumber.valueOf(promoted),
    l = FieldRule.RequiredNumber.valueOf(layers),
  )

  companion object {
    val Defaults: SummarySettingsDraft = of(SummarySettings())

    fun of(settings: SummarySettings): SummarySettingsDraft = SummarySettingsDraft(
      connection = settings.summaryConnection,
      prompt = settings.summaryPrompt,
      verbatimMessages = FieldRule.RequiredNumber.show(settings.verbatimMessages),
      verbatimTokens = FieldRule.OptionalNumber.show(settings.verbatimTokens),
      snippetMessages = FieldRule.RequiredNumber.show(settings.snippetMessages),
      layerSize = FieldRule.RequiredNumber.show(settings.layerSize),
      promoted = FieldRule.RequiredNumber.show(settings.promoted),
      layers = FieldRule.RequiredNumber.show(settings.layers),
    )
  }
}

sealed interface SummaryEdit : DraftEdit<SummarySettingsDraft> {
  data class SetConnection(val connection: SummaryConnection) : SummaryEdit {
    override fun applied(to: SummarySettingsDraft) = to.copy(connection = connection)

    override fun replaces(earlier: DraftEdit<SummarySettingsDraft>) = earlier is SetConnection
  }

  data class SetText(val field: SummaryField.Text, val text: String) : SummaryEdit {
    override fun applied(to: SummarySettingsDraft) = to.withText(field, text)

    override fun replaces(earlier: DraftEdit<SummarySettingsDraft>) = earlier is SetText && earlier.field == field
  }

  data object UseDefaults : SummaryEdit {
    override fun applied(to: SummarySettingsDraft) = SummarySettingsDraft.Defaults

    override fun replaces(earlier: DraftEdit<SummarySettingsDraft>) = true
  }
}

internal fun Set<SummarySettingsProblem>.toFieldErrors(validLayerSize: Int?): Map<SummaryField, SummaryFieldError> =
  associate { problem -> problem.toFieldError(validLayerSize) }

private fun SummarySettingsProblem.toFieldError(validLayerSize: Int?): Pair<SummaryField, SummaryFieldError> =
  when (this) {
    SummarySettingsProblem.SummaryConnectionMissing -> SummaryField.Connection to SummaryFieldError.ConnectionMissing
    SummarySettingsProblem.SummaryPrompt -> SummaryField.Text.Prompt to SummaryFieldError.BlankPrompt
    SummarySettingsProblem.VerbatimMessages ->
      SummaryField.Text.VerbatimMessages to SummaryFieldError.forRange(SummarySettings.VERBATIM_MESSAGES_RANGE)
    SummarySettingsProblem.VerbatimTokens ->
      SummaryField.Text.VerbatimTokens to SummaryFieldError.forRange(SummarySettings.VERBATIM_TOKENS_RANGE)
    SummarySettingsProblem.SnippetMessages ->
      SummaryField.Text.SnippetMessages to SummaryFieldError.forRange(SummarySettings.SNIPPET_MESSAGES_RANGE)
    SummarySettingsProblem.LayerSize ->
      SummaryField.Text.LayerSize to SummaryFieldError.forRange(SummarySettings.LAYER_SIZE_RANGE)
    SummarySettingsProblem.Promoted -> SummaryField.Text.Promoted to if (validLayerSize != null) {
      SummaryFieldError.PromotedRange(validLayerSize)
    } else {
      SummaryFieldError.WholeNumberRange(SummarySettings.MIN_PROMOTED, SummarySettings.LAYER_SIZE_RANGE.last)
    }
    SummarySettingsProblem.Layers ->
      SummaryField.Text.Layers to SummaryFieldError.forRange(SummarySettings.LAYERS_RANGE)
  }

private class ReadSummaryNumbers(
  val k: Int?,
  val t: ReadField<Int?>,
  val b: Int?,
  val s: Int?,
  val p: Int?,
  val l: Int?,
) {
  fun asSettings(prompt: String, connection: SummaryConnection): SummarySettings? {
    val first = if (k != null && b != null && s != null) Triple(k, b, s) else null
    val rest = if (p != null && l != null && t is ReadField.Value) Triple(p, l, t.value) else null
    return if (first != null && rest != null) {
      SummarySettings(
        verbatimMessages = first.first,
        verbatimTokens = rest.third,
        snippetMessages = first.second,
        layerSize = first.third,
        promoted = rest.first,
        layers = rest.second,
        summaryPrompt = prompt,
        summaryConnection = connection,
      )
    } else {
      null
    }
  }

  fun partialProblems(prompt: String, validLayerSize: Int?): Set<SummarySettingsProblem> = buildSet {
    if (prompt.isBlank()) add(SummarySettingsProblem.SummaryPrompt)
    if (k == null || k !in SummarySettings.VERBATIM_MESSAGES_RANGE) add(SummarySettingsProblem.VerbatimMessages)
    if (!tokensValid()) add(SummarySettingsProblem.VerbatimTokens)
    if (b == null || b !in SummarySettings.SNIPPET_MESSAGES_RANGE) add(SummarySettingsProblem.SnippetMessages)
    if (validLayerSize == null) add(SummarySettingsProblem.LayerSize)
    val maxPromoted = validLayerSize ?: SummarySettings.LAYER_SIZE_RANGE.last
    if (p == null || p !in SummarySettings.MIN_PROMOTED..maxPromoted) add(SummarySettingsProblem.Promoted)
    if (l == null || l !in SummarySettings.LAYERS_RANGE) add(SummarySettingsProblem.Layers)
  }

  private fun tokensValid(): Boolean = when (t) {
    ReadField.Bad -> false
    is ReadField.Value -> t.value == null || t.value in SummarySettings.VERBATIM_TOKENS_RANGE
  }
}

private fun <V> sameNumber(rule: FieldRule<V>, first: String, second: String): Boolean {
  val left = rule.read(first)
  val right = rule.read(second)
  return if (left is ReadField.Value && right is ReadField.Value) {
    left.value == right.value
  } else {
    first.trim() == second.trim()
  }
}
