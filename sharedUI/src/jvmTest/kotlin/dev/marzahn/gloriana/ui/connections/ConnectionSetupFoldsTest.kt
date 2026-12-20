package dev.marzahn.gloriana.ui.connections

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.input.ImeAction
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_setup
import dev.marzahn.gloriana.ui.resources.create_connection
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.resources.field_custom_body
import dev.marzahn.gloriana.ui.resources.field_model
import dev.marzahn.gloriana.ui.resources.field_optional
import dev.marzahn.gloriana.ui.resources.field_streaming
import dev.marzahn.gloriana.ui.resources.field_timeout
import dev.marzahn.gloriana.ui.resources.request_fold_detail
import dev.marzahn.gloriana.ui.resources.request_fold_label
import dev.marzahn.gloriana.ui.resources.sampler_seed
import dev.marzahn.gloriana.ui.resources.sampler_temperature
import dev.marzahn.gloriana.ui.resources.samplers_fold_detail
import dev.marzahn.gloriana.ui.resources.samplers_fold_label
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.section_request
import dev.marzahn.gloriana.ui.resources.section_samplers
import dev.marzahn.gloriana.ui.resources.setup_begin
import dev.marzahn.gloriana.ui.resources.setup_bring_character
import dev.marzahn.gloriana.ui.resources.test
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.setProgress
import dev.marzahn.gloriana.ui.testing.sliderNamed
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L
private const val DEFAULT_TIMEOUT = "60"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ConnectionSetupFoldsTest {
  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.tapInPage(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performScrollTo().performClick()
  }

  private suspend fun ComposeUiTest.tapInPage(text: StringResource) =
    tapInPage(hasText(getString(text)) and hasClickAction())

  private suspend fun ComposeUiTest.tap(text: StringResource) = tap(hasText(getString(text)) and hasClickAction())

  private suspend fun ComposeUiTest.field(showing: String): SemanticsNodeInteraction {
    val matcher = hasSetTextAction() and (hasText(showing) or hasAnyDescendant(hasText(showing)))
    waitFor(matcher)
    return onAllNodes(matcher).onFirst()
  }

  private suspend fun ComposeUiTest.openFromSetup(library: LiveLibrary, template: String = "OpenAI") {
    setContent { library.Show { App() } }
    tap(Res.string.setup_begin)
    tap(hasText(template) and hasClickAction())
    waitFor(hasText(getString(Res.string.samplers_fold_label)))
  }

  private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

  private fun SemanticsNodeInteraction.imeAction(): ImeAction? =
    fetchSemanticsNode().config.getOrNull(SemanticsProperties.ImeAction)

  private suspend fun samplersFold() =
    hasText(getString(Res.string.samplers_fold_label)) and
      hasText(getString(Res.string.samplers_fold_detail)) and
      hasRole(Role.Button)

  private suspend fun requestFold() =
    hasText(getString(Res.string.request_fold_label)) and
      hasText(getString(Res.string.request_fold_detail)) and
      hasRole(Role.Button)

  @Test
  fun setupOpensWithSamplersAndRequestFoldedAndTogglingWorksIndependently() =
    LiveLibrary.use(firstSetupShown = true) { library ->
      runComposeUiTest {
        openFromSetup(library)
        val collapsed = getString(Res.string.details_collapsed)
        val expanded = getString(Res.string.details_expanded)
        val temperature = sliderNamed(getString(Res.string.sampler_temperature))
        val streaming = hasText(getString(Res.string.field_streaming))

        waitFor(hasText(getString(Res.string.section_samplers)))
        waitFor(hasText(getString(Res.string.section_request)))
        waitFor(hasText(getString(Res.string.test)) and hasClickAction())
        onNode(samplersFold()).assert(hasStateDescription(collapsed))
        onNode(requestFold()).assert(hasStateDescription(collapsed))
        assertTrue(onAllNodes(temperature).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodes(streaming).fetchSemanticsNodes().isEmpty())

        onNode(samplersFold()).performScrollTo().performClick()
        onNode(samplersFold()).assert(hasStateDescription(expanded))
        onNode(requestFold()).assert(hasStateDescription(collapsed))
        waitFor(temperature)
        assertTrue(onAllNodes(streaming).fetchSemanticsNodes().isEmpty())

        onNode(samplersFold()).performScrollTo().requestFocus().performKeyInput { pressKey(Key.Spacebar) }
        onNode(samplersFold()).assert(hasStateDescription(collapsed))
        assertTrue(onAllNodes(temperature).fetchSemanticsNodes().isEmpty())

        onNode(requestFold()).performScrollTo().requestFocus().performKeyInput { pressKey(Key.Enter) }
        onNode(requestFold()).assert(hasStateDescription(expanded))
        waitFor(streaming)

        tap(Res.string.back_to_setup)
        val templateRow = hasText("OpenAI") and hasClickAction() and !hasSetTextAction()
        waitFor(templateRow)
        tap(templateRow)
        waitFor(samplersFold())
        onNode(samplersFold()).assert(hasStateDescription(collapsed))
        onNode(requestFold()).assert(hasStateDescription(collapsed))
      }
    }

  @Test
  fun valuesSetInsideOpenedFoldsAreSavedEvenAfterRefoldingAndSetupMovesOn() =
    LiveLibrary.use(firstSetupShown = true) { library ->
      runComposeUiTest {
        openFromSetup(library)
        onNode(samplersFold()).performScrollTo().performClick()
        val temperature = sliderNamed(getString(Res.string.sampler_temperature))
        waitFor(temperature)
        onNode(temperature).performScrollTo().setProgress(0.7f)
        onNode(samplersFold()).performScrollTo().performClick()

        onNode(requestFold()).performScrollTo().performClick()
        field(DEFAULT_TIMEOUT).performScrollTo().performTextReplacement("45")
        onNode(requestFold()).performScrollTo().performClick()

        field(getString(Res.string.field_model)).performScrollTo().performTextReplacement("gpt-test")
        tap(Res.string.save)

        waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().isNotEmpty() }
        val saved = library.connections().single()
        assertEquals("gpt-test", saved.fields.model)
        assertEquals(0.7, saved.fields.samplers.temperature)
        assertEquals(45, saved.fields.timeoutSeconds)
        waitFor(hasText(getString(Res.string.setup_bring_character)))
      }
    }

  @Test
  fun saveUnfoldsAFoldedPanelBeforeFocusingItsFailingField() = LiveLibrary.use(firstSetupShown = true) { library ->
    runComposeUiTest {
      openFromSetup(library)
      onNode(requestFold()).performScrollTo().performClick()
      val customBodyLabel = getString(Res.string.field_optional, getString(Res.string.field_custom_body))
      field(customBodyLabel).performScrollTo().performTextReplacement("{")
      onNode(requestFold()).performScrollTo().performClick()
      onNode(requestFold()).assert(hasStateDescription(getString(Res.string.details_collapsed)))

      field(getString(Res.string.field_model)).performScrollTo().performTextReplacement("gpt-test")
      tap(Res.string.save)

      val requestExpanded = requestFold() and hasStateDescription(getString(Res.string.details_expanded))
      waitUntil(timeoutMillis = WAIT_MILLIS) {
        onAllNodes(requestExpanded).fetchSemanticsNodes().isNotEmpty()
      }
      onNode(samplersFold()).assert(hasStateDescription(getString(Res.string.details_collapsed)))
      field("{").assertIsFocused()
    }
  }

  @Test
  fun keyboardNextSkipsFieldsInFoldedPanels() = LiveLibrary.use(firstSetupShown = true) { library ->
    runComposeUiTest {
      openFromSetup(library)
      val model = field(getString(Res.string.field_model))
      assertEquals(ImeAction.Done, model.imeAction())

      onNode(requestFold()).performScrollTo().performClick()
      waitFor(hasText(getString(Res.string.field_timeout)))
      assertTrue(onAllNodes(hasText(getString(Res.string.sampler_seed))).fetchSemanticsNodes().isEmpty())
      assertEquals(ImeAction.Next, model.imeAction())

      model.performScrollTo().performClick()
      model.assertIsFocused()
      model.performImeAction()
      field(DEFAULT_TIMEOUT).assertIsFocused()
    }
  }

  @Test
  fun connectionPageOpenedFromSettingsShowsSamplersAndRequestUnfolded() = LiveLibrary.use { library ->
    runComposeUiTest {
      setContent { library.Show { App() } }
      tap(hasContentDescription(getString(Res.string.destination_settings)) and hasClickAction())
      tap(Res.string.create_connection)
      tap(hasText("OpenAI") and hasClickAction())

      waitFor(sliderNamed(getString(Res.string.sampler_temperature)))
      waitFor(hasText(getString(Res.string.field_streaming)))
      assertTrue(onAllNodes(hasText(getString(Res.string.samplers_fold_label))).fetchSemanticsNodes().isEmpty())
      assertTrue(onAllNodes(hasText(getString(Res.string.request_fold_label))).fetchSemanticsNodes().isEmpty())
    }
  }
}
