package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.characters.NoteRole
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.lorebook.DepthRole
import dev.marzahn.gloriana.logic.lorebook.activation.FiredEntry
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.EntryRole
import dev.marzahn.gloriana.logic.presets.FilledWith
import dev.marzahn.gloriana.logic.presets.OverriddenByCharacter
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.expandMacros

private const val ORIGINAL = "{{original}}"
private const val WORLD_INFO_PLACEHOLDER = "{0}"
private val exampleStart = Regex("<START>", RegexOption.IGNORE_CASE)

private enum class FieldWrapper(val wrapper: WrapperPrompt, val placeholder: String) {
  Persona(WrapperPrompt.PersonaDescription, "{{persona}}"),
  Personality(WrapperPrompt.PersonalityFormat, "{{personality}}"),
  Scenario(WrapperPrompt.ScenarioFormat, "{{scenario}}"),
}

internal sealed interface Gathered {
  class Fixed(val section: AssembledSection) : Gathered

  class History(
    val opening: AssembledSection?,
    val messages: List<AssembledSection>,
    val closing: AssembledSection?,
  ) : Gathered
}

internal enum class Injection(val rankAtItsDepth: Int) {
  PresetEntry(rankAtItsDepth = 0),
  AuthorsNote(rankAtItsDepth = 1),
  CharacterNote(rankAtItsDepth = 2),
  Lorebook(rankAtItsDepth = 3),
}

internal class InChatSection(val depth: Int, val injection: Injection, val section: AssembledSection)

internal class Gathering(val inOrder: List<Gathered>, val inChat: List<InChatSection>)

internal fun gather(
  source: PromptSource,
  messages: List<ChatMessage>,
  ask: PromptAsk,
  macros: MacroContext,
  fired: List<FiredEntry>,
): Gathering = Gatherer(source, messages, ask, macros, FiredLore(fired)).gathering()

private class Gatherer(
  private val source: PromptSource,
  private val messages: List<ChatMessage>,
  private val ask: PromptAsk,
  private val macros: MacroContext,
  private val lore: FiredLore,
) {
  private val character = source.character
  private val wrappers = source.preset.wrappers

  fun gathering(): Gathering {
    val enabled = source.preset.entries.filter { it.enabled }
    val inOrder = enabled.filter { it.placement == EntryPlacement.Relative }.flatMap(::contents)
    val inChat = enabled.flatMap { entry ->
      val placement = entry.placement as? EntryPlacement.InChat ?: return@flatMap emptyList()
      contents(entry).filterIsInstance<Gathered.Fixed>().map {
        InChatSection(placement.depth, Injection.PresetEntry, it.section)
      }
    }
    return Gathering(inOrder, inChat + listOfNotNull(characterNote()) + lore.inChat().map(::injected))
  }

  private fun contents(entry: PresetEntry): List<Gathered> {
    val role = entry.role.sectionRole
    val origin = SectionOrigin.Entry(entry.name, entry.filledWith)
    return when (entry.filledWith) {
      FilledWith.ChatMessages -> listOf(history())
      FilledWith.ExampleMessages -> exampleMessages()
      FilledWith.LorebookEntries -> stored(role, wrappers.worldInfoFormatted(lore.markedBy(entry)), origin)
      FilledWith.PersonaDescription -> fixed(role, wrapped(FieldWrapper.Persona, source.persona.description), origin)
      FilledWith.CharacterDescription -> fixed(role, character.description, origin)
      FilledWith.CharacterPersonality -> fixed(role, wrapped(FieldWrapper.Personality, character.personality), origin)
      FilledWith.Scenario -> fixed(role, wrapped(FieldWrapper.Scenario, character.scenario), origin)
      null -> fixed(role, ownText(entry), origin)
    }
  }

  private fun wrapped(field: FieldWrapper, value: String): String =
    if (value.isBlank()) "" else wrappers[field.wrapper].replace(field.placeholder, value)

  private fun ownText(entry: PresetEntry): String = when (entry.overriddenByCharacter) {
    OverriddenByCharacter.MainPrompt -> overridden(entry.text, character.systemPrompt)
    OverriddenByCharacter.PostHistoryInstructions -> overridden(entry.text, character.postHistoryInstructions)
    null -> entry.text
  }

  private fun history() = Gathered.History(
    opening = section(SectionRole.System, wrappers[WrapperPrompt.NewChat], SectionOrigin.NewChat),
    messages = messages.filterNot { it.hidden }.mapNotNull(::message),
    closing = ask.closingInstruction?.let { section(SectionRole.System, wrappers[it], SectionOrigin.Wrapper(it)) },
  )

  private fun exampleMessages(): List<Gathered> =
    lore.examplesTop().flatMap { loreExamples(it) } +
      exampleBlocks(character.exampleMessages).flatMap { block ->
        exampleHeading() + fixed(SectionRole.System, block, SectionOrigin.ExampleMessages)
      } +
      lore.examplesBottom().flatMap { loreExamples(it) }

  private fun loreExamples(entry: FiredEntry): List<Gathered> = exampleBlocks(entry.content).flatMap { block ->
    exampleHeading() + stored(SectionRole.System, block, SectionOrigin.Lorebook(entry.name))
  }

  private fun exampleHeading(): List<Gathered> =
    fixed(SectionRole.System, wrappers[WrapperPrompt.NewExampleChat], SectionOrigin.ExampleMessages)

  private fun characterNote(): InChatSection? = character.characterNote?.let { note ->
    section(note.role.sectionRole, note.text, SectionOrigin.CharacterNote)
      ?.let { InChatSection(note.depth, Injection.CharacterNote, it) }
  }

  private fun fixed(role: SectionRole, text: String, origin: SectionOrigin): List<Gathered> =
    listOfNotNull(section(role, text, origin)?.let(Gathered::Fixed))

  private fun section(role: SectionRole, text: String, origin: SectionOrigin): AssembledSection? =
    asStored(role, text.expandMacros(macros), origin)
}

private fun WrapperPrompts.worldInfoFormatted(entries: String): String {
  val format = this[WrapperPrompt.WorldInfoFormat]
  return if (entries.isEmpty() || format.isBlank()) entries else format.replace(WORLD_INFO_PLACEHOLDER, entries)
}

private fun message(message: ChatMessage): AssembledSection? =
  asStored(message.role.sectionRole, message.shown.text, SectionOrigin.Message(message.id, message.role))

private fun FiredLore.markedBy(entry: PresetEntry): String = entry.loreMarker?.let(::atMarker).orEmpty()

private fun injected(lore: LoreInChat): InChatSection = InChatSection(
  depth = lore.depth,
  injection = lore.injection,
  section = AssembledSection.of(
    PromptSection(lore.role.sectionRole, lore.text),
    lore.entries.map { SectionPart(SectionOrigin.Lorebook(it.name), it.content) },
  ),
)

private fun stored(role: SectionRole, text: String, origin: SectionOrigin): List<Gathered> =
  listOfNotNull(asStored(role, text, origin)?.let(Gathered::Fixed))

private fun asStored(role: SectionRole, text: String, origin: SectionOrigin): AssembledSection? = text
  .takeIf(String::isNotBlank)
  ?.let { AssembledSection.Single(PromptSection(role, it), origin) }

private fun overridden(original: String, override: String): String =
  if (override.isBlank()) original else override.replace(ORIGINAL, original)

private fun exampleBlocks(examples: String): List<String> =
  examples.split(exampleStart).filter(String::isNotBlank).map(String::trim)

private val DepthRole.sectionRole: SectionRole
  get() = when (this) {
    DepthRole.System -> SectionRole.System
    DepthRole.User -> SectionRole.User
    DepthRole.Assistant -> SectionRole.Assistant
  }

private val NoteRole.sectionRole: SectionRole
  get() = when (this) {
    NoteRole.System -> SectionRole.System
    NoteRole.User -> SectionRole.User
    NoteRole.Assistant -> SectionRole.Assistant
  }

private val EntryRole.sectionRole: SectionRole
  get() = when (this) {
    EntryRole.System -> SectionRole.System
    EntryRole.User -> SectionRole.User
    EntryRole.Assistant -> SectionRole.Assistant
  }

private val MessageRole.sectionRole: SectionRole
  get() = when (this) {
    MessageRole.User -> SectionRole.User
    MessageRole.Character -> SectionRole.Assistant
  }
