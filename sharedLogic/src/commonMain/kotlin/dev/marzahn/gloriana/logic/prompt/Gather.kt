package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.characters.NoteRole
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.connection.api.ExampleTurnSection
import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.connection.api.TextSection
import dev.marzahn.gloriana.logic.lorebook.DepthRole
import dev.marzahn.gloriana.logic.lorebook.ScanSource
import dev.marzahn.gloriana.logic.lorebook.activation.FiredEntry
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.EntryRole
import dev.marzahn.gloriana.logic.presets.FilledWith
import dev.marzahn.gloriana.logic.presets.OverriddenByCharacter
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.template.ejs.EjsError
import dev.marzahn.gloriana.logic.template.ejs.RenderedText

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

internal suspend fun gather(
  source: PromptSource,
  messages: List<ChatMessage>,
  ask: PromptAsk,
  rendering: FieldRendering,
  fired: List<FiredEntry>,
): Gathering = Gatherer(source, messages, ask, rendering, FiredLore(fired)).gathering()

private class Gatherer(
  private val source: PromptSource,
  private val messages: List<ChatMessage>,
  private val ask: PromptAsk,
  private val rendering: FieldRendering,
  private val lore: FiredLore,
) {
  private val character = source.character
  private val wrappers = source.preset.wrappers
  private val speakers = ExampleSpeakers(source.persona.name, character.name)

  suspend fun gathering(): Gathering {
    val enabled = source.preset.entries.filter { it.enabled }
    val inOrder = enabled.filter { it.placement == EntryPlacement.Relative }.flatMap { contents(it) }
    val inChat = enabled.flatMap { entry ->
      val placement = entry.placement as? EntryPlacement.InChat ?: return@flatMap emptyList()
      contents(entry).filterIsInstance<Gathered.Fixed>().map {
        InChatSection(placement.depth, Injection.PresetEntry, it.section)
      }
    }
    return Gathering(inOrder, inChat + listOfNotNull(characterNote()) + lore.inChat().map(::injected))
  }

  private suspend fun contents(entry: PresetEntry): List<Gathered> {
    val role = entry.role.sectionRole
    val origin = SectionOrigin.Entry(entry.name, entry.filledWith)
    return when (entry.filledWith) {
      FilledWith.ChatMessages -> listOf(history())
      FilledWith.ExampleMessages -> exampleMessages()
      FilledWith.LorebookEntries -> loreMarkedBy(entry, role, origin)
      FilledWith.PersonaDescription -> stored(role, rendering.wrapped(FieldWrapper.Persona), origin)
      FilledWith.CharacterDescription -> stored(role, rendering.scanned(ScanSource.CharacterDescription), origin)
      FilledWith.CharacterPersonality -> stored(role, rendering.wrapped(FieldWrapper.Personality), origin)
      FilledWith.Scenario -> stored(role, rendering.wrapped(FieldWrapper.Scenario), origin)
      null -> stored(role, ownText(entry), origin)
    }
  }

  private fun loreMarkedBy(entry: PresetEntry, role: SectionRole, marker: SectionOrigin): List<Gathered> {
    val entries = entry.loreMarker?.let(lore::atMarker).orEmpty()
    val worldInfo = entries.takeIf { it.isNotEmpty() }
      ?.let { fired -> wrappers.worldInfoAround(fired.map { it.partAt(entry.name) }, marker) }
      ?.takeIf { it.text.isNotBlank() }
      ?: return emptyList()
    return listOf(Gathered.Fixed(AssembledSection.of(TextSection(role, worldInfo.text), worldInfo.parts)))
  }

  private suspend fun ownText(entry: PresetEntry): RenderedText = when (entry.overriddenByCharacter) {
    OverriddenByCharacter.MainPrompt -> rendering.overridden(entry.text, character.systemPrompt)
    OverriddenByCharacter.PostHistoryInstructions ->
      rendering.overridden(entry.text, character.postHistoryInstructions)
    null -> rendering.render(entry.text)
  }

  private suspend fun history() = Gathered.History(
    opening = section(SectionRole.System, wrappers[WrapperPrompt.NewChat], SectionOrigin.NewChat),
    messages = messages.filterNot { it.hidden }.mapNotNull(::message),
    closing = ask.closingInstruction?.let { section(SectionRole.System, wrappers[it], SectionOrigin.Wrapper(it)) },
  )

  private suspend fun exampleMessages(): List<Gathered> {
    val cards = Examples(rendering.render(character.exampleMessages), SectionOrigin.ExampleMessages)
    val all = lore.examplesTop().map { it.asExamples() } + cards + lore.examplesBottom().map { it.asExamples() }
    val blocks = all.flatMap { it.blocks() }
    if (blocks.isEmpty()) return emptyList()
    val heading = rendering.render(wrappers[WrapperPrompt.NewExampleChat])
    val headings = List(blocks.size) { heading.text }.firstCarrying(heading.ejsErrors, heading.placesSummary)
    return headings.zip(blocks).flatMap { (shownHeading, block) ->
      stored(SectionRole.System, shownHeading, SectionOrigin.ExampleMessages) + turns(block)
    }
  }

  private fun turns(block: Examples): List<Gathered> =
    speakers.dialogue(block.field.text).mapIndexedNotNull { index, turn ->
      val errors = if (index == 0) block.field.ejsErrors else emptyList()
      val placesSummary = index == 0 && block.field.placesSummary
      asStored(ExampleTurnSection(turn.speaker, turn.text), block.origin, errors, placesSummary)?.let(Gathered::Fixed)
    }

  private suspend fun characterNote(): InChatSection? = character.characterNote?.let { note ->
    asStored(note.role.sectionRole, rendering.scanned(ScanSource.CharacterDepthPrompt), SectionOrigin.CharacterNote)
      ?.let { InChatSection(note.depth, Injection.CharacterNote, it) }
  }

  private suspend fun section(role: SectionRole, text: String, origin: SectionOrigin): AssembledSection? =
    asStored(role, rendering.render(text), origin)
}

private fun injected(lore: LoreInChat): InChatSection = InChatSection(
  depth = lore.depth,
  injection = lore.injection,
  section = AssembledSection.of(TextSection(lore.role.sectionRole, lore.text), lore.entries.map { it.part() }),
)

private fun FiredEntry.part() = SectionPart(SectionOrigin.Lorebook(name), content, ejsErrors, placesSummary)

private fun FiredEntry.partAt(marker: String) =
  SectionPart(SectionOrigin.MarkedLore(marker, name), content, ejsErrors, placesSummary)

private fun FiredEntry.asExamples() =
  Examples(RenderedText(content, ejsErrors, placesSummary), SectionOrigin.Lorebook(name))

private fun message(message: ChatMessage): AssembledSection? = asStored(
  message.role.sectionRole,
  RenderedText(message.shown.text, emptyList(), placesSummary = false),
  SectionOrigin.Message(message.id, message.role),
)

private fun stored(role: SectionRole, rendered: RenderedText, origin: SectionOrigin): List<Gathered> =
  listOfNotNull(asStored(role, rendered, origin)?.let(Gathered::Fixed))

private fun asStored(role: SectionRole, rendered: RenderedText, origin: SectionOrigin): AssembledSection? =
  asStored(TextSection(role, rendered.text), origin, rendered.ejsErrors, rendered.placesSummary)

private fun asStored(
  section: PromptSection,
  origin: SectionOrigin,
  ejsErrors: List<EjsError>,
  placesSummary: Boolean,
): AssembledSection? =
  section.takeIf { it.text.isNotBlank() }?.let { AssembledSection.Single(it, origin, ejsErrors, placesSummary) }

private class Examples(val field: RenderedText, val origin: SectionOrigin) {
  fun blocks(): List<Examples> = exampleBlocks(field.text)
    .firstCarrying(field.ejsErrors, field.placesSummary)
    .map { Examples(it, origin) }
}

private fun List<String>.firstCarrying(errors: List<EjsError>, placesSummary: Boolean): List<RenderedText> =
  take(1).map { RenderedText(it, errors, placesSummary) } +
    drop(1).map { RenderedText(it, emptyList(), placesSummary = false) }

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
