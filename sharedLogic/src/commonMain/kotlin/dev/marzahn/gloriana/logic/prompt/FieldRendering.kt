package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.lorebook.ScanSource
import dev.marzahn.gloriana.logic.lorebook.activation.EntryRendering
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.prompt.macros.CoreMacro
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.OriginalPrompt
import dev.marzahn.gloriana.logic.prompt.macros.macroExpansion
import dev.marzahn.gloriana.logic.template.ejs.EjsGeneration
import dev.marzahn.gloriana.logic.template.ejs.EjsResult
import dev.marzahn.gloriana.logic.template.ejs.RenderedText
import dev.marzahn.gloriana.logic.variables.VariableSession

private val ORIGINAL = OriginalPrompt.written

internal enum class FieldWrapper(val wrapper: WrapperPrompt, val macro: CoreMacro, val source: ScanSource) {
  Persona(WrapperPrompt.PersonaDescription, CoreMacro.PersonaDescription, ScanSource.PersonaDescription),
  Personality(WrapperPrompt.PersonalityFormat, CoreMacro.Personality, ScanSource.CharacterPersonality),
  Scenario(WrapperPrompt.ScenarioFormat, CoreMacro.Scenario, ScanSource.Scenario),
}

internal class FieldRendering(
  private val source: PromptSource,
  private val ejs: EjsGeneration,
  private val variables: VariableSession,
  private val macros: MacroContext,
) : EntryRendering {
  private val renderedScanned = mutableMapOf<ScanSource, RenderedText>()

  suspend fun scanned(field: ScanSource): RenderedText =
    renderedScanned[field] ?: render(source.textOf(field)).also { renderedScanned[field] = it }

  suspend fun render(text: String): RenderedText = render(text, macros)

  suspend fun wrapped(field: FieldWrapper): RenderedText {
    val value = scanned(field.source)
    if (value.text.isBlank()) return value
    val frame = render(source.preset.wrappers[field.wrapper], macros.filling(field.macro, value.text))
    val slot = field.macro.example.written
    val text = if (frame.ejsErrors.isEmpty()) frame.text else frame.text.replace(slot, value.text)
    return RenderedText(text, frame.ejsErrors + value.ejsErrors, frame.placesSummary || value.placesSummary)
  }

  suspend fun overridden(original: String, override: String): RenderedText =
    if (override.isBlank()) render(original) else filled(render(override), original)

  private suspend fun filled(frame: RenderedText, original: String): RenderedText {
    if (ORIGINAL !in frame.text) return frame
    val filling = render(original)
    return RenderedText(
      frame.text.replace(ORIGINAL, filling.text),
      frame.ejsErrors + filling.ejsErrors,
      frame.placesSummary || filling.placesSummary,
    )
  }

  override suspend fun renderedIf(content: String, fits: suspend (RenderedText) -> Boolean): RenderedText? {
    val before = variables.checkpoint()
    val rendered = render(content)
    if (fits(rendered)) return rendered
    variables.restore(before)
    return null
  }

  private suspend fun render(text: String, shown: MacroContext): RenderedText =
    when (val result = ejs.render(text, variables.current())) {
      is EjsResult.Rendered -> {
        result.writes.forEach { variables[it.scope].applied(it) }
        val expansion = result.text.macroExpansion(shown)
        RenderedText(expansion.text, emptyList(), expansion.placedSummary)
      }
      is EjsResult.Failed -> RenderedText(result.text, listOf(result.error), placesSummary = false)
    }
}

private fun PromptSource.textOf(field: ScanSource): String = when (field) {
  ScanSource.PersonaDescription -> persona.description
  ScanSource.CharacterDescription -> character.description
  ScanSource.CharacterPersonality -> character.personality
  ScanSource.CharacterDepthPrompt -> character.characterNote?.text.orEmpty()
  ScanSource.Scenario -> character.scenario
  ScanSource.CreatorNotes -> character.creatorNotes
}
