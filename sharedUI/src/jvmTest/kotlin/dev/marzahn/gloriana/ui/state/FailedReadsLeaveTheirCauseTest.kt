package dev.marzahn.gloriana.ui.state

import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import dev.marzahn.gloriana.ui.folders.ItemFolderMover
import dev.marzahn.gloriana.ui.folders.LibraryFolderController
import dev.marzahn.gloriana.ui.presets.OfferChoice
import dev.marzahn.gloriana.ui.presets.OfferChoiceReads
import dev.marzahn.gloriana.ui.presets.OfferChoices
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class FailedReadsLeaveTheirCauseTest {
  @Test
  fun `folders that can't be read leave an item nowhere to move and one entry`() = LiveLibrary.use { library ->
    library.makeUnreadable("folders")

    library.assertFallsBackWithOneEntry(emptyList()) {
      ItemFolderMover(LibraryItemKind.Character, koin.get(), koin.get(), it).moveTargets(null).first()
    }
  }

  @Test
  fun `folders that can't be read leave a folder nowhere to move and one entry`() = LiveLibrary.use { library ->
    library.makeUnreadable("folders")

    library.assertFallsBackWithOneEntry(emptyList()) {
      LibraryFolderController(LibraryItemKind.Character, koin.get(), koin.get(), it).moveTargets(null).first()
    }
  }

  @Test
  fun `Connections that can't be read are unreadable choices and leave one entry`() = LiveLibrary.use { library ->
    library.created("Default")
    library.makeUnreadable("connections")

    library.assertFallsBackWithOneEntry(OfferChoices.Unreadable) { offerChoices() }
  }

  @Test
  fun `a default that can't be read marks no choice and leaves one entry`() = LiveLibrary.use { library ->
    val stored = library.created("Default")
    library.makeUnreadable("library_settings")

    val unmarked = OfferChoice(stored.id, stored.fields.name, stored.fields.format, isDefault = false)
    library.assertFallsBackWithOneEntry(OfferChoices.Read(listOf(unmarked))) { offerChoices() }
  }

  private suspend fun LiveLibrary.offerChoices(): OfferChoices = OfferChoiceReads(koin.get(), koin.get()).read()

  private fun <T> LiveLibrary.assertFallsBackWithOneEntry(
    fallback: T,
    read: suspend LiveLibrary.(CoroutineScope) -> T,
  ) = RecordedFallbacks().use { fallbacks ->
    assertEquals(fallback, runBlocking { read(this) })
    assertContains(fallbacks.entries.single(), "SQLiteException")
  }
}
