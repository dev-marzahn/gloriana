package dev.marzahn.gloriana.ui.settings.summary

import dev.marzahn.gloriana.ui.state.PageHold
import dev.marzahn.gloriana.ui.state.StateCell
import dev.marzahn.gloriana.ui.state.asCell
import dev.marzahn.gloriana.ui.state.part
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal class OpenSummarySettings(val session: StateCell<SummarySettingsSession>, val close: () -> Unit)

class SummarySettingsSessions {
  private val held = MutableStateFlow(PageHold<SummarySettingsSession>())

  private val session: StateCell<SummarySettingsSession> = held.asCell().part(
    of = { it.kept ?: SummarySettingsSession.Loading() },
    with = PageHold<SummarySettingsSession>::with,
  )

  internal fun pageOpened(): OpenSummarySettings {
    held.update { it.opened() }
    return OpenSummarySettings(session) { held.update { it.closed() } }
  }
}
