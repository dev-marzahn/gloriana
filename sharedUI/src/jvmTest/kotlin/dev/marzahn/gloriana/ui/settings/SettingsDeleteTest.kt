package dev.marzahn.gloriana.ui.settings

import androidx.lifecycle.ViewModelStore
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.storage.ChatSetting
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

private const val WAIT_MILLIS = 10_000L
private const val STORE_KEY = "settings"

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsDeleteTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private fun CoroutineScope.shownSettings(library: LiveLibrary, store: ViewModelStore): SettingsViewModel {
    val settings = library.koin.get<SettingsViewModel>()
    store.put(STORE_KEY, settings)
    launch(Dispatchers.Main) { settings.state.collect {} }
    return settings
  }

  private suspend fun SettingsViewModel.askedImpact(name: String): DeleteImpact? {
    val row = withTimeout(WAIT_MILLIS) {
      state.first { shown -> (shown.connections as? ConnectionsList.Loaded)?.rows?.any { it.name == name } == true }
    }.let { shown -> (shown.connections as ConnectionsList.Loaded).rows.single { it.name == name } }
    on(SettingsIntent.Row(RowAction.AskToDelete(row.id)))
    return withTimeout(WAIT_MILLIS) {
      state.first { shown -> shown.rowWork[row.id]?.work?.askedImpact != null }
    }.rowWork.getValue(row.id).work.askedImpact
  }

  @Test
  fun theRowsDeleteQuestionNamesTheChatsThatMoveToTheDefault() = LiveLibrary.use { library ->
    runBlocking {
      val home = library.created("Home")
      val work = library.created("Work")
      library.koin.get<ConnectionRepository>().makeDefault(home.id)
      library.chatsUsing[ChatSetting.Connection to work.id] = 4
      val settings = shownSettings(library, ViewModelStore())

      val impact = settings.askedImpact("Work")

      assertEquals(DeleteImpact.MovesChats(chats = 4, movingTo = "Home"), impact)
      coroutineContext.cancelChildren()
    }
  }
}
