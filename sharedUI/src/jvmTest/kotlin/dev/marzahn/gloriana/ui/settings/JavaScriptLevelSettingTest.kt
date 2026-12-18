package dev.marzahn.gloriana.ui.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.settings.JavaScriptLevels
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGateStatus
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.javascript_gate_blocked
import dev.marzahn.gloriana.ui.resources.javascript_not_changed
import dev.marzahn.gloriana.ui.resources.javascript_row_description
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.tap
import dev.marzahn.gloriana.ui.testing.tapDestination
import dev.marzahn.gloriana.ui.testing.text
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class JavaScriptLevelSettingTest {
  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitGone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  private fun row(level: JavaScriptLevel) =
    hasContentDescription(text(Res.string.javascript_row_description, text(level.label)))

  private fun option(level: JavaScriptLevel) =
    hasText(text(level.label)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

  private fun ComposeUiTest.openJavaScriptChoice(library: LiveLibrary, current: JavaScriptLevel) {
    setContent { library.Show { App() } }
    tapDestination(Res.string.destination_settings)
    waitFor(hasScrollToNodeAction())
    onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(row(current))
    tap(row(current))
    waitFor(option(current) and isSelected())
  }

  private fun LiveLibrary.storedLevel() = runBlocking { koin.get<JavaScriptLevels>().level.first() }

  @Test
  fun newInstallDefaultsToOffAndPickingALevelSavesAndCloses() = LiveLibrary.use { library ->
    assertEquals(JavaScriptLevel.Off, library.storedLevel())
    runComposeUiTest {
      openJavaScriptChoice(library, JavaScriptLevel.Off)

      tap(option(JavaScriptLevel.ChatAfterFirstScript))

      waitGone(option(JavaScriptLevel.ChatAfterFirstScript))
      waitFor(row(JavaScriptLevel.ChatAfterFirstScript))
    }
    assertEquals(JavaScriptLevel.ChatAfterFirstScript, library.storedLevel())
  }

  @Test
  fun pickingTheCurrentLevelClosesWithoutWriting() = LiveLibrary.use { library ->
    runComposeUiTest {
      openJavaScriptChoice(library, JavaScriptLevel.Off)

      tap(option(JavaScriptLevel.Off))

      waitGone(option(JavaScriptLevel.Off))
    }
    assertEquals(JavaScriptLevel.Off, library.storedLevel())
  }

  @Test
  fun aLevelThatCantBeSavedKeepsTheSheetOpenAndSaysSo() = LiveLibrary.use { library ->
    library.refuseChangesTo("library_settings")
    runComposeUiTest {
      openJavaScriptChoice(library, JavaScriptLevel.Off)

      tap(option(JavaScriptLevel.Everywhere))

      waitFor(hasText(text(Res.string.javascript_not_changed), substring = true))
      waitFor(option(JavaScriptLevel.Off) and isSelected())
    }
    assertEquals(JavaScriptLevel.Off, library.storedLevel())
  }

  @Test
  fun failingTheJavaScriptGateShowsTheSandboxWarningNote() = LiveLibrary.use { library ->
    library.javaScriptGateStatus = JavaScriptGateStatus.ProbeFailed
    runComposeUiTest {
      openJavaScriptChoice(library, JavaScriptLevel.Off)

      waitFor(hasText(text(Res.string.javascript_gate_blocked), substring = true))
    }
  }
}
