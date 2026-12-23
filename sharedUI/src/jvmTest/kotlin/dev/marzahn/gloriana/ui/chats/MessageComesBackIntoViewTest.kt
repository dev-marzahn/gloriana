package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
@HeavyUi
class MessageComesBackIntoViewTest {
  @Test
  fun `a message shown before has its render in the first frame it comes back in`() = runComposeUiTest {
    val message = shownMessage(Uuid.random(), byUser = false, text = "Harbour", look = MessageLook.Complete)
    val context = BubbleContext(
      speakerName = "Ada",
      page = testChatPage(messages = listOf(message)),
      work = MessageWorkUi.Idle,
      maxWidth = 360.dp,
      latestCharacterMessageId = null,
      actions = testBubbleActions(),
      copy = {},
      rendering = MessageRendering(MessagePipeline(dispatcher = UnconfinedTestDispatcher())),
    )
    var showing by mutableIntStateOf(1)
    val firstFrames = mutableMapOf<Int, RenderedMessage?>()
    setContent {
      key(showing) {
        val rendered = rememberRenderedMessage(message, context)
        remember { firstFrames[showing] = rendered }
      }
    }
    waitForIdle()
    showing = 2
    waitForIdle()

    assertNull(firstFrames[1])
    assertEquals("Harbour", firstFrames[2]?.rawText)
  }
}
