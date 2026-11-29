package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.ui.state.PageHold
import dev.marzahn.gloriana.ui.state.StateCell
import dev.marzahn.gloriana.ui.state.asCell
import dev.marzahn.gloriana.ui.state.part
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

internal class OpenModelSettings(val session: StateCell<ModelSettingsSession>, val close: () -> Unit)

class ModelSettingsSessions {
  private val held = MutableStateFlow(PageHold<ModelSettingsSession>())

  private val session: StateCell<ModelSettingsSession> =
    held.asCell().part(of = { it.kept ?: ModelSettingsSession() }, with = PageHold<ModelSettingsSession>::with)

  internal val isSaving: Flow<Boolean> = held.map { it.kept?.isSaving == true }

  internal fun pageOpened(): OpenModelSettings {
    held.update { it.opened() }
    return OpenModelSettings(session) { held.update { it.closed() } }
  }
}
