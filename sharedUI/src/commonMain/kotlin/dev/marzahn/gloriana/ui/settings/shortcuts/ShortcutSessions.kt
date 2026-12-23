package dev.marzahn.gloriana.ui.settings.shortcuts

import dev.marzahn.gloriana.logic.shortcuts.ShortcutFields
import dev.marzahn.gloriana.logic.shortcuts.ShortcutRefusal
import dev.marzahn.gloriana.logic.shortcuts.storedCaretOffset
import dev.marzahn.gloriana.ui.lists.HoldsItemWork
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.ItemWorkSessions
import dev.marzahn.gloriana.ui.lists.KeyedItemWork
import dev.marzahn.gloriana.ui.lists.StoredKeys
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.HoldsUnsavedCopy
import dev.marzahn.gloriana.ui.state.KeyedSessions
import dev.marzahn.gloriana.ui.state.SameValue
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import kotlinx.coroutines.flow.Flow

sealed interface ShortcutEdit : DraftEdit<ShortcutFields> {
  val clears: Set<ShortcutRefusal>

  val clearsNotSaved: Boolean get() = true

  override fun replaces(earlier: DraftEdit<ShortcutFields>) = earlier::class == this::class

  data class SetLabel(val text: String) : ShortcutEdit {
    override val clears = setOf(ShortcutRefusal.EmptyLabel, ShortcutRefusal.LongLabel)

    override fun applied(to: ShortcutFields) = to.copy(label = text)
  }

  data class SetText(val text: String, val caretOffset: Int?) : ShortcutEdit {
    override val clears = setOf(ShortcutRefusal.EmptyText)

    override fun applied(to: ShortcutFields) =
      to.copy(text = text, caretOffset = text.storedCaretOffset(caretOffset))
  }

  data class SetCaret(val caretOffset: Int?) : ShortcutEdit {
    override val clears = emptySet<ShortcutRefusal>()

    override val clearsNotSaved = false

    override fun applied(to: ShortcutFields) =
      to.copy(caretOffset = to.text.storedCaretOffset(caretOffset))
  }
}

internal fun ShortcutFields.editTo(text: String, caretOffset: Int?): ShortcutEdit? = when {
  text != this.text -> ShortcutEdit.SetText(text, caretOffset)
  caretOffset != this.caretOffset -> ShortcutEdit.SetCaret(caretOffset)
  else -> null
}

data class ShortcutSession(
  override val unsaved: UnsavedCopy<ShortcutFields>? = null,
  override val work: ItemWork = ItemWork(),
  val refusals: Set<ShortcutRefusal> = emptySet(),
  val notSaved: SaveFailure? = null,
  val saved: Boolean = false,
) : HoldsItemWork<ShortcutSession>, HoldsUnsavedCopy {
  val isIdle: Boolean get() = work.isIdle && !isSaving

  override val canActOnStored: Boolean get() = isIdle

  override fun withWork(work: ItemWork) = copy(work = work)

  val canSave: Boolean get() = isIdle && unsaved?.hasChanges == true

  fun currentFields(stored: ShortcutFields?): ShortcutFields = unsaved?.draft ?: stored ?: ShortcutFields.Blank

  val holdsNothing: Boolean
    get() = unsaved?.holdsNothingBeyondTheStoredValue != false && work.holdsNothing && refusals.isEmpty() &&
      notSaved == null && !saved

  companion object {
    fun initial(route: ShortcutButtonRoute): ShortcutSession = when (route) {
      is ShortcutButtonRoute.Saved -> ShortcutSession()
      is ShortcutButtonRoute.New -> ShortcutSession(unsaved = unsavedCopyOf(ShortcutFields.Blank))
    }
  }
}

private val SameShortcutFields = SameValue<ShortcutFields> { one, other -> one.normalised() == other.normalised() }

private fun unsavedCopyOf(fields: ShortcutFields) = UnsavedCopy.of(fields, SameShortcutFields)

private val StoredShortcuts =
  StoredKeys<ShortcutButtonRoute>(ShortcutButtonRoute::Saved) { (it as? ShortcutButtonRoute.Saved)?.id }

class ShortcutSessions {
  private val sessions = KeyedSessions<ShortcutButtonRoute, ShortcutSession>(ShortcutSession::initial) { _, session ->
    session.holdsNothing
  }

  val storedWork: ItemWorkSessions = KeyedItemWork(sessions, StoredShortcuts)

  fun session(route: ShortcutButtonRoute): Flow<ShortcutSession> = sessions.session(route)

  fun current(route: ShortcutButtonRoute): ShortcutSession = sessions.current(route)

  fun saves(route: ShortcutButtonRoute): UnsavedSaves<ShortcutSession, ShortcutFields> =
    UnsavedSaves(sessions.cell(route), ShortcutSession::unsaved) { session, unsaved -> session.copy(unsaved = unsaved) }

  fun storedNow(route: ShortcutButtonRoute, stored: ShortcutFields) = sessions.whileHeld(route) { session ->
    session.copy(unsaved = session.unsaved?.storedNow(stored))
  }

  fun edit(route: ShortcutButtonRoute, latestStored: ShortcutFields?, edit: ShortcutEdit) =
    sessions.update(route) { session ->
      val unsaved = (session.unsaved ?: latestStored?.let(::unsavedCopyOf))
        ?.takeUnless { it.isSaving } ?: return@update session
      session.copy(
        unsaved = unsaved.edited(edit),
        notSaved = if (edit.clearsNotSaved) null else session.notSaved,
        refusals = session.refusals - edit.clears,
      )
    }

  fun discard(route: ShortcutButtonRoute) = when (route) {
    is ShortcutButtonRoute.New -> sessions.forget(route)
    is ShortcutButtonRoute.Saved -> sessions.update(route) { session ->
      if (session.isSaving) session else session.copy(unsaved = null, notSaved = null, refusals = emptySet())
    }
  }

  fun closed(route: ShortcutButtonRoute) = when (route) {
    is ShortcutButtonRoute.New -> sessions.forget(route)
    is ShortcutButtonRoute.Saved -> {
      sessions.update(route) { session ->
        session.copy(unsaved = session.unsaved?.takeIf { it.isSaving }, refusals = emptySet(), notSaved = null)
      }
      storedWork.closed(route.id)
    }
  }
}
