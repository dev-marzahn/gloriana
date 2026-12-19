package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterNote
import dev.marzahn.gloriana.logic.characters.NoteRole
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.lorebook.CharacterLorebooks
import dev.marzahn.gloriana.ui.components.FieldRule
import dev.marzahn.gloriana.ui.state.SameValue

enum class CharacterText(val of: (CharacterFields) -> String, val setIn: (CharacterFields, String) -> CharacterFields) {
  Name({ it.name }, { fields, text -> fields.copy(name = text) }),
  Nickname({ it.nickname }, { fields, text -> fields.copy(nickname = text) }),
  Description({ it.description }, { fields, text -> fields.copy(description = text) }),
  Personality({ it.personality }, { fields, text -> fields.copy(personality = text) }),
  Scenario({ it.scenario }, { fields, text -> fields.copy(scenario = text) }),
  Greeting({ it.firstMessage }, { fields, text -> fields.copy(firstMessage = text) }),
  ExampleMessages({ it.exampleMessages }, { fields, text -> fields.copy(exampleMessages = text) }),
  MainPrompt({ it.systemPrompt }, { fields, text -> fields.copy(systemPrompt = text) }),
  PostHistoryInstructions(
    { it.postHistoryInstructions },
    { fields, text -> fields.copy(postHistoryInstructions = text) },
  ),
  Creator({ it.creator }, { fields, text -> fields.copy(creator = text) }),
  Version({ it.characterVersion }, { fields, text -> fields.copy(characterVersion = text) }),
  CreatorNotes({ it.creatorNotes }, { fields, text -> fields.copy(creatorNotes = text) }),
}

enum class GreetingList { Alternate, Group }

data class Greeting(val key: Int, val text: String)

data class NoteForm(val text: String, val depthText: String, val role: NoteRole) {
  val depth: Int? get() = FieldRule.RequiredNumber.valueOf(depthText)

  fun toNote(): CharacterNote? = depth?.let { CharacterNote(text, it, role) }

  companion object {
    private val Default: CharacterNote = checkNotNull(CharacterDraft.New.fields.characterNote)

    fun of(note: CharacterNote?): NoteForm = (note ?: Default).let { NoteForm(it.text, it.depth.toString(), it.role) }
  }
}

private data class ComparedCopy(
  val plain: CharacterFields,
  val alternate: List<String>,
  val group: List<String>,
  val note: NoteForm,
  val pronouns: Pronouns,
  val tagsText: String,
  val avatar: AssetHash?,
  val lorebooks: CharacterLorebooks,
)

@ConsistentCopyVisibility
data class CharacterCopy private constructor(
  private val plain: CharacterFields,
  val alternate: List<Greeting>,
  val group: List<Greeting>,
  val note: NoteForm,
  val pronouns: Pronouns,
  val tagsText: String,
  val avatar: AssetHash?,
  val lorebooks: CharacterLorebooks,
  val basis: CharacterDraft,
) {
  val name: String get() = plain.name

  val nameMissing: Boolean get() = plain.name.isBlank()

  val depthInvalid: Boolean get() = note.depth == null

  fun text(of: CharacterText): String = of.of(plain)

  fun greetings(list: GreetingList): List<Greeting> = when (list) {
    GreetingList.Alternate -> alternate
    GreetingList.Group -> group
  }

  val newGreetingKey: Int get() = minOf(0, (alternate + group).minOfOrNull(Greeting::key) ?: 0) - 1

  fun toSaved(): CharacterDraft? {
    val basisNote = basis.fields.characterNote
    val savedNote = if (note == NoteForm.of(basisNote)) basisNote else note.toNote() ?: return null
    val fields = plain.copy(
      alternateGreetings = kept(GreetingList.Alternate).map(Greeting::text),
      groupOnlyGreetings = kept(GreetingList.Group).map(Greeting::text),
      characterNote = savedNote,
    )
    return CharacterDraft(fields, pronouns, tagsText, avatar)
  }

  internal fun withText(field: CharacterText, text: String) = copy(plain = field.setIn(plain, text))

  internal fun withPronoun(form: PronounForm, text: String) = copy(pronouns = form.setIn(pronouns, text))

  internal fun withTags(text: String) = copy(tagsText = text)

  internal fun withNote(change: (NoteForm) -> NoteForm) = copy(note = change(note))

  internal fun withAvatar(avatar: AssetHash?) = copy(avatar = avatar)

  internal fun withLorebooks(change: (CharacterLorebooks) -> CharacterLorebooks) = copy(lorebooks = change(lorebooks))

  fun withSaved(saved: CharacterDraft): CharacterCopy = of(saved, lorebooks)

  internal fun withGreetings(list: GreetingList, change: (List<Greeting>) -> List<Greeting>) = when (list) {
    GreetingList.Alternate -> copy(alternate = change(alternate))
    GreetingList.Group -> copy(group = change(group))
  }

  private val compared: ComparedCopy
    get() = ComparedCopy(
      plain,
      alternate.map(Greeting::text),
      group.map(Greeting::text),
      note,
      pronouns.normalised(),
      tagsText,
      avatar,
      lorebooks,
    )

  companion object {
    val New: CharacterCopy = of(CharacterDraft.New)

    val Same = SameValue<CharacterCopy> { one, other -> one.compared == other.compared }

    fun of(draft: CharacterDraft, lorebooks: CharacterLorebooks = CharacterLorebooks.None): CharacterCopy {
      val fields = draft.fields
      return CharacterCopy(
        plain = fields.copy(alternateGreetings = emptyList(), groupOnlyGreetings = emptyList(), characterNote = null),
        alternate = fields.alternateGreetings.keyed(),
        group = fields.groupOnlyGreetings.keyed(),
        note = NoteForm.of(fields.characterNote),
        pronouns = draft.pronouns,
        tagsText = draft.tagsText,
        avatar = draft.avatar,
        lorebooks = lorebooks,
        basis = draft,
      )
    }

    private fun List<String>.keyed(): List<Greeting> = mapIndexed(::Greeting)
  }
}

fun CharacterCopy.kept(list: GreetingList): List<Greeting> {
  val basisTexts = when (list) {
    GreetingList.Alternate -> basis.fields.alternateGreetings
    GreetingList.Group -> basis.fields.groupOnlyGreetings
  }
  return greetings(list).filter { it.text.isNotBlank() || basisTexts.getOrNull(it.key)?.isBlank() == true }
}
