package dev.marzahn.gloriana.ui.settings.summary

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.components.BackButtonShown
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EditedItem
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.ItemPageRoute
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_chat
import dev.marzahn.gloriana.ui.resources.back_to_settings
import dev.marzahn.gloriana.ui.resources.summary_title
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

enum class SummarySettingsFrom(
  val destination: Destination,
  private val backTo: StringResource,
  private val backShown: BackButtonShown,
) {
  Settings(Destination.Settings, Res.string.back_to_settings, BackButtonShown.BelowTheWorkbench),
  Summary(Destination.Chats, Res.string.summary_title, BackButtonShown.OnEveryWidth),
  Chat(Destination.Chats, Res.string.back_to_chat, BackButtonShown.OnEveryWidth),
  ;

  @Composable
  fun back(onBack: () -> Unit): PageBack = PageBack(stringResource(backTo), onBack, backShown)
}

data object EditedSummarySettings : EditedItem

@Serializable
data class SummarySettingsRoute(val from: SummarySettingsFrom = SummarySettingsFrom.Settings) :
  FullWidthDetailRoute, ItemPageRoute {
  override val edited: EditedItem get() = EditedSummarySettings
}

fun ShellNavigator.openSummarySettingsFromSummary() {
  push(SummarySettingsRoute(SummarySettingsFrom.Summary), Destination.Chats)
}

fun ShellNavigator.openSummarySettingsFromChat() {
  push(SummarySettingsRoute(SummarySettingsFrom.Chat), Destination.Chats)
}
