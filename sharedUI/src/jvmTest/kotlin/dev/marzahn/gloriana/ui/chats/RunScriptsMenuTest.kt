package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.run_scripts_in_chat
import dev.marzahn.gloriana.ui.testing.text
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val SCRIPTED_MARKUP =
  "<style>.a{display:grid;}</style><div class=\"a\">Bells</div><script>document.title='1';</script>"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class RunScriptsMenuTest {
  private val asksFirst =
    JavaScriptPolicy(JavaScriptLevel.ChatAfterFirstScript, chatScriptsAllowed = false, gateAllowed = true)

  private fun scripted(): RenderedMessage.Rendered {
    val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(SCRIPTED_MARKUP))
    assertEquals(Tier.Web, rendered.tier)
    return rendered
  }

  private fun ComposeUiTest.menuLabels(
    look: () -> MessageLook,
    policy: () -> JavaScriptPolicy,
    rendered: RenderedMessage.Rendered,
  ): () -> List<String> {
    var labels = emptyList<String>()
    setContent {
      val message = shownMessage(Uuid.random(), byUser = false, text = SCRIPTED_MARKUP, look = look())
      val context = BubbleContext(
        speakerName = "Mira",
        page = testChatPage().copy(display = ChatDisplayState(javaScript = policy())),
        work = MessageWorkUi.Idle,
        maxWidth = 300.dp,
        latestCharacterMessageId = null,
        actions = testBubbleActions,
        copy = {},
      )
      labels = messageMenu(message, context, rendered).flatMap { group -> group.items }.map { it.label }
    }
    return { labels }
  }

  @Test
  fun `a reply still drawn native while it streams offers no Run before its web page appears`() = runComposeUiTest {
    var look: MessageLook by mutableStateOf(MessageLook.Writing)
    val labels = menuLabels({ look }, { asksFirst }, scripted())
    val run = text(Res.string.run_scripts_in_chat)

    assertFalse(run in labels())

    look = MessageLook.Complete
    waitForIdle()
    assertTrue(run in labels())

    look = MessageLook.Continuing
    waitForIdle()
    assertFalse(run in labels())
  }

  @Test
  fun `Run follows the chat's allowance and level for the displayed web page`() = runComposeUiTest {
    var policy by mutableStateOf(asksFirst)
    val labels = menuLabels({ MessageLook.Complete }, { policy }, scripted())
    val run = text(Res.string.run_scripts_in_chat)

    assertTrue(run in labels())

    policy = asksFirst.copy(chatScriptsAllowed = true)
    waitForIdle()
    assertFalse(run in labels())

    policy = asksFirst.copy(level = JavaScriptLevel.Everywhere)
    waitForIdle()
    assertFalse(run in labels())

    policy = asksFirst.copy(level = JavaScriptLevel.Off)
    waitForIdle()
    assertFalse(run in labels())
  }
}
