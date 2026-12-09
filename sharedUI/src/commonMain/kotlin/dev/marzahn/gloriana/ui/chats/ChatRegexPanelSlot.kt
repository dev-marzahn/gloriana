package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import kotlin.uuid.Uuid

sealed interface ChatRegexPanelSlot {
  fun withOpenSet(onOpen: (Uuid) -> Unit): ChatRegexPanelSlot = this

  data object None : ChatRegexPanelSlot

  interface Attached : ChatRegexPanelSlot {
    @Composable
    fun Row(page: ChatPage, onOpen: () -> Unit)

    @Composable
    fun ColumnScope.ListPage(page: ChatPage, onBack: () -> Unit, onAttach: () -> Unit)

    @Composable
    fun ColumnScope.AttachPage(page: ChatPage, onBack: () -> Unit)
  }
}
