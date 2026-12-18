package dev.marzahn.gloriana.ui.presets

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.default_mark
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.inDetailHeader
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class PresetDefaultMarkTest {
  private suspend fun ComposeUiTest.openPresets(library: LiveLibrary) {
    setContent { library.Show { App() } }
    tap(hasContentDescription(getString(Res.string.destination_library)) and hasClickAction())
    tap(hasText(getString(Res.string.library_kind_presets)) and hasClickAction())
    waitFor(hasText(library.defaultPreset().name))
    waitForIdle()
  }

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun LiveLibrary.addPresetNamed(name: String): Uuid = runBlocking {
    val repository = koin.get<PresetRepository>()
    val id = Uuid.random()
    repository.create(Preset(id, name, repository.defaultContent()))
    id
  }

  @Test
  fun aSoleDefaultPresetNamedDefaultHidesTheMarkInTheListAndHeader() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      val defaultName = library.defaultPreset().name
      val markLabel = getString(Res.string.default_mark)

      val rowTexts = onNode(hasClickAction() and hasText(defaultName)).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
      assertEquals(1, rowTexts.count { it == markLabel }, "list row texts=$rowTexts")

      onNode(hasClickAction() and hasText(defaultName)).performClick()
      waitFor(hasContentDescription(getString(Res.string.more_for, defaultName)).inDetailHeader())
      waitForIdle()

      val headerMarkCount = onAllNodes(hasText(markLabel).inDetailHeader(), useUnmergedTree = true)
        .fetchSemanticsNodes().size
      assertEquals(1, headerMarkCount, "header should show only the title '$defaultName', not the Default mark")
    }
  }

  @Test
  fun aDuplicateDefaultPresetNameRestoresTheMarkOnlyOnTheDefaultInTheListAndHeader() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.addPresetNamed("default")
      openPresets(library)
      val defaultName = library.defaultPreset().name
      val markLabel = getString(Res.string.default_mark)

      val defaultRowTexts = onNode(hasClickAction() and hasText(defaultName)).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
      val duplicateRowTexts = onNode(hasClickAction() and hasText("default")).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
      assertEquals(2, defaultRowTexts.count { it == markLabel }, "default row texts=$defaultRowTexts")
      assertEquals(0, duplicateRowTexts.count { it == markLabel }, "duplicate row texts=$duplicateRowTexts")

      onNode(hasClickAction() and hasText(defaultName)).performClick()
      waitFor(hasContentDescription(getString(Res.string.more_for, defaultName)).inDetailHeader())
      waitForIdle()

      val headerMarkCount = onAllNodes(hasText(markLabel).inDetailHeader(), useUnmergedTree = true)
        .fetchSemanticsNodes().size
      assertEquals(2, headerMarkCount, "header should show the title '$defaultName' and the Default mark")
    }
  }
}
