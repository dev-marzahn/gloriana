package dev.marzahn.gloriana.ui.chats

import kotlin.uuid.Uuid

data class ChatPageActions(
  val on: (ChatIntent) -> Unit,
  val open: (ChatTarget) -> Unit,
) {
  fun beforeSendingWithAConnection(first: () -> Unit) = before(first) { it is ChatIntent.SendWith }

  fun beforeEveryMessageChange(first: () -> Unit) = before(first) { it is MessageIntent || it == ChatIntent.Retry }

  private fun before(first: () -> Unit, applies: (ChatIntent) -> Boolean) = copy(
    on = { intent ->
      if (applies(intent)) first()
      on(intent)
    },
  )
}

sealed interface ChatTarget {
  data object ExportFile : ChatTarget

  data object NewConnection : ChatTarget

  sealed interface Page : ChatTarget

  data class Character(val id: Uuid) : Page

  data class Choice(val kind: PickerKind, val id: Uuid) : Page

  data class PresetInLibrary(val id: Uuid) : Page

  data class Lorebook(val id: Uuid) : Page

  data class RegexSet(val id: Uuid) : Page

  data class Log(val id: Uuid) : Page

  data object Logs : Page

  data object Summary : Page

  data object SummarySettings : Page

  data object WritingSettings : Page

  data object ShortcutButtons : Page
}
