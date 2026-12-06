package dev.marzahn.gloriana.ui.summary

import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class SummaryRoute(val chatId: Uuid) : NavKey

fun ShellNavigator.openSummary(chatId: Uuid) {
  push(SummaryRoute(chatId), Destination.Chats)
}
