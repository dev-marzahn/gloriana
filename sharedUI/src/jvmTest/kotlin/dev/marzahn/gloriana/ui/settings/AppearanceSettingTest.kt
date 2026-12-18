package dev.marzahn.gloriana.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.settings.Appearance
import dev.marzahn.gloriana.logic.settings.Appearances
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.appearance_choice_text
import dev.marzahn.gloriana.ui.resources.appearance_dark_line
import dev.marzahn.gloriana.ui.resources.appearance_light_line
import dev.marzahn.gloriana.ui.resources.appearance_not_changed
import dev.marzahn.gloriana.ui.resources.appearance_row_description
import dev.marzahn.gloriana.ui.resources.appearance_system_line
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.settings_group_look
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.tap
import dev.marzahn.gloriana.ui.testing.tapDestination
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.LightLookColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L
private const val COLOR_TOLERANCE = 0.03f
private const val PROBE_INSET_PX = 4

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class AppearanceSettingTest {
  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitGone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  private fun row(choice: Appearance) =
    hasContentDescription(text(Res.string.appearance_row_description, text(choice.label)))

  private fun option(choice: Appearance) =
    hasText(text(choice.label)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

  private fun ComposeUiTest.assertRenderedCanvas(dark: Boolean) {
    val expected = if (dark) DarkLookColors.canvas else LightLookColors.canvas
    waitUntil(timeoutMillis = WAIT_MILLIS) {
      val pixels = onAllNodes(isRoot()).onFirst().captureToImage().toPixelMap()
      pixels[pixels.width - PROBE_INSET_PX, PROBE_INSET_PX].isCloseTo(expected)
    }
    val pixels = onAllNodes(isRoot()).onFirst().captureToImage().toPixelMap()
    val actual = pixels[pixels.width - PROBE_INSET_PX, PROBE_INSET_PX]
    assertTrue(actual.isCloseTo(expected), "Expected rendered canvas $expected (dark=$dark), got $actual")
  }

  private fun Color.isCloseTo(other: Color): Boolean =
    abs(red - other.red) <= COLOR_TOLERANCE &&
      abs(green - other.green) <= COLOR_TOLERANCE &&
      abs(blue - other.blue) <= COLOR_TOLERANCE

  private fun ComposeUiTest.openSettingsToAppearance(
    library: LiveLibrary,
    current: Appearance,
    systemDark: () -> Boolean = { false },
    onAppearanceChange: (Appearance, Boolean) -> Unit = { _, _ -> },
  ) {
    setContent {
      library.Show {
        App(systemDark = systemDark(), onAppearanceChange = onAppearanceChange)
      }
    }
    tapDestination(Res.string.destination_settings)
    waitFor(hasScrollToNodeAction())
    onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(row(current))
  }

  private fun ComposeUiTest.openAppearanceChoice(
    library: LiveLibrary,
    current: Appearance,
    systemDark: () -> Boolean = { false },
    onAppearanceChange: (Appearance, Boolean) -> Unit = { _, _ -> },
  ) {
    openSettingsToAppearance(library, current, systemDark, onAppearanceChange)
    tap(row(current))
    waitFor(option(current) and isSelected())
  }

  private fun LiveLibrary.storedChoice() = runBlocking { koin.get<Appearances>().choice.first() }

  @Test
  fun rowAndChoiceReadAsSpecifiedWithSystemDefaultSelected() = LiveLibrary.use { library ->
    runComposeUiTest {
      openSettingsToAppearance(library, Appearance.SystemDefault)

      waitFor(hasText(text(Res.string.settings_group_look)))
      waitFor(row(Appearance.SystemDefault))

      tap(row(Appearance.SystemDefault))
      waitFor(option(Appearance.SystemDefault) and isSelected())
      waitFor(hasText(text(Res.string.appearance_choice_text)))
      waitFor(hasText(text(Res.string.appearance_system_line)))
      waitFor(hasText(text(Res.string.appearance_light_line)))
      waitFor(hasText(text(Res.string.appearance_dark_line)))

      tap(option(Appearance.SystemDefault))
      waitGone(option(Appearance.SystemDefault))
    }
    assertEquals(Appearance.SystemDefault, library.storedChoice())
  }

  @Test
  fun lightAndDarkOverrideSystemModeAtOnceAndSystemDefaultFollowsSystem() = LiveLibrary.use { library ->
    var systemDark by mutableStateOf(false)
    var applied by mutableStateOf<Pair<Appearance, Boolean>?>(null)
    runComposeUiTest {
      openSettingsToAppearance(library, Appearance.SystemDefault, systemDark = { systemDark }) { choice, dark ->
        applied = choice to dark
      }
      assertEquals(Appearance.SystemDefault to false, applied)
      assertRenderedCanvas(dark = false)

      tap(row(Appearance.SystemDefault))
      waitFor(option(Appearance.SystemDefault) and isSelected())
      tap(option(Appearance.Dark))
      waitGone(option(Appearance.Dark))
      waitFor(row(Appearance.Dark))
      assertEquals(Appearance.Dark to true, applied)
      assertRenderedCanvas(dark = true)
      assertEquals(Appearance.Dark, library.storedChoice())

      systemDark = true
      waitForIdle()
      assertEquals(Appearance.Dark to true, applied)
      assertRenderedCanvas(dark = true)

      tap(row(Appearance.Dark))
      waitFor(option(Appearance.Dark) and isSelected())
      tap(option(Appearance.Light))
      waitGone(option(Appearance.Light))
      waitFor(row(Appearance.Light))
      assertEquals(Appearance.Light to false, applied)
      assertRenderedCanvas(dark = false)
      assertEquals(Appearance.Light, library.storedChoice())

      tap(row(Appearance.Light))
      waitFor(option(Appearance.Light) and isSelected())
      tap(option(Appearance.SystemDefault))
      waitGone(option(Appearance.SystemDefault))
      waitFor(row(Appearance.SystemDefault))
      assertEquals(Appearance.SystemDefault to true, applied)
      assertRenderedCanvas(dark = true)

      systemDark = false
      waitForIdle()
      assertEquals(Appearance.SystemDefault to false, applied)
      assertRenderedCanvas(dark = false)
    }
  }

  @Test
  fun storedDarkChoiceAppliesOnNextLaunchEvenInLightSystem() = LiveLibrary.use { library ->
    runBlocking { library.koin.get<Appearances>().choose(Appearance.Dark) }
    var applied: Pair<Appearance, Boolean>? = null
    runComposeUiTest {
      openSettingsToAppearance(library, Appearance.Dark, systemDark = { false }) { choice, dark ->
        applied = choice to dark
      }
      waitFor(row(Appearance.Dark))
      assertRenderedCanvas(dark = true)
    }
    assertEquals(Appearance.Dark to true, applied)
  }

  @Test
  fun aChoiceThatCantBeSavedKeepsTheSheetOpenAndModeUnchanged() = LiveLibrary.use { library ->
    library.refuseChangesTo("library_settings")
    var applied: Pair<Appearance, Boolean>? = null
    runComposeUiTest {
      openAppearanceChoice(library, Appearance.SystemDefault, systemDark = { false }) { choice, dark ->
        applied = choice to dark
      }

      tap(option(Appearance.Dark))

      waitFor(hasText(text(Res.string.appearance_not_changed), substring = true))
      waitFor(option(Appearance.SystemDefault) and isSelected())
      assertEquals(Appearance.SystemDefault to false, applied)
    }
    assertEquals(Appearance.SystemDefault, library.storedChoice())
  }
}
