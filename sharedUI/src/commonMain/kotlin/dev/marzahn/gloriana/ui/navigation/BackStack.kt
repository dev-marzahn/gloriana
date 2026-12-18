package dev.marzahn.gloriana.ui.navigation

import androidx.navigation3.runtime.NavKey
import androidx.savedstate.serialization.SavedStateConfiguration
import dev.marzahn.gloriana.ui.bulkimport.BulkImportRoute
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.characters.NewCharacterRoute
import dev.marzahn.gloriana.ui.chats.ChatRoute
import dev.marzahn.gloriana.ui.chats.ChatsRoute
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.contextlog.ContextLogRoute
import dev.marzahn.gloriana.ui.contextlog.ContextLogsRoute
import dev.marzahn.gloriana.ui.connections.ModelSettingsRoute
import dev.marzahn.gloriana.ui.connections.PassphraseRoute
import dev.marzahn.gloriana.ui.janitor.JanitorBrowseRoute
import dev.marzahn.gloriana.ui.janitor.JanitorSignInRoute
import dev.marzahn.gloriana.ui.library.LibraryRoute
import dev.marzahn.gloriana.ui.lorebooks.LorebookEntryRoute
import dev.marzahn.gloriana.ui.lorebooks.LorebookRoute
import dev.marzahn.gloriana.ui.lorebooks.NewLorebookRoute
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.presets.NewPresetRoute
import dev.marzahn.gloriana.ui.presets.PresetEntryRoute
import dev.marzahn.gloriana.ui.presets.PresetRoute
import dev.marzahn.gloriana.ui.presets.PresetWrapperRoute
import dev.marzahn.gloriana.ui.regexscripts.NewRegexSetRoute
import dev.marzahn.gloriana.ui.regexscripts.RegexReplacementRoute
import dev.marzahn.gloriana.ui.regexscripts.RegexSetRoute
import dev.marzahn.gloriana.ui.settings.SettingsRoute
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutButtonRoute
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutButtonsRoute
import dev.marzahn.gloriana.ui.settings.summary.SummarySettingsRoute
import dev.marzahn.gloriana.ui.settings.tavo.TavoImportRoute
import dev.marzahn.gloriana.ui.settings.writing.WritingSettingsRoute
import dev.marzahn.gloriana.ui.summary.SummaryRoute
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

internal val backStackConfiguration = SavedStateConfiguration {
  serializersModule = SerializersModule {
    polymorphic(NavKey::class) {
      subclass(ChatsRoute::class)
      subclass(ChatRoute::class)
      subclass(LibraryRoute::class)
      subclass(CharacterRoute::class)
      subclass(NewCharacterRoute::class)
      subclass(JanitorBrowseRoute::class)
      subclass(JanitorSignInRoute::class)
      subclass(SettingsRoute::class)
      subclass(ConnectionRoute.Saved::class)
      subclass(ConnectionRoute.New::class)
      subclass(ModelSettingsRoute::class)
      subclass(PassphraseRoute::class)
      subclass(PresetRoute::class)
      subclass(NewPresetRoute::class)
      subclass(PresetEntryRoute::class)
      subclass(PresetWrapperRoute::class)
      subclass(PersonaRoute.Saved::class)
      subclass(PersonaRoute.New::class)
      subclass(ShortcutButtonsRoute::class)
      subclass(ShortcutButtonRoute.Saved::class)
      subclass(ShortcutButtonRoute.New::class)
      subclass(SummarySettingsRoute::class)
      subclass(WritingSettingsRoute::class)
      subclass(TavoImportRoute::class)
      subclass(BulkImportRoute::class)
      subclass(SummaryRoute::class)
      subclass(ContextLogsRoute::class)
      subclass(ContextLogRoute::class)
      subclass(LorebookRoute::class)
      subclass(NewLorebookRoute::class)
      subclass(LorebookEntryRoute::class)
      subclass(RegexSetRoute::class)
      subclass(NewRegexSetRoute::class)
      subclass(RegexReplacementRoute::class)
    }
  }
}
