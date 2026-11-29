package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal val FixedStartTabSetting = LibrarySetting("startTab", Tab.serializer())

private val OpeningWhenNoTabRecorded = Tab.Chats

interface LastTabStore {
  fun read(): Tab?

  fun record(tab: Tab)
}

class StartTabs(
  private val settings: LibrarySettings,
  private val lastTab: LastTabStore,
  scope: ApplicationScope,
) {
  private val latestSwitchToRecord = MutableStateFlow<Tab?>(null)

  val choice: Flow<StartTab> = settings.observe(FixedStartTabSetting).map(StartTab::fixedOrLastTabUsed)

  init {
    scope.launch { latestSwitchToRecord.filterNotNull().collect { recordOrDropOnFailure(it) } }
  }

  suspend fun opening(): Tab =
    when (val choice = storedChoiceOrDefault()) {
      is StartTab.Fixed -> choice.tab
      StartTab.LastTabUsed -> failingAs(null) { lastTab.read() } ?: OpeningWhenNoTabRecorded
    }

  private suspend fun storedChoiceOrDefault(): StartTab =
    failingAs(StartTab.Default) { StartTab.fixedOrLastTabUsed(settings.read(FixedStartTabSetting)) }

  fun switchedTo(tab: Tab) {
    latestSwitchToRecord.value = tab
  }

  suspend fun choose(choice: StartTab): StartTabFailure? =
    failingAs({ if (it.isStorageFull()) StartTabFailure.NoStorage else StartTabFailure.NotChanged }) {
      settings.write(FixedStartTabSetting, (choice as? StartTab.Fixed)?.tab)
      null
    }

  private suspend fun recordOrDropOnFailure(tab: Tab) = failingAs(Unit) { lastTab.record(tab) }
}
