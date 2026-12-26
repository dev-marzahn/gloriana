package dev.marzahn.gloriana.ui.presets

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.logic.connection.api.SentValue
import dev.marzahn.gloriana.logic.presets.OfferChoice
import dev.marzahn.gloriana.logic.presets.PresetSamplers
import dev.marzahn.gloriana.logic.presets.SamplerChange
import dev.marzahn.gloriana.logic.presets.SamplerDifference
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.done
import dev.marzahn.gloriana.ui.resources.offer_dont_copy
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.StringResource
import kotlin.test.Test
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SamplerOfferFocusTest {
  private val connection = OfferChoice(Uuid.random(), "Harbour", ApiFormat.OpenAiChatCompletions, isDefault = true)
  private val warmer = SamplerChange(Sampler.Temperature, presetValue = 0.7, sentNow = SentValue.NotSet)
  private val differing = offerOf(listOf(warmer))
  private val matching = offerOf(emptyList())

  private fun offerOf(changes: List<SamplerChange>) = SamplerOfferState(
    presetId = Uuid.random(),
    presetName = "Vivid",
    fileName = "Vivid.json",
    samplers = PresetSamplers.of(),
    credentialsSkipped = false,
    choices = listOf(connection),
    picked = connection,
    difference = SamplerDifference(connection.id, changes, notCopied = emptyList()),
  )

  private fun ComposeUiTest.button(label: StringResource) = onNode(hasText(text(label)) and hasClickAction())

  private fun ComposeUiTest.connectionField() = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))

  @Test
  fun `the button that declines has focus on opening and whenever the Connection starts or stops matching`() =
    runComposeUiTest {
      var offer by mutableStateOf(differing)
      setContent {
        GlorianaTheme(WidthClass.Compact) { SamplerOfferSheet(offer, onPick = {}, onCopy = {}, onDecline = {}) }
      }
      waitForIdle()
      button(Res.string.offer_dont_copy).assertIsFocused()

      connectionField().requestFocus()
      button(Res.string.offer_dont_copy).assertIsNotFocused()
      offer = matching
      waitForIdle()
      button(Res.string.done).assertIsFocused()

      connectionField().requestFocus()
      button(Res.string.done).assertIsNotFocused()
      offer = differing
      waitForIdle()
      button(Res.string.offer_dont_copy).assertIsFocused()
    }
}
