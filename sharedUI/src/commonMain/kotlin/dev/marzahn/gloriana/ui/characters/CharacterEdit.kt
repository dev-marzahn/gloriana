package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.ui.lorebooks.attach.AttachEdit
import dev.marzahn.gloriana.ui.state.DraftEdit
import kotlin.uuid.Uuid

sealed interface CharacterEdit : CharacterIntent.OnPage, DraftEdit<CharacterCopy> {
  override fun replaces(earlier: DraftEdit<CharacterCopy>): Boolean = false

  fun answered(session: CharacterSession): CharacterSession = session

  data class SetText(val field: CharacterText, val text: String) : CharacterEdit {
    override fun applied(to: CharacterCopy) = to.withText(field, text)

    override fun replaces(earlier: DraftEdit<CharacterCopy>) = earlier is SetText && earlier.field == field

    override fun answered(session: CharacterSession) =
      if (field == CharacterText.Name) session.copy(nameMissing = false) else session
  }

  data class SetPronoun(val form: PronounForm, val text: String) : CharacterEdit {
    override fun applied(to: CharacterCopy) = to.withPronoun(form, text)

    override fun replaces(earlier: DraftEdit<CharacterCopy>) = earlier is SetPronoun && earlier.form == form
  }

  data class SetTags(val text: String) : CharacterEdit {
    override fun applied(to: CharacterCopy) = to.withTags(text)

    override fun replaces(earlier: DraftEdit<CharacterCopy>) = earlier is SetTags
  }

  data class SetNoteText(val text: String) : CharacterEdit {
    override fun applied(to: CharacterCopy) = to.withNote { it.copy(text = text) }

    override fun replaces(earlier: DraftEdit<CharacterCopy>) = earlier is SetNoteText
  }

  data class SetDepth(val text: String) : CharacterEdit {
    override fun applied(to: CharacterCopy) = to.withNote { it.copy(depthText = text) }

    override fun replaces(earlier: DraftEdit<CharacterCopy>) = earlier is SetDepth

    override fun answered(session: CharacterSession) = session.copy(depthInvalid = false)
  }

  data class SetRole(val role: PromptRole) : CharacterEdit {
    override fun applied(to: CharacterCopy) = to.withNote { it.copy(role = role) }
  }

  data class SetAvatar(val avatar: AssetHash?) : CharacterEdit {
    override fun applied(to: CharacterCopy) = to.withAvatar(avatar)

    override fun answered(session: CharacterSession) =
      if (avatar != null) session.copy(avatarError = null) else session
  }

  data class Lorebooks(val edit: AttachEdit) : CharacterEdit {
    override fun applied(to: CharacterCopy) = to.withLorebooks { it.copy(attached = edit.applied(it.attached)) }
  }

  data class PickForCard(val lorebookId: Uuid?) : CharacterEdit {
    override fun applied(to: CharacterCopy) = to.withLorebooks { it.pickingForCard(lorebookId) }
  }

  data class AddGreeting(val list: GreetingList, val key: Int) : CharacterEdit {
    override fun applied(to: CharacterCopy) = to.withGreetings(list) { it + Greeting(key, "") }
  }

  data class SetGreeting(val list: GreetingList, val key: Int, val text: String) : CharacterEdit {
    override fun applied(to: CharacterCopy) =
      to.withGreetings(list) { greetings -> greetings.map { if (it.key == key) it.copy(text = text) else it } }

    override fun replaces(earlier: DraftEdit<CharacterCopy>) =
      earlier is SetGreeting && earlier.list == list && earlier.key == key
  }

  data class RemoveGreeting(val list: GreetingList, val key: Int) : CharacterEdit {
    override fun applied(to: CharacterCopy) =
      to.withGreetings(list) { greetings -> greetings.filterNot { it.key == key } }
  }

  data class MoveGreeting(val list: GreetingList, val key: Int, val toIndex: Int) : CharacterEdit {
    override fun applied(to: CharacterCopy) = to.withGreetings(list) { greetings ->
      val moving = greetings.firstOrNull { it.key == key } ?: return@withGreetings greetings
      val rest = greetings - moving
      rest.toMutableList().apply { add(toIndex.coerceIn(0, rest.size), moving) }
    }
  }
}
