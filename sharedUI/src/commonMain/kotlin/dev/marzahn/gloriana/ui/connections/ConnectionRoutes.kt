package dev.marzahn.gloriana.ui.connections

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.logic.connection.ConnectionTemplate
import dev.marzahn.gloriana.ui.components.BackButtonShown
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EditedItem
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.ItemPageRoute
import dev.marzahn.gloriana.ui.navigation.LocalPageBack
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.SharedContainerRoute
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.replaceTop
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_chat
import dev.marzahn.gloriana.ui.state.DraftEdit
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

@Serializable
sealed interface NewConnectionStart {
  @Serializable
  data class FromTemplate(val template: ConnectionTemplate) : NewConnectionStart

  @Serializable
  data object FromNothing : NewConnectionStart

  companion object {
    val choices: List<NewConnectionStart> = ConnectionTemplate.entries.map(::FromTemplate) + FromNothing
  }
}

enum class ConnectionPageFrom(val destination: Destination) {
  Settings(Destination.Settings) {
    @Composable
    override fun back(onBack: () -> Unit): PageBack = LocalPageBack.current(onBack)
  },
  Chat(Destination.Chats) {
    @Composable
    override fun back(onBack: () -> Unit): PageBack =
      PageBack(stringResource(Res.string.back_to_chat), onBack, BackButtonShown.OnEveryWidth)
  },
  ;

  @Composable
  abstract fun back(onBack: () -> Unit): PageBack
}

data class StoredConnection(val id: Uuid) : EditedItem

@Serializable
sealed interface ConnectionRoute : FullWidthDetailRoute {
  val from: ConnectionPageFrom

  @Serializable
  data class Saved(val id: Uuid, override val from: ConnectionPageFrom = ConnectionPageFrom.Settings) :
    ConnectionRoute, ItemPageRoute, SharedContainerRoute {
    override val edited: EditedItem get() = StoredConnection(id)
    override val sharedContainerKey: String get() = SharedItem.connection(id).containerKey

    internal constructor(id: Uuid, editsDuringItsFirstSave: List<DraftEdit<ConnectionForm>>) : this(id) {
      this.editsDuringItsFirstSave = editsDuringItsFirstSave
    }

    @Transient
    internal var editsDuringItsFirstSave: List<DraftEdit<ConnectionForm>> = emptyList()
      private set
  }

  @Serializable
  data class New(
    val start: NewConnectionStart,
    val opening: Opening,
    val afterSave: AfterSave = AfterSave.OpenIt,
  ) : ConnectionRoute {
    override val from: ConnectionPageFrom get() = ConnectionPageFrom.Settings
  }
}

@Serializable
sealed interface AfterSave {
  @Serializable
  data object OpenIt : AfterSave

  @Serializable
  data class UseInChat(val chatId: Uuid) : AfterSave
}

@Serializable
data object ModelSettingsRoute : NavKey

@Serializable
data object PassphraseRoute : NavKey

fun ShellNavigator.openConnection(route: ConnectionRoute) {
  if (current != Destination.Settings) select(Destination.Settings)
  replaceTop(Destination.Settings, route)
}

fun ShellNavigator.openConnectionFromChat(id: Uuid) {
  push(ConnectionRoute.Saved(id, ConnectionPageFrom.Chat), Destination.Chats)
}

fun ShellNavigator.openPassphraseSettings() {
  if (current != Destination.Settings) select(Destination.Settings)
  if (stack(Destination.Settings).lastOrNull() != PassphraseRoute) {
    push(PassphraseRoute, Destination.Settings)
  }
}
