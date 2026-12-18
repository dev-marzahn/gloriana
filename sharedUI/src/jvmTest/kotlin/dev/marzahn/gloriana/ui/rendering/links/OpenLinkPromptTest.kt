package dev.marzahn.gloriana.ui.rendering.links

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.NativeClipboard
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.GreetingReader
import dev.marzahn.gloriana.ui.chats.MessageBody
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.link_prompt_body
import dev.marzahn.gloriana.ui.resources.link_prompt_copy
import dev.marzahn.gloriana.ui.resources.link_prompt_open
import dev.marzahn.gloriana.ui.resources.link_prompt_open_failed
import dev.marzahn.gloriana.ui.resources.link_prompt_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class OpenLinkPromptTest {
  private val sampleUrl = "https://tickets.harbour-ferries.example/night/crossing?from=harbour-gate&seat=4"

  @Test
  fun tappingNativeLinkShowsUrlPromptFocusesCancelAndOpensBrowserOnConfirm() = runComposeUiTest {
    val opened = mutableListOf<String>()
    val spy = spyUriHandler(opened)
    val title = runBlocking { getString(Res.string.link_prompt_title) }
    val body = runBlocking { getString(Res.string.link_prompt_body) }
    val cancel = runBlocking { getString(Res.string.cancel) }
    val open = runBlocking { getString(Res.string.link_prompt_open) }

    setContent {
      CompositionLocalProvider(LocalUriHandler provides spy) {
        GlorianaTheme(WidthClass.of(900.dp)) {
          MessageLinkHost {
            Box(Modifier.size(400.dp, 200.dp)) {
              MessageBody(
                rendered = MessagePipeline.renderStandalone("""<a href="$sampleUrl">the ferry company's page</a>"""),
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
              )
            }
          }
        }
      }
    }

    onNodeWithText("the ferry company's page", substring = true).performClick()
    waitForIdle()

    assertEquals(emptyList(), opened)
    onNodeWithText(title).assertExists()
    onNodeWithText(body).assertExists()
    onNodeWithText(sampleUrl).assertExists()
    onNodeWithText(cancel).assertIsFocused()

    onNodeWithText(open).performClick()
    waitForIdle()

    assertEquals(listOf(sampleUrl), opened)
    onNodeWithText(title).assertDoesNotExist()
  }

  @Test
  fun cancelDismissesPromptWithoutOpeningBrowser() = runComposeUiTest {
    val opened = mutableListOf<String>()
    val spy = spyUriHandler(opened)
    val title = runBlocking { getString(Res.string.link_prompt_title) }
    val cancel = runBlocking { getString(Res.string.cancel) }

    setContent {
      CompositionLocalProvider(LocalUriHandler provides spy) {
        GlorianaTheme(WidthClass.of(400.dp)) {
          MessageLinkHost {
            Box(Modifier.size(360.dp, 200.dp)) {
              MessageBody(
                rendered = MessagePipeline.renderStandalone("""<a href="$sampleUrl">Buy ticket</a>"""),
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
              )
            }
          }
        }
      }
    }

    onNodeWithText("Buy ticket", substring = true).performClick()
    waitForIdle()
    onNodeWithText(title).assertExists()

    onNodeWithText(cancel).performClick()
    waitForIdle()

    assertEquals(emptyList(), opened)
    onNodeWithText(title).assertDoesNotExist()
  }

  @Test
  fun copyLinkNotifiesCallerAndDismissesWithoutOpeningBrowser() = runComposeUiTest {
    val opened = mutableListOf<String>()
    val copied = mutableListOf<String>()
    val spy = spyUriHandler(opened)
    val clipboard = spyClipboard(copied)
    var copiedCount = 0
    val title = runBlocking { getString(Res.string.link_prompt_title) }
    val copy = runBlocking { getString(Res.string.link_prompt_copy) }

    setContent {
      CompositionLocalProvider(LocalUriHandler provides spy, LocalClipboard provides clipboard) {
        GlorianaTheme(WidthClass.of(900.dp)) {
          MessageLinkHost(onCopyLink = { copiedCount++ }) {
            Box(Modifier.size(400.dp, 200.dp)) {
              MessageBody(
                rendered = MessagePipeline.renderStandalone("""<a href="$sampleUrl">Buy ticket</a>"""),
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
              )
            }
          }
        }
      }
    }

    onNodeWithText("Buy ticket", substring = true).performClick()
    waitForIdle()
    onNodeWithText(copy).performClick()
    waitForIdle()

    assertEquals(emptyList(), opened)
    assertEquals(listOf(sampleUrl), copied)
    assertEquals(1, copiedCount)
    onNodeWithText(title).assertDoesNotExist()
  }

  @Test
  fun phishingUserInfoIsDrawnMutedWhileRealHostIsSemiBold() = runComposeUiTest {
    val phishingUrl = "https://bank.example@evil.example/x"
    val parsed = requireNotNull(MessageLinkUrl.parse(phishingUrl))

    setContent {
      GlorianaTheme(WidthClass.of(900.dp)) {
        OpenLinkPrompt(link = parsed, onCopy = {}, onOpen = {}, onDismiss = {})
      }
    }

    val urlText = onNodeWithText(phishingUrl).fetchSemanticsNode()
      .config[SemanticsProperties.Text].single()
    val userInfoStart = "https://".length
    val hostStart = "https://bank.example@".length
    val hostEnd = hostStart + "evil.example".length
    val userInfoSpan = urlText.spanStyles.first { it.start == userInfoStart }
    val hostSpan = urlText.spanStyles.first { it.start == hostStart && it.end == hostEnd }

    assertEquals(null, userInfoSpan.item.fontWeight)
    assertEquals(FontWeight.SemiBold, hostSpan.item.fontWeight)
  }

  @Test
  fun malformedHttpHrefDrawsAsPlainTextAndDoesNotOpenPrompt() = runComposeUiTest {
    val title = runBlocking { getString(Res.string.link_prompt_title) }

    setContent {
      GlorianaTheme(WidthClass.of(900.dp)) {
        MessageLinkHost {
          Box(Modifier.size(400.dp, 200.dp)) {
            MessageBody(
              rendered = MessagePipeline.renderStandalone("""<a href="http:foo">Malformed link</a>"""),
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
            )
          }
        }
      }
    }

    onNodeWithText("Malformed link").performClick()
    waitForIdle()
    onNodeWithText(title).assertDoesNotExist()
  }

  @Test
  fun failedBrowserOpenKeepsPromptOpenAndShowsError() = runComposeUiTest {
    val failing = object : UriHandler {
      override fun openUri(uri: String) {
        throw UnsupportedOperationException("No browser")
      }
    }
    val title = runBlocking { getString(Res.string.link_prompt_title) }
    val open = runBlocking { getString(Res.string.link_prompt_open) }
    val openFailed = runBlocking { getString(Res.string.link_prompt_open_failed) }

    setContent {
      CompositionLocalProvider(LocalUriHandler provides failing) {
        GlorianaTheme(WidthClass.of(900.dp)) {
          MessageLinkHost {
            Box(Modifier.size(400.dp, 200.dp)) {
              MessageBody(
                rendered = MessagePipeline.renderStandalone("""<a href="$sampleUrl">Buy ticket</a>"""),
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
              )
            }
          }
        }
      }
    }

    onNodeWithText("Buy ticket", substring = true).performClick()
    waitForIdle()
    onNodeWithText(open).performClick()
    waitForIdle()

    onNodeWithText(title).assertExists()
    onNodeWithText(openFailed).assertExists()
  }

  @Test
  fun webTierLinkTapFromBackgroundThreadShowsPromptAndIgnoresNonHttpSchemes() = runComposeUiTest {
    val opened = mutableListOf<String>()
    val spy = spyUriHandler(opened)
    var webTapHandler: ((String) -> Unit)? = null
    val title = runBlocking { getString(Res.string.link_prompt_title) }
    val open = runBlocking { getString(Res.string.link_prompt_open) }

    setContent {
      CompositionLocalProvider(LocalUriHandler provides spy) {
        GlorianaTheme(WidthClass.of(900.dp)) {
          MessageLinkHost {
            webTapHandler = LocalMessageLinkTap.current
          }
        }
      }
    }

    waitForIdle()
    val handler = requireNotNull(webTapHandler)
    runBlocking {
      withContext(Dispatchers.IO) {
        handler("javascript:alert(1)")
        handler("file:///etc/passwd")
      }
    }
    waitForIdle()
    onNodeWithText(title).assertDoesNotExist()

    runBlocking {
      withContext(Dispatchers.IO) {
        handler(sampleUrl)
      }
    }
    waitForIdle()
    onNodeWithText(title).assertExists()
    onNodeWithText(sampleUrl).assertExists()

    onNodeWithText(open).performClick()
    waitForIdle()
    assertEquals(listOf(sampleUrl), opened)
  }

  @Test
  fun greetingReaderLinkOpensUrlPromptAndNotifiesCopy() = runComposeUiTest {
    val opened = mutableListOf<String>()
    val copied = mutableListOf<String>()
    val spy = spyUriHandler(opened)
    val clipboard = spyClipboard(copied)
    var copyNotified = false
    val title = runBlocking { getString(Res.string.link_prompt_title) }
    val copy = runBlocking { getString(Res.string.link_prompt_copy) }

    setContent {
      CompositionLocalProvider(LocalUriHandler provides spy, LocalClipboard provides clipboard) {
        GlorianaTheme(WidthClass.of(900.dp)) {
          Column(Modifier.size(500.dp, 600.dp)) {
            GreetingReader(
              greetings = listOf("""Welcome to <a href="$sampleUrl">the harbour</a>."""),
              start = 0,
              onUse = {},
              onBack = {},
              onCopyLink = { copyNotified = true },
            )
          }
        }
      }
    }

    onNodeWithText("the harbour", substring = true).performClick()
    waitForIdle()
    onNodeWithText(title).assertExists()
    onNodeWithText(copy).performClick()
    waitForIdle()

    assertEquals(emptyList(), opened)
    assertEquals(listOf(sampleUrl), copied)
    assertTrue(copyNotified)
  }

  private fun spyUriHandler(opened: MutableList<String>): UriHandler = object : UriHandler {
    override fun openUri(uri: String) {
      opened += uri
    }
  }

  @OptIn(ExperimentalComposeUiApi::class)
  private fun spyClipboard(copied: MutableList<String>): Clipboard = object : Clipboard {
    private var current: ClipEntry? = null

    override suspend fun getClipEntry(): ClipEntry? = current

    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
      current = clipEntry
      val text = (clipEntry?.nativeClipEntry as? Transferable)
        ?.getTransferData(DataFlavor.stringFlavor) as? String
      if (text != null) copied += text
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override val nativeClipboard: NativeClipboard
      get() = error("nativeClipboard not used in test")
  }
}
