package dev.marzahn.gloriana.ui.navigation

import androidx.navigation3.runtime.NavKey
import androidx.savedstate.serialization.decodeFromSavedState
import androidx.savedstate.serialization.encodeToSavedState
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.ModelSettingsRoute
import dev.marzahn.gloriana.ui.connections.NewConnectionStart
import dev.marzahn.gloriana.ui.connections.PassphraseRoute
import dev.marzahn.gloriana.ui.lorebooks.LorebookEntryRoute
import dev.marzahn.gloriana.ui.lorebooks.LorebookRoute
import dev.marzahn.gloriana.ui.lorebooks.NewLorebookRoute
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.presets.NewPresetRoute
import dev.marzahn.gloriana.ui.presets.PresetEntryRoute
import dev.marzahn.gloriana.ui.presets.PresetRoute
import dev.marzahn.gloriana.ui.presets.PresetWrapperRoute
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutButtonRoute
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutButtonsRoute
import dev.marzahn.gloriana.ui.settings.summary.SummarySettingsFrom
import dev.marzahn.gloriana.ui.settings.summary.SummarySettingsRoute
import dev.marzahn.gloriana.ui.summary.SummaryRoute
import kotlinx.serialization.PolymorphicSerializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class BackStackTest {
  private val serializer = PolymorphicSerializer(NavKey::class)

  private fun assertSurvives(key: NavKey) {
    val saved = encodeToSavedState(serializer, key, backStackConfiguration)
    assertEquals(key, decodeFromSavedState(serializer, saved, backStackConfiguration))
  }

  @Test
  fun everyDestinationsRootSurvivesSavedState() {
    Destination.entries.forEach { assertSurvives(it.root) }
  }

  @Test
  fun everyPushedScreenSurvivesSavedState() {
    val opening = Opening.fresh(UuidV7IdFactory)
    listOf(
      CharacterRoute(Uuid.random()),
      CharacterRoute(Uuid.random(), LibraryPageFrom.Chat),
      ConnectionRoute.Saved(Uuid.random()),
      ConnectionRoute.New(NewConnectionStart.FromNothing, opening),
      ModelSettingsRoute,
      PassphraseRoute,
      PresetRoute(Uuid.random()),
      PresetRoute(Uuid.random(), LibraryPageFrom.Chat),
      NewPresetRoute(opening),
      PresetEntryRoute(PresetRoute(Uuid.random()), Uuid.random()),
      PresetEntryRoute(PresetRoute(Uuid.random(), LibraryPageFrom.Chat), Uuid.random()),
      PresetEntryRoute(NewPresetRoute(opening), Uuid.random()),
      PersonaRoute.Saved(Uuid.random()),
      PersonaRoute.Saved(Uuid.random(), LibraryPageFrom.Chat),
      PersonaRoute.New(opening),
      ShortcutButtonsRoute,
      ShortcutButtonRoute.Saved(Uuid.random()),
      ShortcutButtonRoute.New(opening),
      SummarySettingsRoute(),
      SummarySettingsRoute(SummarySettingsFrom.Summary),
      SummaryRoute(Uuid.random()),
      LorebookRoute(Uuid.random()),
      LorebookRoute(Uuid.random(), LibraryPageFrom.Chat),
      NewLorebookRoute(opening),
      LorebookEntryRoute(LorebookRoute(Uuid.random()), Uuid.random()),
      LorebookEntryRoute(LorebookRoute(Uuid.random(), LibraryPageFrom.Chat), Uuid.random()),
      LorebookEntryRoute(NewLorebookRoute(opening), Uuid.random()),
    ).forEach(::assertSurvives)
    WrapperPrompt.entries.forEach {
      assertSurvives(PresetWrapperRoute(PresetRoute(Uuid.random()), it))
      assertSurvives(PresetWrapperRoute(PresetRoute(Uuid.random(), LibraryPageFrom.Chat), it))
      assertSurvives(PresetWrapperRoute(NewPresetRoute(opening), it))
    }
    NewConnectionStart.choices.forEach { assertSurvives(ConnectionRoute.New(it, opening)) }
  }
}
