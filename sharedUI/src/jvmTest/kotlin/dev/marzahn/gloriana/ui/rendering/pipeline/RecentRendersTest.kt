package dev.marzahn.gloriana.ui.rendering.pipeline

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class RecentRendersTest {
  private val chat = Chat(
    id = Uuid.random(),
    title = "Harbour",
    characterIds = listOf(Uuid.random()),
    personaId = Uuid.random(),
    presetId = Uuid.random(),
    connectionId = null,
  )

  private fun inputs(text: String) = RenderInputs(
    swipe = MessageSwipe(messageId = Uuid.random(), swipeIndex = 0, text = text),
    chat = chat,
    override = null,
    regexSets = emptyList(),
  )

  @Test
  fun `a render is found again for the same inputs and for no others`() = runTest {
    val pipeline = MessagePipeline(dispatcher = UnconfinedTestDispatcher(testScheduler))
    val inputs = inputs("Harbour")

    val rendered = pipeline.render(inputs)

    assertSame(rendered, pipeline.renderedBefore(inputs.copy()))
    assertNull(pipeline.renderedBefore(inputs.copy(override = RenderingTier.Native)))
  }

  @Test
  fun `the render used longest ago is dropped first`() = runTest {
    val recent = RecentRenders(capacity = 2)
    val first = inputs("first")
    val second = inputs("second")
    val firstRendered = MessagePipeline.renderStandalone("first")

    recent.keep(first, firstRendered)
    recent.keep(second, MessagePipeline.renderStandalone("second"))
    recent.keep(first, firstRendered)
    recent.keep(inputs("third"), MessagePipeline.renderStandalone("third"))

    assertNull(recent.ofNow(second))
    assertSame(firstRendered, recent.ofNow(first))
  }
}
