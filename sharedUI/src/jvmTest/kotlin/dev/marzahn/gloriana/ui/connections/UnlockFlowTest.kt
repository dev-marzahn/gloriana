package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private class ShownPrompt : UnlockPromptSlot {
  private val shown = MutableStateFlow<UnlockPrompt?>(null)

  override val prompt: UnlockPrompt? get() = shown.value

  override fun show(prompt: UnlockPrompt?) {
    shown.value = prompt
  }
}

@OptIn(ExperimentalCoroutinesApi::class)
class UnlockFlowTest {
  private val slot = ShownPrompt()
  private val count = CompletableDeferred<Int>()

  private fun TestScope.flow(library: LiveLibrary) =
    UnlockFlow(library.koin.get(), holding = count::await, scope = this, slot)

  private fun TestScope.forgotThenCancelled(flow: UnlockFlow) {
    flow.open(slot::show)
    flow.on(PassphraseIntent.Forgot) {}
    runCurrent()
    flow.on(PassphraseIntent.Cancel) {}
  }

  @Test
  fun forgotThenCancelBeforeTheCountReturnsOpensNoReset() = LiveLibrary.use { library ->
    runTest {
      forgotThenCancelled(flow(library))

      count.complete(1)
      runCurrent()

      assertNull(slot.prompt)
    }
  }

  @Test
  fun theCountOfACancelledSheetOpensNoResetOnTheNextSheet() = LiveLibrary.use { library ->
    runTest {
      val flow = flow(library)
      forgotThenCancelled(flow)
      flow.open(slot::show)

      count.complete(1)
      runCurrent()

      assertEquals(UnlockPrompt.Unlocking(), slot.prompt)
    }
  }
}
