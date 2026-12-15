package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.logic.connection.SummariesOnDelete
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import dev.marzahn.gloriana.ui.state.update
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class ConnectionSessionsTest {
  private val sessions = ConnectionSessions()
  private val id = Uuid.random()
  private val route = ConnectionRoute.Saved(id)
  private val page = sessions.pageOpened(route)

  private fun cell(on: PageKey, of: ConnectionRoute = route) = sessions.page(of, on)

  private fun saves(on: PageKey, of: ConnectionRoute) =
    UnsavedSaves(cell(on, of), { it.page.unsaved }) { current, unsaved ->
      current.copy(page = current.page.copy(unsaved = unsaved))
    }

  private fun savingNameOn(
    on: PageKey,
    name: String,
    of: ConnectionRoute = route,
  ): UnsavedSaves<ConnectionSession, ConnectionForm> {
    val stored = ConnectionForm.fromNothing.copy(name = "Work")
    cell(on, of).update {
      val found = StoredValue.Found(
        ShownConnection(null, isDefault = false, showDefaultMark = false, SummariesOnDelete.Unaffected),
      )
      it.copy(page = PageSession(stored = found, unsaved = unsavedForm(stored)))
    }
    cell(on, of).update { current ->
      val renamed = PageIntent.Edit(FormField.Name) { form -> form.copy(name = name) }
      current.copy(page = current.page.withUnsaved { it.edited(renamed) })
    }
    return saves(on, of).also { assertNotNull(it.start(ready = { _, _ -> true })) }
  }

  private fun failedWithNote(saves: UnsavedSaves<ConnectionSession, ConnectionForm>, on: PageKey) {
    saves.notSaved()
    cell(on).update { it.copy(page = it.page.copy(note = PageNote.NotSaved(SaveFailure.Storage))) }
  }

  private fun rowActionsFree(): Boolean =
    sessions.storedWork.claimWork(id) { work, canAct -> if (canAct) work to Unit else null } != null

  @Test
  fun aFinishedDeleteForgetsTheWorkAndKeepsThePageItsShownOn() {
    cell(page).update {
      it.copy(page = PageSession(stored = StoredRow.Gone), work = ItemWork(ItemActivity.Deleting(DeleteImpact.NoChats)))
    }

    sessions.storedWork.deleted(id)

    assertEquals(ConnectionSession(PageSession(stored = StoredRow.Gone), ItemWork(), isShown = true), cell(page).value)
  }

  @Test
  fun aPageClosingLeavesAnotherPageOnTheSameConnectionAlone() {
    val other = sessions.pageOpened(route)
    cell(page).update { it.copy(page = PageSession(stored = StoredRow.Gone)) }
    cell(other).update { it.copy(page = PageSession(activity = PageActivity.OpeningSaved)) }

    sessions.pageClosed(route, other)

    assertEquals(PageSession(stored = StoredRow.Gone), cell(page).value.page)
    assertEquals(PageSession(), cell(other).value.page)
  }

  @Test
  fun aBusyPageOnTheConnectionHoldsBackRowActions() {
    cell(page).update { it.copy(page = PageSession(activity = PageActivity.OpeningSaved)) }

    assertFalse(rowActionsFree())
    assertFalse(cell(sessions.pageOpened(route)).value.locksForm)
  }

  @Test
  fun aSaveThatFailsAfterItsPageClosedKeepsWhatWasTypedAndANoteForTheNextPage() {
    val saves = savingNameOn(page, "Home")
    sessions.pageClosed(route, page)

    failedWithNote(saves, page)

    assertTrue(rowActionsFree())
    val reopened = cell(sessions.pageOpened(route)).value.page
    assertEquals("Home", reopened.unsaved?.draft?.name)
    assertEquals(PageNote.NotSaved(SaveFailure.Storage), reopened.note)
  }

  @Test
  fun aPageOpenedWhileALeftSaveRunsTakesItOverAndSeesItsResult() {
    val saves = savingNameOn(page, "Home")
    sessions.pageClosed(route, page)

    val next = sessions.pageOpened(route)
    assertSame(page, next)
    assertTrue(cell(next).value.isShown)
    saves.notSaved()
    cell(page).update {
      it.copy(page = it.page.copy(activity = PageActivity.SettingPassphrase(NewPassphraseEntry())))
    }

    assertEquals(PageActivity.SettingPassphrase(NewPassphraseEntry()), cell(next).value.page.activity)
  }

  @Test
  fun aPageWhoseSaveIsStillRunningIsNoLongerShownAfterItCloses() {
    savingNameOn(page, "Home")
    sessions.pageClosed(route, page)

    assertFalse(cell(page).value.isShown)
  }

  @Test
  fun twoPagesLeftDuringTheirSavesComeBackOldestFirstOnePerReopenedPage() {
    val second = sessions.pageOpened(route)
    val firstSave = savingNameOn(page, "Home")
    val secondSave = savingNameOn(second, "Office")
    sessions.pageClosed(route, page)
    sessions.pageClosed(route, second)
    failedWithNote(firstSave, page)
    failedWithNote(secondSave, second)

    val firstReopened = sessions.pageOpened(route)
    val secondReopened = sessions.pageOpened(route)

    assertEquals("Home", cell(firstReopened).value.page.unsaved?.draft?.name)
    assertEquals("Office", cell(secondReopened).value.page.unsaved?.draft?.name)
    assertNotSame(firstReopened, secondReopened)
  }

  @Test
  fun aLeftSaveThatSucceedsLeavesNothingBehind() {
    val saves = savingNameOn(page, "Home")
    sessions.pageClosed(route, page)

    saves.saved(ConnectionForm.fromNothing.copy(name = "Home"))

    assertTrue(rowActionsFree())
    assertNotSame(page, sessions.pageOpened(route))
  }

  @Test
  fun aPageClosedWithoutASaveLeavesNothingBehindForItsLaterWrites() {
    cell(page).update { it.copy(page = PageSession(note = PageNote.NotSaved(SaveFailure.Other))) }
    sessions.pageClosed(route, page)

    cell(page).update { it.copy(page = it.page.copy(errors = FormErrors.None)) }

    assertNotSame(page, sessions.pageOpened(route))
  }

  private fun newRoute(afterSave: AfterSave = AfterSave.OpenIt) =
    ConnectionRoute.New(NewConnectionStart.FromNothing, Opening(Uuid.random()), afterSave)

  private fun leftWithAFailedFirstSave(of: ConnectionRoute.New) {
    val left = sessions.pageOpened(of)
    val saves = savingNameOn(left, "Home", of = of)
    sessions.pageClosed(of, left)
    saves.notSaved()
  }

  @Test
  fun aNewPageForAChatDoesNotTakeOverADraftLeftOnAPlainNewPage() {
    leftWithAFailedFirstSave(newRoute())

    val forChat = newRoute(AfterSave.UseInChat(Uuid.random()))

    assertEquals(PageSession(), cell(sessions.pageOpened(forChat), of = forChat).value.page)
  }

  @Test
  fun aPlainNewPageDoesNotTakeOverADraftLeftOnANewPageForAChat() {
    val chat = AfterSave.UseInChat(Uuid.random())
    leftWithAFailedFirstSave(newRoute(chat))

    val plain = newRoute()
    val sameChat = newRoute(chat)

    assertEquals(PageSession(), cell(sessions.pageOpened(plain), of = plain).value.page)
    assertEquals("Home", cell(sessions.pageOpened(sameChat), of = sameChat).value.page.unsaved?.draft?.name)
  }

  @Test
  fun aNewConnectionLeftDuringAFailedFirstSaveComesBackOnTheNextNewPage() {
    val leftRoute = newRoute()
    val left = sessions.pageOpened(leftRoute)
    val saves = savingNameOn(left, "Home", of = leftRoute)
    sessions.pageClosed(leftRoute, left)

    saves.notSaved()

    val next = newRoute()
    assertEquals("Home", cell(sessions.pageOpened(next), of = next).value.page.unsaved?.draft?.name)
  }

  @Test
  fun aNewPageOpenedWhileALeftFirstSaveRunsStartsEmpty() {
    val leftRoute = newRoute()
    val left = sessions.pageOpened(leftRoute)
    savingNameOn(left, "Home", of = leftRoute)
    sessions.pageClosed(leftRoute, left)

    val next = newRoute()
    val opened = sessions.pageOpened(next)

    assertNotSame(left, opened)
    assertEquals(PageSession(), cell(opened, of = next).value.page)
  }
}
