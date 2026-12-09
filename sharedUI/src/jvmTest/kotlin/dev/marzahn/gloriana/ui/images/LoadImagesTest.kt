package dev.marzahn.gloriana.ui.images

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.characters.CharacterContent
import dev.marzahn.gloriana.ui.characters.PageActions
import dev.marzahn.gloriana.ui.characters.character
import dev.marzahn.gloriana.ui.characters.shownPage
import dev.marzahn.gloriana.ui.chats.DeferredLinkTap
import dev.marzahn.gloriana.ui.chats.MessageBody
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.image_not_loaded_alt
import dev.marzahn.gloriana.ui.resources.load_images
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test

private const val WAIT_MILLIS = 10_000L
private const val DOT =
  "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="

@OptIn(ExperimentalTestApi::class)
class LoadImagesTest {
  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher, useUnmergedTree: Boolean = false) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher, useUnmergedTree).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitForNo(matcher: SemanticsMatcher, useUnmergedTree: Boolean = false) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher, useUnmergedTree).fetchSemanticsNodes().isEmpty() }
  }

  private fun ComposeUiTest.showMessage(library: LiveLibrary, text: String) = setContent {
    library.Show {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(400.dp, 600.dp)) {
          MessageBody(
            MessagePipeline.renderStandalone(text),
            GlorianaTheme.type.message,
            GlorianaTheme.colors.text,
            onLinkClick = DeferredLinkTap,
          )
        }
      }
    }
  }

  @Test
  fun aMessageImageIsAPlaceholderUntilImagesLoadThenTheImageItself() = runComposeUiTest {
    LiveLibrary.use { library ->
      val placeholder = hasText(runBlocking { getString(Res.string.image_not_loaded_alt, "A dot") })
      showMessage(library, "She draws.\n\n![A dot]($DOT)\n\n<img src=\"$DOT\" alt=\"A dot\">")

      waitFor(placeholder)
      onAllNodes(placeholder).assertCountEquals(2)
      onAllNodes(hasText("![", substring = true) or hasText("<img", substring = true)).assertCountEquals(0)

      runBlocking { library.koin.get<ImageLoading>().allow(true) }

      waitFor(hasContentDescription("A dot"))
      waitForNo(placeholder)
    }
  }

  @Test
  fun aCharacterPageImageFollowsTheSwitchEvenInsideFormatting() = runComposeUiTest {
    LiveLibrary.use { library ->
      val placeholder = hasText(runBlocking { getString(Res.string.image_not_loaded_alt, "A dot") })
      val description = "**See ![A dot]($DOT) here**\n\n<a href=\"https://x.org\"><img src=\"$DOT\" alt=\"A dot\"></a>"
      val tamsin = character(CharacterFields(name = "Tamsin", description = description))
      val page = shownPage(tamsin)
      setContent {
        library.Show {
          GlorianaTheme(WidthClass.of(400.dp)) {
            Box(Modifier.size(400.dp, 900.dp)) { CharacterContent(page, PageActions()) }
          }
        }
      }

      waitFor(placeholder, useUnmergedTree = true)
      onAllNodes(placeholder, useUnmergedTree = true).assertCountEquals(2)

      runBlocking { library.koin.get<ImageLoading>().allow(true) }

      waitFor(hasContentDescription("A dot", substring = true), useUnmergedTree = true)
      waitForNo(placeholder, useUnmergedTree = true)
    }
  }

  @Test
  fun theSettingsSwitchTurnsImageLoadingOn() = runComposeUiTest {
    LiveLibrary.use { library ->
      val loading = library.koin.get<ImageLoading>()
      setContent { library.Show { App() } }
      val settingsName = runBlocking { getString(Res.string.destination_settings) }
      val settings = hasContentDescription(settingsName) and hasClickAction()
      waitFor(settings)
      onAllNodes(settings).onFirst().performClick()
      val row = hasText(runBlocking { getString(Res.string.load_images) })
      waitFor(row)
      val switchRow = row and isToggleable() and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
      onAllNodes(switchRow).assertCountEquals(1)
      onAllNodes(hasClickAction() and hasAnyAncestor(row), useUnmergedTree = true).assertCountEquals(0)

      onAllNodes(switchRow).onFirst().performClick()

      waitUntil(timeoutMillis = WAIT_MILLIS) { runBlocking { loading.allowed.first() } }
    }
  }
}
