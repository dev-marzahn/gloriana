package dev.marzahn.gloriana.ui.connections

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.test
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.default_mark
import dev.marzahn.gloriana.ui.resources.create_connection
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.discard
import dev.marzahn.gloriana.ui.resources.in_progress
import dev.marzahn.gloriana.ui.resources.keep_editing
import dev.marzahn.gloriana.ui.resources.make_default
import dev.marzahn.gloriana.ui.resources.field_model
import dev.marzahn.gloriana.ui.resources.model_settings
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.sampler_temperature
import dev.marzahn.gloriana.ui.resources.slider_not_sent
import dev.marzahn.gloriana.ui.resources.slider_unset
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.inDetailHeader
import dev.marzahn.gloriana.ui.testing.setProgress
import dev.marzahn.gloriana.ui.testing.sliderNamed
import dev.marzahn.gloriana.ui.testing.sliderShowing
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ConnectionScreensTest {
  private suspend fun ComposeUiTest.openSettings(library: LiveLibrary) {
    setContent { library.Show { App() } }
    tap(hasContentDescription(getString(Res.string.destination_settings)) and hasClickAction())
  }

  private suspend fun ComposeUiTest.tap(text: StringResource) = tap(hasText(getString(text)) and hasClickAction())

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    val enabled = matcher and isEnabled()
    waitFor(enabled)
    onAllNodes(enabled).onFirst().performClick()
  }

  private suspend fun busySave() =
    hasText(getString(Res.string.save)) and hasStateDescription(getString(Res.string.in_progress)) and isNotEnabled()

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.field(showing: String): SemanticsNodeInteraction {
    val matcher = hasSetTextAction() and (hasText(showing) or hasAnyDescendant(hasText(showing)))
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    return onAllNodes(matcher).onFirst()
  }

  private suspend fun menuOf(name: String) = hasContentDescription(getString(Res.string.more_for, name))

  private suspend fun ComposeUiTest.rowMenu(name: String) = tap(menuOf(name))

  private suspend fun ComposeUiTest.pageMenu(name: String) {
    val menu = menuOf(name).inDetailHeader()
    waitFor(menu)
    onNode(menu).performClick()
  }

  private suspend fun rowMarkedDefault(name: String) =
    hasText(name) and hasText(getString(Res.string.default_mark)) and hasClickAction()

  private fun listRow(name: String) = hasText(name) and hasClickAction() and !hasSetTextAction()

  private fun ComposeUiTest.openRow(name: String) = tap(listRow(name))

  private suspend fun ComposeUiTest.noDiscardQuestion() {
    assertTrue(onAllNodesWithText(getString(Res.string.discard)).fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun creatingFromATemplateSavesItAndListsIt() = LiveLibrary.use { library ->
    runComposeUiTest {
      openSettings(library)
      tap(Res.string.create_connection)
      tap(hasText("Anthropic") and hasClickAction())
      field(getString(Res.string.field_model)).performTextReplacement("claude-test")
      tap(Res.string.save)

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().isNotEmpty() }
      val saved = library.connections().single()
      assertEquals("Anthropic", saved.fields.name)
      assertEquals("claude-test", saved.fields.model)
      waitFor(listRow("Anthropic"))
      waitForIdle()
      noDiscardQuestion()

      field("claude-test").performTextReplacement("claude-next")
      tap(Res.string.save)
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().single().fields.model == "claude-next" }
      assertEquals(1, library.connections().size)
    }
  }

  @Test
  fun editingASavedConnectionSavesTheChange() = LiveLibrary.use { library ->
    runComposeUiTest {
      library.created("Work")
      openSettings(library)
      openRow("Work")
      field("Work").performTextReplacement("Home")
      tap(Res.string.save)

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().single().fields.name == "Home" }
      waitFor(listRow("Home"))
    }
  }

  @Test
  fun makingAConnectionTheDefaultFromItsRowMovesTheMark() = LiveLibrary.use { library ->
    runComposeUiTest {
      val work = library.created("Work")
      val home = library.created("Home")
      assertEquals(work.id, library.default())
      openSettings(library)
      waitFor(rowMarkedDefault("Work"))
      rowMenu("Home")
      tap(Res.string.make_default)

      waitFor(rowMarkedDefault("Home"))
      assertEquals(home.id, library.default())
      assertTrue(onAllNodes(rowMarkedDefault("Work")).fetchSemanticsNodes().isEmpty())
    }
  }

  @Test
  fun deletingFromTheRowRemovesIt() = LiveLibrary.use { library ->
    runComposeUiTest {
      library.created("Work")
      openSettings(library)
      rowMenu("Work")
      tap(Res.string.delete)
      tap(Res.string.delete)

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().isEmpty() }
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodesWithText("Work").fetchSemanticsNodes().isEmpty() }
      noDiscardQuestion()
    }
  }

  @Test
  fun deletingFromItsPageClosesThePageWithoutAskingToDiscard() = LiveLibrary.use { library ->
    runComposeUiTest {
      library.created("Work")
      openSettings(library)
      openRow("Work")
      field("Work").performTextReplacement("Work, edited")
      pageMenu("Work")
      tap(Res.string.delete)
      tap(Res.string.delete)

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().isEmpty() }
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodesWithText("Work, edited").fetchSemanticsNodes().isEmpty() }
      noDiscardQuestion()
    }
  }

  @Test
  fun createAsksAboutUnsavedChangesOnlyOnceATemplateIsPicked() = LiveLibrary.use { library ->
    runComposeUiTest {
      library.created("Work")
      setContent { library.Show { Box(Modifier.size(1000.dp, 700.dp)) { App() } } }
      tap(hasContentDescription(getString(Res.string.destination_settings)) and hasClickAction())
      openRow("Work")
      field("Work").performTextReplacement("Work, edited")

      tap(Res.string.create_connection)
      waitFor(hasText("Anthropic") and hasClickAction())
      noDiscardQuestion()
      tap(Res.string.cancel)
      waitForIdle()
      noDiscardQuestion()
      field("Work, edited")

      tap(Res.string.create_connection)
      tap(hasText("Anthropic") and hasClickAction())
      tap(Res.string.keep_editing)
      field("Work, edited")
    }
  }

  @Test
  fun anEditMadeWhileAConnectionSavesStaysUnsaved() = LiveLibrary.use { library ->
    runComposeUiTest {
      library.created("Work")
      openSettings(library)
      openRow("Work")
      field("Work").performTextReplacement("Home")
      library.writes.hold()
      tap(Res.string.save)
      waitFor(busySave())
      field("Home").assertIsEnabled().performTextReplacement("Home, later")
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.writes.writesCaught > 0 }
      library.writes.release()

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().single().fields.name == "Home" }
      waitForIdle()
      field("Home, later")
      tap(Res.string.save)
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().single().fields.name == "Home, later" }
    }
  }

  @Test
  fun anEditMadeWhileModelSettingsSaveStaysUnsaved() = LiveLibrary.use { library ->
    runComposeUiTest {
      openSettings(library)
      tap(Res.string.model_settings)
      val temperature = sliderNamed(getString(Res.string.sampler_temperature))
      waitFor(temperature)
      onNode(temperature).setProgress(0.5f)
      library.writes.hold()
      tap(Res.string.save)
      waitFor(busySave())
      onNode(temperature).setProgress(0.9f)
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.writes.writesCaught > 0 }
      library.writes.release()

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.globalSamplers().temperature == 0.5 }
      waitForIdle()
      waitFor(sliderShowing(getString(Res.string.sampler_temperature), "0.9"))
      tap(Res.string.save)
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.globalSamplers().temperature == 0.9 }
    }
  }

  @Test
  fun leavingAConnectionWhileItsOnlyEditSavesDoesNotAskToDiscard() = LiveLibrary.use { library ->
    runComposeUiTest {
      library.created("Work")
      openSettings(library)
      openRow("Work")
      field("Work").performTextReplacement("Home")
      library.writes.hold()
      tap(Res.string.save)
      waitFor(busySave())
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.writes.writesCaught > 0 }

      tap(hasContentDescription(getString(Res.string.destination_settings)) and hasClickAction())
      val homeField = hasSetTextAction() and hasText("Home")
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(homeField).fetchSemanticsNodes().isEmpty() }
      noDiscardQuestion()
      library.writes.release()

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().single().fields.name == "Home" }
      waitFor(listRow("Home"))
      noDiscardQuestion()
    }
  }

  @Test
  fun leavingModelSettingsWhileTheirOnlyEditSavesDoesNotAskToDiscard() = LiveLibrary.use { library ->
    runComposeUiTest {
      openSettings(library)
      tap(Res.string.model_settings)
      val temperature = sliderNamed(getString(Res.string.sampler_temperature))
      waitFor(temperature)
      onNode(temperature).setProgress(0.5f)
      library.writes.hold()
      tap(Res.string.save)
      waitFor(busySave())
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.writes.writesCaught > 0 }

      tap(hasContentDescription(getString(Res.string.destination_settings)) and hasClickAction())
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(temperature).fetchSemanticsNodes().isEmpty() }
      noDiscardQuestion()
      library.writes.release()

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.globalSamplers().temperature == 0.5 }
    }
  }

  @Test
  fun discardingModelSettingsPutsBackWhatIsSaved() = LiveLibrary.use { library ->
    runComposeUiTest {
      openSettings(library)
      tap(Res.string.model_settings)
      val name = getString(Res.string.sampler_temperature)
      waitFor(sliderNamed(name))
      onNode(sliderNamed(name)).setProgress(0.5f)
      waitFor(sliderShowing(name, "0.5"))
      tap(hasContentDescription(getString(Res.string.destination_settings)) and hasClickAction())
      tap(Res.string.discard)

      tap(Res.string.model_settings)
      waitFor(sliderShowing(name, getString(Res.string.slider_not_sent)))
      assertEquals(null, library.globalSamplers().temperature)
    }
  }

  @Test
  fun unsettingAMovedSamplerOnConnectionPageSavesNothingForIt() = LiveLibrary.use { library ->
    runComposeUiTest {
      library.created("Work")
      openSettings(library)
      openRow("Work")
      val name = getString(Res.string.sampler_temperature)
      val unset = getString(Res.string.slider_unset, name)
      val save = hasText(getString(Res.string.save)) and hasClickAction()
      waitFor(sliderNamed(name))
      onNode(sliderNamed(name)).performScrollTo().setProgress(0.7f)
      waitFor(sliderShowing(name, "0.7"))
      onNode(save).performClick()
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().single().fields.samplers.temperature == 0.7 }

      onNode(hasContentDescription(unset)).performScrollTo().performClick()
      waitFor(sliderShowing(name, getString(Res.string.slider_not_sent)))
      tap(save)
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().single().fields.samplers.temperature == null }
    }
  }

  @Test
  fun pinnedTestOnAScrolledConnectionPageRunsAndStaysVisible() = LiveLibrary.use { library ->
    runComposeUiTest {
      library.created("Work")
      openSettings(library)
      openRow("Work")
      val temperature = getString(Res.string.sampler_temperature)
      waitFor(sliderNamed(temperature))
      onNode(sliderNamed(temperature)).performScrollTo()

      val testButton = hasText(getString(Res.string.test)) and hasClickAction()
      onNode(testButton).assertIsDisplayed().performClick()
      waitFor(hasText("Test passed", substring = true) or hasText("The test failed", substring = true))
    }
  }

  @Test
  fun unsettingAMovedSamplerInModelSettingsSavesNothingForIt() = LiveLibrary.use { library ->
    runComposeUiTest {
      openSettings(library)
      tap(Res.string.model_settings)
      val name = getString(Res.string.sampler_temperature)
      val unset = getString(Res.string.slider_unset, name)
      waitFor(sliderNamed(name))
      onNode(sliderNamed(name)).setProgress(0.6f)
      waitFor(sliderShowing(name, "0.6"))
      tap(Res.string.save)
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.globalSamplers().temperature == 0.6 }

      onNode(hasContentDescription(unset)).performClick()
      waitFor(sliderShowing(name, getString(Res.string.slider_not_sent)))
      tap(Res.string.save)
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.globalSamplers().temperature == null }
    }
  }
}
