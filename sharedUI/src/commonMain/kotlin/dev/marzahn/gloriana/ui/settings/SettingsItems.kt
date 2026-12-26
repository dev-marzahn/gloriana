package dev.marzahn.gloriana.ui.settings

import dev.marzahn.gloriana.ui.lists.ADD_ROW_KEY
import dev.marzahn.gloriana.ui.lists.rowOrAddRowAt
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.settings_group_chats
import dev.marzahn.gloriana.ui.resources.settings_group_connections
import dev.marzahn.gloriana.ui.resources.settings_group_every_connection
import dev.marzahn.gloriana.ui.resources.settings_group_import
import dev.marzahn.gloriana.ui.resources.settings_group_keys
import dev.marzahn.gloriana.ui.resources.settings_group_look
import dev.marzahn.gloriana.ui.resources.settings_group_opening
import org.jetbrains.compose.resources.StringResource

internal sealed interface SettingsItem {
  val key: String

  data class Group(val title: StringResource) : SettingsItem {
    override val key = "group-$title"
  }

  data object Notes : SettingsItem {
    override val key = "notes"
  }

  data object Loading : SettingsItem {
    override val key = "loading"
  }

  data object LoadFailed : SettingsItem {
    override val key = "load-failed"
  }

  data object Add : SettingsItem {
    override val key = ADD_ROW_KEY
  }

  data object Empty : SettingsItem {
    override val key = "empty"
  }

  sealed interface Row : SettingsItem {
    data object ModelSettings : Row {
      override val key = "model-settings"
    }

    data object Passphrase : Row {
      override val key = "passphrase"
    }

    data object AppearanceRow : Row {
      override val key = "appearance"
    }

    data object LoadImages : Row {
      override val key = "load-images"
    }

    data object JavaScriptLevel : Row {
      override val key = "javascript-level"
    }

    data object ShortcutButtons : Row {
      override val key = "shortcut-buttons"
    }

    data object SummarySettings : Row {
      override val key = "summary-settings"
    }

    data object WritingSettings : Row {
      override val key = "writing-settings"
    }

    data object StartTabRow : Row {
      override val key = "start-tab"
    }

    data object SillyTavernImport : Row {
      override val key = "sillytavern-import"
    }

    data object TavoImport : Row {
      override val key = "tavo-import"
    }
  }
}

internal class SettingsRows(state: SettingsState, inPane: Boolean, reordering: Boolean) {
  val connections = (state.connections as? ConnectionsList.Loaded)?.rows.orEmpty()

  val before: List<SettingsItem> = buildList {
    add(SettingsItem.Group(Res.string.settings_group_connections))
    add(SettingsItem.Notes)
    when (state.connections) {
      ConnectionsList.Loading -> add(SettingsItem.Loading)
      ConnectionsList.CouldNotLoad -> add(SettingsItem.LoadFailed)
      is ConnectionsList.Loaded -> Unit
    }
  }

  val after: List<SettingsItem> = buildList {
    if (reordering) return@buildList
    (state.connections as? ConnectionsList.Loaded)?.let { list ->
      add(if (list.rows.isNotEmpty() || inPane) SettingsItem.Add else SettingsItem.Empty)
    }
    add(SettingsItem.Group(Res.string.settings_group_every_connection))
    add(SettingsItem.Row.ModelSettings)
    if (state.keys.showsPassphrase) {
      add(SettingsItem.Group(Res.string.settings_group_keys))
      add(SettingsItem.Row.Passphrase)
    }
    add(SettingsItem.Group(Res.string.settings_group_look))
    add(SettingsItem.Row.AppearanceRow)
    add(SettingsItem.Group(Res.string.settings_group_chats))
    add(SettingsItem.Row.LoadImages)
    add(SettingsItem.Row.JavaScriptLevel)
    add(SettingsItem.Row.ShortcutButtons)
    add(SettingsItem.Row.SummarySettings)
    add(SettingsItem.Row.WritingSettings)
    add(SettingsItem.Group(Res.string.settings_group_opening))
    add(SettingsItem.Row.StartTabRow)
    add(SettingsItem.Group(Res.string.settings_group_import))
    add(SettingsItem.Row.SillyTavernImport)
    add(SettingsItem.Row.TavoImport)
  }

  val focusAfterDelete: String? = (state.focus as? ListFocus.Row)?.let { focused ->
    rowOrAddRowAt(
      focused.index,
      connections.map { it.id },
      after.firstOrNull { it == SettingsItem.Add || it == SettingsItem.Empty }?.key,
    )
  }
}
