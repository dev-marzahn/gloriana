package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.failingAs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.serializer

internal val FixedStartTabSetting = LibrarySetting("startTab", serializer<Tab>())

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
  private val latestTabToRecord = MutableStateFlow<Tab?>(null)

  val choice: Flow<StartTab> = settings.observe(FixedStartTabSetting).map(StartTab::fixedOrLastTabUsed)

  init {
    scope.launch { latestTabToRecord.filterNotNull().collect { recordOrDropOnFailure(it) } }
  }

  suspend fun opening(): Tab =
    when (val choice = storedChoiceOrDefault()) {
      is StartTab.Fixed -> choice.tab
      StartTab.LastTabUsed -> failingAs(null) { lastTab.read() } ?: OpeningWhenNoTabRecorded
    }

  private suspend fun storedChoiceOrDefault(): StartTab =
    failingAs(StartTab.Default) { StartTab.fixedOrLastTabUsed(settings.read(FixedStartTabSetting)) }

  fun recordShown(tab: Tab) {
    latestTabToRecord.value = tab
  }

  suspend fun choose(choice: StartTab): StartTabFailure? =
    failingAs(StartTabFailure.NotChanged, storageFull = StartTabFailure.NoStorage) {
      settings.write(FixedStartTabSetting, (choice as? StartTab.Fixed)?.tab)
      null
    }

  private suspend fun recordOrDropOnFailure(tab: Tab) = failingAs(Unit) { lastTab.record(tab) }
}
