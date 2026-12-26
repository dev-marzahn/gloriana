package dev.marzahn.gloriana.ui.settings

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.logic.settings.Appearance
import dev.marzahn.gloriana.logic.settings.AppearanceFailure
import dev.marzahn.gloriana.logic.settings.Appearances
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.settings.JavaScriptLevelFailure
import dev.marzahn.gloriana.logic.settings.JavaScriptLevels
import dev.marzahn.gloriana.logic.settings.StartTab
import dev.marzahn.gloriana.logic.settings.StartTabFailure
import dev.marzahn.gloriana.logic.settings.StartTabs
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButtons
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.allowedKeepingLastAnswer
import dev.marzahn.gloriana.ui.state.StoredValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import org.jetbrains.compose.resources.StringResource

data class ShownPreferences(
  val loadsImages: Boolean = false,
  val appearance: ShownChoice<Appearance, AppearanceFailure> = ShownChoice(Appearance.Default),
  val javaScriptLevel: ShownChoice<JavaScriptLevel, JavaScriptLevelFailure> = ShownChoice(JavaScriptLevel.Off),
  val javaScriptGateBlocked: Boolean = false,
  val startTab: ShownChoice<StartTab, StartTabFailure> = ShownChoice(StartTab.Default),
  val shortcutButtons: Int? = null,
)

sealed interface PreferenceIntent : SettingsIntent {
  data class LoadImages(val allowed: Boolean) : PreferenceIntent

  data class AppearanceSheet(val intent: ChoiceSheetIntent<Appearance>) : PreferenceIntent

  data class JavaScriptSheet(val intent: ChoiceSheetIntent<JavaScriptLevel>) : PreferenceIntent

  data class StartTabSheet(val intent: ChoiceSheetIntent<StartTab>) : PreferenceIntent
}

class SettingsPreferences(
  private val images: ImageLoading,
  appearances: Appearances,
  javaScriptLevels: JavaScriptLevels,
  javaScriptGate: JavaScriptGate,
  startTabs: StartTabs,
  shortcuts: ShortcutButtons,
) {
  private val appearance =
    ChoiceSetting(appearances.choice.fallingBackTo(Appearance.Default), save = appearances::choose)

  private val javaScriptLevel =
    ChoiceSetting(javaScriptLevels.level.fallingBackTo(JavaScriptLevel.Off), save = javaScriptLevels::choose)

  private val startTab =
    ChoiceSetting(startTabs.choice.fallingBackTo(StartTab.Default), save = startTabs::choose)

  private val gateBlocks = javaScriptGate.allowedKeepingLastAnswer().map { it == StoredValue.Found(false) }

  val shown: Flow<ShownPreferences> = combine(
    images.allowed,
    appearance.shown,
    javaScriptLevel.shown,
    gateBlocks,
    startTab.shown,
  ) { loadsImages, appearance, level, gateBlocked, startTab ->
    ShownPreferences(loadsImages, appearance, level, gateBlocked, startTab)
  }.combine(shortcuts.count()) { shown, count -> shown.copy(shortcutButtons = count) }

  suspend fun on(intent: PreferenceIntent, confirm: suspend (StringResource) -> Unit) {
    when (intent) {
      is PreferenceIntent.LoadImages -> images.allow(intent.allowed)
      is PreferenceIntent.AppearanceSheet -> appearance.on(intent.intent)
      is PreferenceIntent.JavaScriptSheet -> javaScriptLevel.on(intent.intent)
      is PreferenceIntent.StartTabSheet -> startTab.on(intent.intent) { confirm(it.savedMessage) }
    }
  }
}

private fun ShortcutButtons.count(): Flow<Int?> =
  buttons.map<List<ShortcutButton>, Int?> { it.size }.onStart { emit(null) }.fallingBackTo(null)
