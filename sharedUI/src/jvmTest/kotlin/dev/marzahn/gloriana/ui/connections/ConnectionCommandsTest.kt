package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.settings.MakeDefaultResult
import dev.marzahn.gloriana.logic.storage.ChatSetting
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val WAIT_MILLIS = 10_000L

class ConnectionCommandsTest {
  private class Fixture(val library: LiveLibrary) {
    val sessions: ConnectionSessions = library.koin.get()
    val commands: ConnectionCommands = library.koin.get()
    val repository: ConnectionRepository = library.koin.get()
    val home: Connection = library.created("Home")
    val work: Connection = library.created("Work")

    init {
      assertEquals(MakeDefaultResult.Made, runBlocking { repository.makeDefault(home.id) })
    }

    fun impactAskedFor(connection: Connection): DeleteImpact = runBlocking {
      commands.onStored.askToDelete(connection.id)
      withTimeout(WAIT_MILLIS) {
        val asked = sessions.session(connection.id).first { it.work.activity is ItemActivity.ConfirmingDelete }
        assertIs<ItemActivity.ConfirmingDelete>(asked.work.activity).impact
      }
    }
  }

  private fun withTwoConnections(block: Fixture.() -> Unit) = LiveLibrary.use { Fixture(it).block() }

  @Test
  fun theDeleteQuestionNamesTheDefaultTheChatsMoveTo() = withTwoConnections {
    library.chatsUsing[ChatSetting.Connection to work.id] = 3

    assertEquals(DeleteImpact.MovesChats(chats = 3, movingTo = "Home"), impactAskedFor(work))
  }

  @Test
  fun deletingTheDefaultLeavesItsChatsWithNoConnection() = withTwoConnections {
    library.chatsUsing[ChatSetting.Connection to home.id] = 2

    assertEquals(DeleteImpact.MovesChats(chats = 2, movingTo = null), impactAskedFor(home))
  }

  @Test
  fun withNoDefaultTheChatsAreLeftWithNoConnection() = withTwoConnections {
    runBlocking { repository.delete(home.id) }
    assertNull(library.default())
    library.chatsUsing[ChatSetting.Connection to work.id] = 1

    assertEquals(DeleteImpact.MovesChats(chats = 1, movingTo = null), impactAskedFor(work))
  }

  @Test
  fun chatsThatCannotBeCountedAskWithoutTheCount() = withTwoConnections {
    library.chatsUsing.cannotCount()

    assertEquals(DeleteImpact.Unknown, impactAskedFor(work))
  }

  @Test
  fun aConnectionNoChatUsesIsAskedAboutWithoutACount() = withTwoConnections {
    assertEquals(DeleteImpact.NoChats, impactAskedFor(work))
  }

  @Test
  fun aDefaultThatCannotBeReadAsksWithoutTheCount() = withTwoConnections {
    library.chatsUsing[ChatSetting.Connection to work.id] = 3
    library.makeUnreadable("library_settings")

    assertEquals(DeleteImpact.Unknown, impactAskedFor(work))
  }

  @Test
  fun aDefaultWhoseRowCannotBeReadAsksWithoutTheCount() = withTwoConnections {
    library.chatsUsing[ChatSetting.Connection to work.id] = 3
    library.makeUnreadable("connections")

    assertEquals(DeleteImpact.Unknown, impactAskedFor(work))
  }
}
